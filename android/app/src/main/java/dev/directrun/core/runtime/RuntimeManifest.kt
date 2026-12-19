package dev.directrun.core.runtime

import com.google.gson.Gson

data class RuntimeComponent(
    val path: String,
    val sizeBytes: Long,
    val sha256: String,
)

data class RuntimeSignature(
    val algorithm: String,
    val keyId: String?,
    val value: String,
)

data class RuntimeManifest(
    val schema: String,
    val id: String,
    val name: String,
    val version: String,
    val engine: String,
    val architecture: String,
    val abi: String,
    val minAndroidSdk: Int,
    val components: List<RuntimeComponent>,
    val publisher: String?,
    val notes: String?,
    val signature: RuntimeSignature?,
    val dependencies: List<RuntimeDependency> = emptyList(),
) {
    val totalBytes: Long get() = components.sumOf { it.sizeBytes }
}

sealed interface ManifestResult {
    data class Valid(val manifest: RuntimeManifest) : ManifestResult
    data class Invalid(val message: String) : ManifestResult
}

/**
 * Validates the DirectRun runtime package manifest (schema v1). This class is
 * pure JVM code so it can be unit tested without Android.
 */
object RuntimeManifestParser {
    const val SCHEMA_V1 = "directrun.runtime-package/v1"
    const val MAX_MANIFEST_BYTES = 2 * 1024 * 1024
    const val MAX_COMPONENTS = 2048
    const val MAX_COMPONENT_BYTES = 1L * 1024 * 1024 * 1024
    const val MAX_TOTAL_BYTES = 2L * 1024 * 1024 * 1024

    private val gson = Gson()
    private val idPattern = Regex("^[a-z0-9][a-z0-9._-]{0,63}$")
    private val versionPattern = Regex("^[A-Za-z0-9][A-Za-z0-9._+-]{0,63}$")
    private val sha256Pattern = Regex("^[0-9a-fA-F]{64}$")
    private val algorithmPattern = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,31}$")
    private val enginePattern = Regex("^[a-z0-9][a-z0-9+._-]{0,31}$")
    private val allowedArchitectures = setOf("x86", "x86_64", "arm64", "arm64ec", "multi")
    private val allowedAbis = setOf("arm64-v8a")

    fun parse(bytes: ByteArray): ManifestResult {
        if (bytes.size > MAX_MANIFEST_BYTES) {
            return ManifestResult.Invalid("Manifest is larger than 2 MiB.")
        }
        val text = runCatching { bytes.toString(Charsets.UTF_8) }
            .getOrElse { return ManifestResult.Invalid("Manifest is not valid UTF-8.") }
        return parse(text)
    }

    fun parse(raw: String): ManifestResult {
        if (raw.isBlank()) return ManifestResult.Invalid("Manifest is empty.")
        if (raw.length > MAX_MANIFEST_BYTES) {
            return ManifestResult.Invalid("Manifest is larger than 2 MiB.")
        }
        val dto = try {
            gson.fromJson(raw, ManifestDto::class.java)
        } catch (error: Throwable) {
            return ManifestResult.Invalid("Manifest is not valid JSON: ${error.message ?: "parse error"}")
        } ?: return ManifestResult.Invalid("Manifest is empty.")

        val schema = dto.schema?.trim().orEmpty()
        if (schema != SCHEMA_V1) {
            return ManifestResult.Invalid(
                "Unsupported manifest schema. Expected $SCHEMA_V1."
            )
        }

        val id = dto.id?.trim().orEmpty()
        if (!idPattern.matches(id)) {
            return ManifestResult.Invalid(
                "Package id must be 1-64 lowercase letters, digits, dots, dashes or underscores."
            )
        }

        val name = dto.name?.trim().orEmpty()
        if (name.isEmpty() || name.length > 80 || name.any { it.isISOControl() }) {
            return ManifestResult.Invalid("Package name must be 1-80 printable characters.")
        }

        val version = dto.version?.trim().orEmpty()
        if (!versionPattern.matches(version)) {
            return ManifestResult.Invalid("Package version is invalid.")
        }

        val engine = dto.engine?.trim().orEmpty()
        if (!enginePattern.matches(engine)) {
            return ManifestResult.Invalid("Engine name is invalid.")
        }

        val architecture = dto.architecture?.trim().orEmpty()
        if (architecture !in allowedArchitectures) {
            return ManifestResult.Invalid(
                "Architecture must be one of: ${allowedArchitectures.joinToString(", ")}."
            )
        }

        val abi = dto.abi?.trim().orEmpty()
        if (abi !in allowedAbis) {
            return ManifestResult.Invalid("This build accepts only the arm64-v8a ABI.")
        }

        val minAndroidSdk = dto.minAndroidSdk ?: 0
        if (minAndroidSdk < 26 || minAndroidSdk > 100) {
            return ManifestResult.Invalid("minAndroidSdk must be between 26 and 100.")
        }

        val componentDtos = dto.components.orEmpty()
        if (componentDtos.size > MAX_COMPONENTS) {
            return ManifestResult.Invalid("A package may contain at most $MAX_COMPONENTS components.")
        }

        val components = mutableListOf<RuntimeComponent>()
        val seenPaths = mutableSetOf<String>()
        var totalBytes = 0L
        for ((index, component) in componentDtos.withIndex()) {
            val path = component.path?.trim().orEmpty()
            val pathError = validateComponentPath(path)
            if (pathError != null) {
                return ManifestResult.Invalid("Component ${index + 1}: $pathError")
            }
            if (!seenPaths.add(path.lowercase())) {
                return ManifestResult.Invalid("Duplicate component path: $path")
            }
            val size = component.sizeBytes ?: -1
            if (size < 0 || size > MAX_COMPONENT_BYTES) {
                return ManifestResult.Invalid(
                    "Component $path must declare a size between 0 and 1 GiB."
                )
            }
            val sha256 = component.sha256?.trim().orEmpty()
            if (!sha256Pattern.matches(sha256)) {
                return ManifestResult.Invalid("Component $path has an invalid SHA-256 digest.")
            }
            totalBytes += size
            if (totalBytes > MAX_TOTAL_BYTES) {
                return ManifestResult.Invalid("Package expands to more than 2 GiB.")
            }
            components += RuntimeComponent(
                path = path,
                sizeBytes = size,
                sha256 = sha256.lowercase(),
            )
        }

        val publisher = dto.publisher?.trim()?.takeIf { it.isNotEmpty() }
        if (publisher != null && (publisher.length > 120 || publisher.any { it.isISOControl() })) {
            return ManifestResult.Invalid("Publisher must be at most 120 printable characters.")
        }

        val notes = dto.notes?.trim()?.takeIf { it.isNotEmpty() }
        if (notes != null && (notes.length > 2000 || notes.any { it.isISOControl() && it != '\n' })) {
            return ManifestResult.Invalid("Notes must be at most 2000 printable characters.")
        }

        val signature = dto.signature?.let { signatureDto ->
            val algorithm = signatureDto.algorithm?.trim().orEmpty()
            val value = signatureDto.value?.trim().orEmpty()
            if (!algorithmPattern.matches(algorithm) || value.isEmpty() || value.length > 4096) {
                return ManifestResult.Invalid("Signature block is malformed.")
            }
            val keyId = signatureDto.keyId?.trim()?.takeIf { it.isNotEmpty() }
            if (keyId != null && keyId.length > 64) {
                return ManifestResult.Invalid("Signature keyId is too long.")
            }
            RuntimeSignature(algorithm = algorithm, keyId = keyId, value = value)
        }

        val dependencies = mutableListOf<RuntimeDependency>()
        val dependencyDtos = dto.dependencies.orEmpty()
        if (dependencyDtos.size > RuntimeDependencyResolver.MAX_DEPENDENCIES) {
            return ManifestResult.Invalid(
                "A package may declare at most ${RuntimeDependencyResolver.MAX_DEPENDENCIES} dependencies."
            )
        }
        val seenDependencies = mutableSetOf<String>()
        for ((index, dependency) in dependencyDtos.withIndex()) {
            val dependencyId = dependency.id?.trim().orEmpty()
            if (!idPattern.matches(dependencyId)) {
                return ManifestResult.Invalid(
                    "Dependency ${index + 1} has an invalid package id."
                )
            }
            if (dependencyId == id) {
                return ManifestResult.Invalid("A package cannot depend on itself.")
            }
            if (!seenDependencies.add(dependencyId)) {
                return ManifestResult.Invalid("Duplicate dependency: $dependencyId")
            }
            val minVersion = dependency.minVersion?.trim()?.takeIf { it.isNotEmpty() }
            if (minVersion != null && !versionPattern.matches(minVersion)) {
                return ManifestResult.Invalid(
                    "Dependency $dependencyId has an invalid minimum version."
                )
            }
            dependencies += RuntimeDependency(
                id = dependencyId,
                minVersion = minVersion,
                optional = dependency.optional ?: false,
            )
        }

        return ManifestResult.Valid(
            RuntimeManifest(
                schema = schema,
                id = id,
                name = name,
                version = version,
                engine = engine,
                architecture = architecture,
                abi = abi,
                minAndroidSdk = minAndroidSdk,
                components = components,
                publisher = publisher,
                notes = notes,
                signature = signature,
                dependencies = dependencies,
            )
        )
    }

    fun validateComponentPath(path: String): String? {
        if (path.isEmpty()) return "component path is empty."
        if (path.length > 512) return "component path is longer than 512 characters."
        if (path.any { it.isISOControl() }) return "component path contains control characters."
        if (path.contains('\\')) return "component path contains a backslash."
        if (path.startsWith("/")) return "component path is absolute."
        if (path.contains(':')) return "component path contains a colon."
        if (path.endsWith("/")) return "component path ends with a slash."
        val segments = path.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) {
            return "component path contains an empty, '.' or '..' segment."
        }
        if (path.equals("manifest.json", ignoreCase = true) ||
            path.equals("install.json", ignoreCase = true)
        ) {
            return "component path uses a reserved file name."
        }
        return null
    }

    private data class ManifestDto(
        val schema: String? = null,
        val id: String? = null,
        val name: String? = null,
        val version: String? = null,
        val engine: String? = null,
        val architecture: String? = null,
        val abi: String? = null,
        val minAndroidSdk: Int? = null,
        val components: List<ComponentDto>? = null,
        val publisher: String? = null,
        val notes: String? = null,
        val signature: SignatureDto? = null,
        val dependencies: List<DependencyDto>? = null,
    )

    private data class DependencyDto(
        val id: String? = null,
        val minVersion: String? = null,
        val optional: Boolean? = null,
    )

    private data class ComponentDto(
        val path: String? = null,
        val sizeBytes: Long? = null,
        val sha256: String? = null,
    )

    private data class SignatureDto(
        val algorithm: String? = null,
        val keyId: String? = null,
        val value: String? = null,
    )
}
