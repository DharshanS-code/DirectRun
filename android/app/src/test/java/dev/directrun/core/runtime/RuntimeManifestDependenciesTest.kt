package dev.directrun.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeManifestDependenciesTest {
    @Test
    fun `parses dependencies with defaults`() {
        val manifest = parse(
            """"dependencies":[
                {"id":"directrun.layer.core","minVersion":"1.0.0"},
                {"id":"directrun.extra.fonts","optional":true}
            ]"""
        )
        assertEquals(2, manifest.dependencies.size)
        assertEquals("directrun.layer.core", manifest.dependencies[0].id)
        assertEquals("1.0.0", manifest.dependencies[0].minVersion)
        assertEquals(false, manifest.dependencies[0].optional)
        assertEquals(null, manifest.dependencies[1].minVersion)
        assertEquals(true, manifest.dependencies[1].optional)
    }

    @Test
    fun `dependencies are optional and default to empty`() {
        assertTrue(parse(null).dependencies.isEmpty())
        assertTrue(parse(""""dependencies":[]""").dependencies.isEmpty())
    }

    @Test
    fun `rejects more than the maximum dependencies`() {
        val entries = (1..RuntimeDependencyResolver.MAX_DEPENDENCIES + 1).joinToString(",") {
            """{"id":"directrun.dep.$it"}"""
        }
        assertInvalid(""""dependencies":[$entries]""", "at most")
    }

    @Test
    fun `rejects a self dependency`() {
        assertInvalid(
            """"dependencies":[{"id":"directrun.engine.test"}]""",
            "cannot depend on itself",
        )
    }

    @Test
    fun `rejects duplicate dependencies`() {
        assertInvalid(
            """"dependencies":[{"id":"directrun.layer.core"},{"id":"directrun.layer.core"}]""",
            "Duplicate dependency",
        )
    }

    @Test
    fun `rejects an invalid dependency id`() {
        assertInvalid(""""dependencies":[{"id":"Not Valid"}]""", "invalid package id")
    }

    @Test
    fun `rejects a missing dependency id`() {
        assertInvalid(""""dependencies":[{"minVersion":"1.0.0"}]""", "invalid package id")
    }

    @Test
    fun `rejects an invalid minimum version`() {
        assertInvalid(
            """"dependencies":[{"id":"directrun.layer.core","minVersion":" 1 . 0 "}]""",
            "invalid minimum version",
        )
    }

    private fun parse(dependencies: String?): RuntimeManifest {
        val field = dependencies?.let { ",\n$it" }.orEmpty()
        val json = """
            {
              "schema": "directrun.runtime-package/v1",
              "id": "directrun.engine.test",
              "name": "Test engine",
              "version": "1.0.0",
              "engine": "wine-arm64",
              "architecture": "arm64",
              "abi": "arm64-v8a",
              "minAndroidSdk": 26,
              "components": []$field
            }
        """.trimIndent()
        return when (val result = RuntimeManifestParser.parse(json)) {
            is ManifestResult.Valid -> result.manifest
            is ManifestResult.Invalid -> throw AssertionError(result.message)
        }
    }

    private fun assertInvalid(dependencies: String, expected: String) {
        val field = ",\n$dependencies"
        val json = """
            {
              "schema": "directrun.runtime-package/v1",
              "id": "directrun.engine.test",
              "name": "Test engine",
              "version": "1.0.0",
              "engine": "wine-arm64",
              "architecture": "arm64",
              "abi": "arm64-v8a",
              "minAndroidSdk": 26,
              "components": []$field
            }
        """.trimIndent()
        val result = RuntimeManifestParser.parse(json)
        assertTrue("expected an invalid manifest, got $result", result is ManifestResult.Invalid)
        val message = (result as ManifestResult.Invalid).message
        assertTrue("'$message' should contain '$expected'", message.contains(expected))
    }
}
