package dev.directrun.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeDependencyResolverTest {
    private fun dependency(
        id: String,
        minVersion: String? = null,
        optional: Boolean = false,
    ) = RuntimeDependency(id, minVersion, optional)

    private fun sign(value: Int) = value.compareTo(0)

    @Test
    fun `compares numeric tokens by value not lexicographically`() {
        assertTrue(RuntimeDependencyResolver.compareVersions("1.10", "1.9") > 0)
        assertTrue(RuntimeDependencyResolver.compareVersions("1.9", "1.10") < 0)
        assertEquals(0, RuntimeDependencyResolver.compareVersions("1.10", "1.10"))
    }

    @Test
    fun `orders prerelease tokens below the release`() {
        assertTrue(RuntimeDependencyResolver.compareVersions("1.0.0-rc1", "1.0.0") < 0)
        assertTrue(RuntimeDependencyResolver.compareVersions("1.0.0", "1.0.0-rc1") > 0)
    }

    @Test
    fun `treats equal versions as equal`() {
        assertEquals(0, RuntimeDependencyResolver.compareVersions("2.3.4", "2.3.4"))
        assertEquals(0, RuntimeDependencyResolver.compareVersions("1.0.0-RC1", "1.0.0-rc1"))
    }

    @Test
    fun `sorts the empty string lowest`() {
        assertTrue(RuntimeDependencyResolver.compareVersions("", "0.0.1") < 0)
        assertTrue(RuntimeDependencyResolver.compareVersions("0.0.1", "") > 0)
        assertEquals(0, RuntimeDependencyResolver.compareVersions("", ""))
    }

    @Test
    fun `sorts a prefix lower than the longer version`() {
        assertTrue(RuntimeDependencyResolver.compareVersions("1.0", "1.0.0") < 0)
        assertTrue(RuntimeDependencyResolver.compareVersions("1.0.0", "1.0") > 0)
    }

    @Test
    fun `compares build metadata deterministically`() {
        assertTrue(RuntimeDependencyResolver.compareVersions("1.0.0+build.2", "1.0.0+build.1") > 0)
        assertEquals(0, RuntimeDependencyResolver.compareVersions("1.0.0+build.1", "1.0.0+build.1"))
    }

    @Test
    fun `is antisymmetric for sample pairs`() {
        val pairs = listOf(
            "1.0.0" to "1.0.1",
            "1.10" to "1.9",
            "1.0.0-rc1" to "1.0.0",
            "" to "1.0",
            "1.0" to "1.0.0",
            "abc" to "abd",
        )
        for ((a, b) in pairs) {
            assertEquals(
                "antisymmetry for '$a' vs '$b'",
                sign(RuntimeDependencyResolver.compareVersions(a, b)),
                -sign(RuntimeDependencyResolver.compareVersions(b, a)),
            )
        }
    }

    @Test
    fun `is transitive over an ordered sample`() {
        val ordered = listOf("", "0.9", "1.0-alpha", "1.0", "1.0.0", "1.0.1", "1.2", "2.0")
        for (i in ordered.indices) {
            for (j in i + 1 until ordered.size) {
                assertTrue(
                    "'${ordered[i]}' should sort below '${ordered[j]}'",
                    RuntimeDependencyResolver.compareVersions(ordered[i], ordered[j]) < 0,
                )
            }
        }
    }

    @Test
    fun `resolves satisfied required and optional dependencies`() {
        val result = RuntimeDependencyResolver.resolve(
            packageId = "demo.app",
            dependencies = listOf(
                dependency("runtime.core", minVersion = "1.2.0"),
                dependency("runtime.optional", optional = true),
            ),
            installed = mapOf(
                "runtime.core" to listOf("1.1.0", "1.3.0"),
                "runtime.optional" to listOf("0.1.0"),
            ),
        )

        assertTrue(result.satisfied)
        assertEquals(emptyList<String>(), result.blockers)
        assertEquals(emptyList<String>(), result.warnings)
    }

    @Test
    fun `reports a missing required dependency`() {
        val result = RuntimeDependencyResolver.resolve(
            packageId = "demo.app",
            dependencies = listOf(dependency("runtime.core")),
            installed = emptyMap(),
        )

        assertFalse(result.satisfied)
        assertEquals(
            listOf("Required dependency runtime.core is not installed."),
            result.blockers,
        )
    }

    @Test
    fun `warns about a missing optional dependency`() {
        val result = RuntimeDependencyResolver.resolve(
            packageId = "demo.app",
            dependencies = listOf(dependency("runtime.extra", optional = true)),
            installed = emptyMap(),
        )

        assertTrue(result.satisfied)
        assertEquals(
            listOf("Optional dependency runtime.extra is not installed."),
            result.warnings,
        )
    }

    @Test
    fun `blocks when a required dependency is below its minimum`() {
        val result = RuntimeDependencyResolver.resolve(
            packageId = "demo.app",
            dependencies = listOf(dependency("runtime.core", minVersion = "1.5.0")),
            installed = mapOf("runtime.core" to listOf("1.4.0")),
        )

        assertFalse(result.satisfied)
        assertEquals(
            listOf("Dependency runtime.core requires at least 1.5.0; installed 1.4.0."),
            result.blockers,
        )
    }

    @Test
    fun `warns when an optional dependency is below its minimum`() {
        val result = RuntimeDependencyResolver.resolve(
            packageId = "demo.app",
            dependencies = listOf(
                dependency("runtime.extra", minVersion = "2.0.0", optional = true),
            ),
            installed = mapOf("runtime.extra" to listOf("1.9.9")),
        )

        assertTrue(result.satisfied)
        assertEquals(
            listOf("Optional dependency runtime.extra is installed at 1.9.9, below 2.0.0."),
            result.warnings,
        )
    }

    @Test
    fun `blocks a self dependency`() {
        val result = RuntimeDependencyResolver.resolve(
            packageId = "demo.app",
            dependencies = listOf(dependency("demo.app")),
            installed = mapOf("demo.app" to listOf("1.0.0")),
        )

        assertFalse(result.satisfied)
        assertEquals(
            listOf("Package demo.app cannot depend on itself."),
            result.blockers,
        )
    }

    @Test
    fun `blocks duplicate dependency ids`() {
        val result = RuntimeDependencyResolver.resolve(
            packageId = "demo.app",
            dependencies = listOf(
                dependency("runtime.core"),
                dependency("runtime.core"),
            ),
            installed = mapOf("runtime.core" to listOf("1.0.0")),
        )

        assertFalse(result.satisfied)
        assertEquals(
            listOf("Duplicate dependency runtime.core."),
            result.blockers,
        )
    }

    @Test
    fun `blocks more than the maximum dependency count`() {
        val dependencies = (0 until RuntimeDependencyResolver.MAX_DEPENDENCIES + 1)
            .map { dependency("runtime.dep$it") }

        val result = RuntimeDependencyResolver.resolve(
            packageId = "demo.app",
            dependencies = dependencies,
            installed = emptyMap(),
        )

        assertFalse(result.satisfied)
        assertTrue(result.blockers.first().contains("maximum is 32"))
    }

    @Test
    fun `fails required dependencies against an empty installed map`() {
        val result = RuntimeDependencyResolver.resolve(
            packageId = "demo.app",
            dependencies = listOf(
                dependency("runtime.core"),
                dependency("runtime.extra"),
            ),
            installed = emptyMap(),
        )

        assertFalse(result.satisfied)
        assertEquals(2, result.blockers.size)
    }

    @Test
    fun `picks the highest installed version`() {
        val result = RuntimeDependencyResolver.resolve(
            packageId = "demo.app",
            dependencies = listOf(dependency("runtime.core", minVersion = "1.10.0")),
            installed = mapOf("runtime.core" to listOf("1.9.0", "1.10.0")),
        )

        assertTrue(result.satisfied)
        assertEquals(emptyList<String>(), result.blockers)
        assertEquals(emptyList<String>(), result.warnings)
    }
}
