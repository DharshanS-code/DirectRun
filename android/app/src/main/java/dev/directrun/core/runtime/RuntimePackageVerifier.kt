package dev.directrun.core.runtime

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * Verifies and extracts a `.drp` package. The archive is a ZIP containing
 * `manifest.json` plus exactly the component files declared by the manifest.
 * Extraction happens into a caller-provided staging directory; nothing is
 * executed and undeclared files are rejected.
 */
object RuntimePackageArchive {
    const val MANIFEST_ENTRY = "manifest.json"
    private const val MAX_ARCHIVE_ENTRIES = 600
    private const val BUFFER_SIZE = 64 * 1024

    class VerificationException(message: String) : IOException(message)

    fun readManifest(archive: File): RuntimeManifest {
        ZipFile(archive).use { zip ->
            val entry = findManifestEntry(zip)
            val bytes = zip.getInputStream(entry).use { input ->
                readBounded(input, RuntimeManifestParser.MAX_MANIFEST_BYTES)
            }
            return when (val result = RuntimeManifestParser.parse(bytes)) {
                is ManifestResult.Valid -> result.manifest
                is ManifestResult.Invalid -> throw VerificationException(result.message)
            }
        }
    }

    fun verifyAndExtract(archive: File, manifest: RuntimeManifest, stagingDir: File) {
        if (!stagingDir.mkdirs() && !stagingDir.isDirectory) {
            throw VerificationException("Could not create the staging directory.")
        }
        val root = stagingDir.canonicalFile
        val declared = manifest.components.associateBy { it.path }
        val extracted = mutableSetOf<String>()
        var manifestSeen = false
        var fileEntries = 0

        ZipFile(archive).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory) continue
                if (++fileEntries > MAX_ARCHIVE_ENTRIES) {
                    throw VerificationException("Package contains too many files.")
                }
                val name = entry.name
                if (name == MANIFEST_ENTRY) {
                    if (manifestSeen) throw VerificationException("Duplicate manifest.json.")
                    manifestSeen = true
                    val bytes = zip.getInputStream(entry).use { input ->
                        readBounded(input, RuntimeManifestParser.MAX_MANIFEST_BYTES)
                    }
                    val embedded = when (val result = RuntimeManifestParser.parse(bytes)) {
                        is ManifestResult.Valid -> result.manifest
                        is ManifestResult.Invalid -> throw VerificationException(
                            "Embedded manifest is invalid: ${result.message}"
                        )
                    }
                    if (embedded.id != manifest.id || embedded.version != manifest.version) {
                        throw VerificationException("Manifest changed while the package was read.")
                    }
                    writeSafely(File(root, MANIFEST_ENTRY), bytes)
                    continue
                }

                val component = declared[name]
                    ?: throw VerificationException("Package contains an undeclared file: $name")
                val pathProblem = RuntimeManifestParser.validateComponentPath(name)
                if (pathProblem != null) {
                    throw VerificationException("Unsafe component path: $pathProblem")
                }
                if (!extracted.add(name)) {
                    throw VerificationException("Duplicate archive entry: $name")
                }
                if (entry.size >= 0 && entry.size != component.sizeBytes) {
                    throw VerificationException(
                        "Compressed metadata for $name does not match the declared size."
                    )
                }
                zip.getInputStream(entry).use { input ->
                    extractComponent(input, root, component)
                }
            }
        }

        if (!manifestSeen) throw VerificationException("Package has no manifest.json.")
        val missing = declared.keys - extracted
        if (missing.isNotEmpty()) {
            throw VerificationException(
                "Package is missing ${missing.size} declared file(s): " +
                    missing.take(3).joinToString(", ") + if (missing.size > 3) "..." else ""
            )
        }
    }

    fun verifyInstalled(directory: File, manifest: RuntimeManifest): List<String> {
        val root = runCatching { directory.canonicalFile }.getOrElse { return listOf("Package directory is unavailable.") }
        val problems = mutableListOf<String>()
        val manifestFile = File(root, MANIFEST_ENTRY)
        if (!manifestFile.isFile) problems += "manifest.json is missing."
        for (component in manifest.components) {
            val file = File(root, component.path)
            if (!file.isFile) {
                problems += "${component.path} is missing."
                continue
            }
            if (file.length() != component.sizeBytes) {
                problems += "${component.path} has the wrong size."
                continue
            }
            val digest = runCatching { sha256(file) }.getOrNull()
            if (digest != component.sha256) {
                problems += "${component.path} failed its SHA-256 check."
            }
        }
        return problems
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHex()
    }

    private fun findManifestEntry(zip: ZipFile): ZipEntry {
        val entries = zip.entries()
        var manifest: ZipEntry? = null
        var count = 0
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (entry.isDirectory) continue
            if (++count > MAX_ARCHIVE_ENTRIES) {
                throw VerificationException("Package contains too many files.")
            }
            if (entry.name == MANIFEST_ENTRY) {
                if (manifest != null) throw VerificationException("Duplicate manifest.json.")
                manifest = entry
            }
        }
        return manifest ?: throw VerificationException("Package has no manifest.json.")
    }

    private fun extractComponent(input: InputStream, root: File, component: RuntimeComponent) {
        val target = File(root, component.path).canonicalFile
        val rootPath = root.path + File.separator
        if (!target.path.startsWith(rootPath)) {
            throw VerificationException("Component path escapes the package directory.")
        }
        val parent = target.parentFile
        if (parent == null || (!parent.mkdirs() && !parent.isDirectory)) {
            throw VerificationException("Could not create a directory for ${component.path}.")
        }

        val digest = MessageDigest.getInstance("SHA-256")
        var written = 0L
        FileOutputStream(target).use { output ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                written += read
                if (written > component.sizeBytes) {
                    throw VerificationException(
                        "${component.path} is larger than its declared size."
                    )
                }
                digest.update(buffer, 0, read)
                output.write(buffer, 0, read)
            }
        }

        if (written != component.sizeBytes) {
            throw VerificationException("${component.path} is smaller than its declared size.")
        }
        val actual = digest.digest().toHex()
        if (actual != component.sha256) {
            throw VerificationException("${component.path} failed its SHA-256 check.")
        }
    }

    private fun readBounded(input: InputStream, limit: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER_SIZE)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > limit) throw VerificationException("File exceeds its allowed size.")
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun writeSafely(target: File, bytes: ByteArray) {
        FileOutputStream(target).use { it.write(bytes) }
    }

    private fun ByteArray.toHex(): String {
        val out = StringBuilder(size * 2)
        for (byte in this) {
            val value = byte.toInt() and 0xFF
            out.append(HEX[value ushr 4]).append(HEX[value and 0x0F])
        }
        return out.toString()
    }

    private const val HEX = "0123456789abcdef"
}
