package dev.directrun.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeManifestParserTest {
    private val digest = "a".repeat(64)

    private fun manifest(
        id: String = "demo.runtime",
        version: String = "1.0.0",
        architecture: String = "arm64",
        abi: String = "arm64-v8a",
        componentPath: String = "bin/wine",
        sha256: String = digest,
        schema: String = RuntimeManifestParser.SCHEMA_V1,
        minSdk: Int = 26,
    ) = """
        {
          "schema": "$schema",
          "id": "$id",
          "name": "Demo runtime",
          "version": "$version",
          "engine": "wine",
          "architecture": "$architecture",
          "abi": "$abi",
          "minAndroidSdk": $minSdk,
          "components": [
            {"path": "$componentPath", "sizeBytes": 1024, "sha256": "$sha256"}
          ],
          "publisher": "Example publisher",
          "notes": "Test package"
        }
    """.trimIndent()

    @Test
    fun `accepts a valid v1 manifest`() {
        val result = RuntimeManifestParser.parse(manifest())

        assertTrue(result is ManifestResult.Valid)
        val parsed = (result as ManifestResult.Valid).manifest
        assertEquals("demo.runtime", parsed.id)
        assertEquals("1.0.0", parsed.version)
        assertEquals("arm64", parsed.architecture)
        assertEquals(1, parsed.components.size)
        assertEquals(1024L, parsed.totalBytes)
        assertEquals(digest, parsed.components[0].sha256)
    }

    @Test
    fun `rejects unknown schema`() {
        val result = RuntimeManifestParser.parse(manifest(schema = "directrun.runtime-package/v2"))

        assertTrue(result is ManifestResult.Invalid)
    }

    @Test
    fun `rejects invalid package id`() {
        val result = RuntimeManifestParser.parse(manifest(id = "../escape"))

        assertTrue(result is ManifestResult.Invalid)
    }

    @Test
    fun `rejects path traversal component`() {
        val result = RuntimeManifestParser.parse(manifest(componentPath = "../evil.so"))

        assertTrue(result is ManifestResult.Invalid)
    }

    @Test
    fun `rejects absolute component path`() {
        val result = RuntimeManifestParser.parse(manifest(componentPath = "/data/local/tmp/evil"))

        assertTrue(result is ManifestResult.Invalid)
    }

    @Test
    fun `rejects reserved manifest name as component`() {
        val result = RuntimeManifestParser.parse(manifest(componentPath = "manifest.json"))

        assertTrue(result is ManifestResult.Invalid)
    }

    @Test
    fun `rejects unsupported abi`() {
        val result = RuntimeManifestParser.parse(manifest(abi = "x86_64"))

        assertTrue(result is ManifestResult.Invalid)
    }

    @Test
    fun `rejects malformed digest`() {
        val result = RuntimeManifestParser.parse(manifest(sha256 = "abc"))

        assertTrue(result is ManifestResult.Invalid)
    }

    @Test
    fun `rejects duplicate paths ignoring case`() {
        val json = """
            {
              "schema": "${RuntimeManifestParser.SCHEMA_V1}",
              "id": "demo.runtime",
              "name": "Demo",
              "version": "1.0.0",
              "engine": "wine",
              "architecture": "arm64",
              "abi": "arm64-v8a",
              "minAndroidSdk": 26,
              "components": [
                {"path": "bin/wine", "sizeBytes": 1, "sha256": "$digest"},
                {"path": "BIN/WINE", "sizeBytes": 1, "sha256": "$digest"}
              ]
            }
        """.trimIndent()

        val result = RuntimeManifestParser.parse(json)

        assertTrue(result is ManifestResult.Invalid)
    }

    @Test
    fun `accepts the staged Wine runtime component count`() {
        val components = (0 until 882).joinToString(",") { index ->
            """{"path":"lib/wine/f$index.dll","sizeBytes":1,"sha256":"$digest"}"""
        }
        val json = """
            {
              "schema": "${RuntimeManifestParser.SCHEMA_V1}",
              "id": "directrun.wine.arm64",
              "name": "Wine ARM64",
              "version": "11.0.0",
              "engine": "wine",
              "architecture": "arm64",
              "abi": "arm64-v8a",
              "minAndroidSdk": 26,
              "components": [$components]
            }
        """.trimIndent()

        val result = RuntimeManifestParser.parse(json)

        assertTrue(result is ManifestResult.Valid)
        assertEquals(882, (result as ManifestResult.Valid).manifest.components.size)
    }

    @Test
    fun `rejects more than the component limit`() {
        val components = (0..RuntimeManifestParser.MAX_COMPONENTS).joinToString(",") { index ->
            """{"path":"lib/wine/f$index.dll","sizeBytes":1,"sha256":"$digest"}"""
        }
        val json = """
            {
              "schema": "${RuntimeManifestParser.SCHEMA_V1}",
              "id": "demo.runtime",
              "name": "Demo",
              "version": "1.0.0",
              "engine": "wine",
              "architecture": "arm64",
              "abi": "arm64-v8a",
              "minAndroidSdk": 26,
              "components": [$components]
            }
        """.trimIndent()

        val result = RuntimeManifestParser.parse(json)

        assertTrue(result is ManifestResult.Invalid)
        assertTrue((result as ManifestResult.Invalid).message.contains("at most"))
    }

    @Test
    fun `rejects minimum sdk below platform floor`() {
        val result = RuntimeManifestParser.parse(manifest(minSdk = 21))

        assertTrue(result is ManifestResult.Invalid)
    }

    @Test
    fun `rejects malformed signature block`() {
        val json = """
            {
              "schema": "${RuntimeManifestParser.SCHEMA_V1}",
              "id": "demo.runtime",
              "name": "Demo",
              "version": "1.0.0",
              "engine": "wine",
              "architecture": "arm64",
              "abi": "arm64-v8a",
              "minAndroidSdk": 26,
              "components": [],
              "signature": {"algorithm": "", "value": ""}
            }
        """.trimIndent()

        val result = RuntimeManifestParser.parse(json)

        assertTrue(result is ManifestResult.Invalid)
    }

    @Test
    fun `accepts a declared signature without marking it verified`() {
        val json = """
            {
              "schema": "${RuntimeManifestParser.SCHEMA_V1}",
              "id": "demo.runtime",
              "name": "Demo",
              "version": "1.0.0",
              "engine": "wine",
              "architecture": "arm64",
              "abi": "arm64-v8a",
              "minAndroidSdk": 26,
              "components": [],
              "signature": {"algorithm": "ed25519", "keyId": "test-key", "value": "Zm9v"}
            }
        """.trimIndent()

        val result = RuntimeManifestParser.parse(json)

        assertTrue(result is ManifestResult.Valid)
        val manifest = (result as ManifestResult.Valid).manifest
        assertEquals("ed25519", manifest.signature?.algorithm)
        assertEquals("test-key", manifest.signature?.keyId)
    }
}
