package dev.directrun.core.runtime

import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RuntimePackageArchiveTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    private fun manifestJson(components: List<Triple<String, Int, String>>): String {
        val componentJson = components.joinToString(",") { (path, size, digest) ->
            """{"path":"$path","sizeBytes":$size,"sha256":"$digest"}"""
        }
        return """
            {
              "schema": "${RuntimeManifestParser.SCHEMA_V1}",
              "id": "demo.pkg",
              "name": "Demo package",
              "version": "1.0.0",
              "engine": "wine",
              "architecture": "arm64",
              "abi": "arm64-v8a",
              "minAndroidSdk": 26,
              "components": [$componentJson]
            }
        """.trimIndent()
    }

    private fun zip(name: String, entries: Map<String, ByteArray>): File {
        val file = folder.newFile(name)
        ZipOutputStream(file.outputStream()).use { out ->
            entries.forEach { (path, bytes) ->
                out.putNextEntry(ZipEntry(path))
                out.write(bytes)
                out.closeEntry()
            }
        }
        return file
    }

    @Test
    fun `extracts a valid package and verifies an installation`() {
        val content = "fake-engine-payload".toByteArray()
        val digest = sha256(content)
        val manifest = manifestJson(listOf(Triple("bin/engine", content.size, digest)))
        val archive = zip(
            "valid.drp",
            mapOf(
                "manifest.json" to manifest.toByteArray(),
                "bin/engine" to content,
            )
        )
        val staging = File(folder.root, "staging")

        val parsed = RuntimePackageArchive.readManifest(archive)
        RuntimePackageArchive.verifyAndExtract(archive, parsed, staging)

        val extracted = File(staging, "bin/engine")
        assertTrue(extracted.isFile)
        assertEquals(content.toList(), extracted.readBytes().toList())
        assertTrue(File(staging, "manifest.json").isFile)
        assertTrue(RuntimePackageArchive.verifyInstalled(staging, parsed).isEmpty())
    }

    @Test
    fun `rejects an undeclared archive member`() {
        val content = "payload".toByteArray()
        val manifest = manifestJson(
            listOf(Triple("bin/engine", content.size, sha256(content)))
        )
        val archive = zip(
            "extra.drp",
            mapOf(
                "manifest.json" to manifest.toByteArray(),
                "bin/engine" to content,
                "README.txt" to "unexpected".toByteArray(),
            )
        )
        val parsed = RuntimePackageArchive.readManifest(archive)

        val error = runCatching {
            RuntimePackageArchive.verifyAndExtract(archive, parsed, File(folder.root, "s1"))
        }.exceptionOrNull()

        assertTrue(error is RuntimePackageArchive.VerificationException)
        assertTrue(error!!.message!!.contains("undeclared"))
    }

    @Test
    fun `rejects a component whose digest does not match`() {
        val declaredContent = "aaaa".toByteArray()
        val actualContent = "bbbb".toByteArray()
        val manifest = manifestJson(
            listOf(Triple("bin/engine", actualContent.size, sha256(declaredContent)))
        )
        val archive = zip(
            "bad-digest.drp",
            mapOf(
                "manifest.json" to manifest.toByteArray(),
                "bin/engine" to actualContent,
            )
        )
        val parsed = RuntimePackageArchive.readManifest(archive)

        val error = runCatching {
            RuntimePackageArchive.verifyAndExtract(archive, parsed, File(folder.root, "s2"))
        }.exceptionOrNull()

        assertTrue(error is RuntimePackageArchive.VerificationException)
        assertTrue(error!!.message!!.contains("SHA-256"))
    }

    @Test
    fun `rejects a package that misses a declared component`() {
        val content = "payload".toByteArray()
        val manifest = manifestJson(
            listOf(Triple("bin/engine", content.size, sha256(content)))
        )
        val archive = zip("missing.drp", mapOf("manifest.json" to manifest.toByteArray()))
        val parsed = RuntimePackageArchive.readManifest(archive)

        val error = runCatching {
            RuntimePackageArchive.verifyAndExtract(archive, parsed, File(folder.root, "s3"))
        }.exceptionOrNull()

        assertTrue(error is RuntimePackageArchive.VerificationException)
        assertTrue(error!!.message!!.contains("missing"))
    }

    @Test
    fun `rejects an archive without a manifest`() {
        val archive = zip("no-manifest.drp", mapOf("bin/engine" to "x".toByteArray()))

        val error = runCatching { RuntimePackageArchive.readManifest(archive) }.exceptionOrNull()

        assertTrue(error is RuntimePackageArchive.VerificationException)
    }

    @Test
    fun `detects tampering in an installed package`() {
        val content = "payload".toByteArray()
        val manifest = manifestJson(
            listOf(Triple("bin/engine", content.size, sha256(content)))
        )
        val archive = zip(
            "tamper.drp",
            mapOf(
                "manifest.json" to manifest.toByteArray(),
                "bin/engine" to content,
            )
        )
        val parsed = RuntimePackageArchive.readManifest(archive)
        val staging = File(folder.root, "installed")
        RuntimePackageArchive.verifyAndExtract(archive, parsed, staging)

        File(staging, "bin/engine").writeBytes("tampered".toByteArray())

        val problems = RuntimePackageArchive.verifyInstalled(staging, parsed)
        assertTrue(problems.any { it.contains("SHA-256") || it.contains("wrong size") })
    }

    @Test
    fun `rejects a package whose embedded manifest differs from the read manifest`() {
        val content = "payload".toByteArray()
        val first = manifestJson(
            listOf(Triple("bin/engine", content.size, sha256(content)))
        )
        val other = first.replace("\"version\": \"1.0.0\"", "\"version\": \"2.0.0\"")
        val archive = zip(
            "changed.drp",
            mapOf(
                "manifest.json" to other.toByteArray(),
                "bin/engine" to content,
            )
        )
        val parsed = RuntimePackageArchive.readManifest(archive)
        val tamperedManifest = parsed.copy(version = "1.0.0")

        val error = runCatching {
            RuntimePackageArchive.verifyAndExtract(
                archive,
                tamperedManifest,
                File(folder.root, "s4"),
            )
        }.exceptionOrNull()

        assertTrue(error is RuntimePackageArchive.VerificationException)
    }
}
