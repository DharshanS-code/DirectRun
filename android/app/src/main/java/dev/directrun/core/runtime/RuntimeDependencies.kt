package dev.directrun.core.runtime

data class RuntimeDependency(
    val id: String,
    val minVersion: String?,
    val optional: Boolean,
)

data class DependencyResolution(
    val blockers: List<String>,
    val warnings: List<String>,
) {
    val satisfied: Boolean get() = blockers.isEmpty()
}

/**
 * Resolves runtime package dependencies against installed versions. Pure JVM
 * code so it can be unit tested without Android.
 */
object RuntimeDependencyResolver {
    const val MAX_DEPENDENCIES = 32

    private class Token(val separator: Char?, val text: String)

    private fun tokenize(version: String): List<Token> {
        val tokens = mutableListOf<Token>()
        val current = StringBuilder()
        var separator: Char? = null
        for (character in version) {
            if (character == '.' || character == '-' || character == '+') {
                tokens += Token(separator, current.toString())
                current.setLength(0)
                separator = character
            } else {
                current.append(character)
            }
        }
        tokens += Token(separator, current.toString())
        return tokens
    }

    /**
     * Total order over package version strings; returns <0, 0, >0.
     *
     * Tokens are split on '.', '-' and '+'. Numeric tokens compare by numeric
     * value (falling back to case-insensitive lexicographic order when a token
     * is too large for Long); non-numeric tokens compare case-insensitively and
     * sort below numeric tokens. When one token list is a prefix of the other,
     * a '-' extension is a prerelease and sorts below its release; any other
     * extension sorts above the shorter version. This is a deterministic total
     * order, not strict SemVer: trailing build metadata after '+' takes part in
     * the comparison.
     */
    fun compareVersions(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return -1
        if (b.isEmpty()) return 1
        val left = tokenize(a)
        val right = tokenize(b)
        val shared = minOf(left.size, right.size)
        for (index in 0 until shared) {
            val result = compareTokens(left[index].text, right[index].text)
            if (result != 0) return result
        }
        if (left.size == right.size) return 0
        val extension = if (left.size > right.size) left[shared] else right[shared]
        val longerIsLeft = left.size > right.size
        return when {
            extension.separator == '-' -> if (longerIsLeft) -1 else 1
            longerIsLeft -> 1
            else -> -1
        }
    }

    private fun compareTokens(a: String, b: String): Int {
        if (a == b) return 0
        val numericA = a.isNotEmpty() && a.all { it in '0'..'9' }
        val numericB = b.isNotEmpty() && b.all { it in '0'..'9' }
        if (numericA && numericB) {
            val valueA = a.toLongOrNull()
            val valueB = b.toLongOrNull()
            if (valueA != null && valueB != null) return valueA.compareTo(valueB)
        } else if (numericA != numericB) {
            return if (numericA) 1 else -1
        }
        return a.compareTo(b, ignoreCase = true)
    }

    /**
     * Checks [dependencies] of package [packageId] against installed versions.
     * [installed] maps package id to every installed version string.
     */
    fun resolve(
        packageId: String,
        dependencies: List<RuntimeDependency>,
        installed: Map<String, List<String>>,
    ): DependencyResolution {
        val blockers = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (dependencies.size > MAX_DEPENDENCIES) {
            blockers += "Package $packageId declares ${dependencies.size} dependencies; " +
                "the maximum is $MAX_DEPENDENCIES."
        }

        val seen = mutableSetOf<String>()
        for (dependency in dependencies) {
            if (dependency.id == packageId) {
                blockers += "Package $packageId cannot depend on itself."
                continue
            }
            if (!seen.add(dependency.id)) {
                blockers += "Duplicate dependency ${dependency.id}."
                continue
            }

            val best = installed[dependency.id].orEmpty()
                .maxWithOrNull(Comparator { a, b -> compareVersions(a, b) })
            if (best == null) {
                if (dependency.optional) {
                    warnings += "Optional dependency ${dependency.id} is not installed."
                } else {
                    blockers += "Required dependency ${dependency.id} is not installed."
                }
                continue
            }

            val minVersion = dependency.minVersion
            if (minVersion != null && compareVersions(best, minVersion) < 0) {
                if (dependency.optional) {
                    warnings += "Optional dependency ${dependency.id} is installed at $best, below $minVersion."
                } else {
                    blockers += "Dependency ${dependency.id} requires at least $minVersion; installed $best."
                }
            }
        }

        return DependencyResolution(blockers, warnings)
    }
}
