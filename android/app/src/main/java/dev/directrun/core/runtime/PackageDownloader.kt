package dev.directrun.core.runtime

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

data class DownloadProgress(val bytesWritten: Long, val totalBytes: Long?)

data class DownloadResult(val file: File, val bytes: Long, val resumedFrom: Long)

class DownloadException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Downloads a runtime package to a local file. No Android APIs are used so the
 * class can be exercised by JVM unit tests. A sibling ".part" file makes
 * downloads resumable and is left in place after cancellation.
 */
class PackageDownloader(private val allowInsecureHttp: Boolean = false) {
    private val cancelled = AtomicBoolean(false)

    fun cancel() {
        cancelled.set(true)
    }

    /**
     * Downloads [urlText] to [destination]. Resume-safe: a sibling
     * "<name>.part" is reused with an HTTP Range request. On success the part
     * file is renamed to destination. On cancellation the part file remains.
     */
    fun download(
        urlText: String,
        destination: File,
        expectedSha256: String? = null,
        onProgress: (DownloadProgress) -> Unit = {},
    ): DownloadResult {
        val expectedDigest = expectedSha256?.let { validateSha256(it) }
        val url = parseUrl(urlText)

        val target = destination.absoluteFile
        val parent = target.parentFile
            ?: throw DownloadException("The download destination has no parent directory.")
        if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
            throw DownloadException("Could not create the download directory.")
        }

        val part = File(parent, target.name + ".part")
        if (part.exists() && !part.isFile) {
            throw DownloadException("The partial download path is not a file.")
        }
        if (part.length() > MAX_DOWNLOAD_BYTES) {
            throw DownloadException("The partial download is larger than the allowed maximum.")
        }
        val resumeFrom = part.length().takeIf { it > 0 } ?: 0L

        var connection: HttpURLConnection? = null
        try {
            val http = (url.openConnection() as? HttpURLConnection)
                ?: throw DownloadException("Unsupported download URL.")
            connection = http

            http.connectTimeout = CONNECT_TIMEOUT_MS
            http.readTimeout = READ_TIMEOUT_MS
            http.instanceFollowRedirects = true
            http.useCaches = false
            http.setRequestProperty("Accept-Encoding", "identity")
            if (resumeFrom > 0) {
                http.setRequestProperty("Range", "bytes=$resumeFrom-")
            }
            http.connect()

            if (!allowInsecureHttp && !isHttps(http.url.protocol)) {
                throw DownloadException("Only HTTPS downloads are allowed.")
            }

            val status = http.responseCode
            // Redirects are followed by responseCode; reject a downgraded final URL.
            if (!allowInsecureHttp && !isHttps(http.url.protocol)) {
                throw DownloadException("Only HTTPS downloads are allowed.")
            }

            val append: Boolean
            val resumedFrom: Long
            val totalBytes: Long?
            when (status) {
                HttpURLConnection.HTTP_PARTIAL -> {
                    val contentRange = http.getHeaderField("Content-Range")
                    if (!contentRange.isNullOrBlank() &&
                        !contentRange.startsWith("bytes $resumeFrom-", ignoreCase = true)
                    ) {
                        throw DownloadException("Server returned an invalid Content-Range.")
                    }
                    val remaining = http.contentLengthLong
                    if (remaining >= 0 && remaining > MAX_DOWNLOAD_BYTES - resumeFrom) {
                        throw DownloadException("Download is larger than the allowed maximum.")
                    }
                    append = true
                    resumedFrom = resumeFrom
                    totalBytes = if (remaining >= 0) resumeFrom + remaining else null
                }

                HttpURLConnection.HTTP_OK -> {
                    val length = http.contentLengthLong
                    if (length > MAX_DOWNLOAD_BYTES) {
                        throw DownloadException("Download is larger than the allowed maximum.")
                    }
                    append = false
                    resumedFrom = 0L
                    totalBytes = if (length >= 0) length else null
                }

                else -> {
                    if (status in 200..299) {
                        throw DownloadException("Unexpected HTTP status $status.")
                    }
                    throw DownloadException("Download failed with HTTP $status.")
                }
            }

            val digest = expectedDigest?.let { MessageDigest.getInstance("SHA-256") }
            if (digest != null && append && resumeFrom > 0) {
                digestExistingBytes(part, digest, resumeFrom)
            }

            var written = 0L
            http.inputStream.use { input ->
                FileOutputStream(part, append).use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (cancelled.get()) {
                            throw DownloadException("Download cancelled.")
                        }
                        if (read == -1) break
                        if (read.toLong() > MAX_DOWNLOAD_BYTES - resumeFrom - written) {
                            throw DownloadException("Download is larger than the allowed maximum.")
                        }
                        output.write(buffer, 0, read)
                        digest?.update(buffer, 0, read)
                        written += read.toLong()
                        onProgress(DownloadProgress(resumeFrom + written, totalBytes))
                    }
                }
            }

            if (cancelled.get()) {
                throw DownloadException("Download cancelled.")
            }

            if (digest != null && expectedDigest != null) {
                val actualDigest = digest.digest().toHex()
                if (actualDigest != expectedDigest) {
                    part.delete()
                    throw DownloadException(
                        "SHA-256 mismatch: expected $expectedDigest but downloaded $actualDigest."
                    )
                }
            }

            val bytes = part.length()
            if (!part.renameTo(target)) {
                throw DownloadException("Could not move the downloaded package into place.")
            }
            return DownloadResult(target, bytes, resumedFrom)
        } catch (e: DownloadException) {
            throw e
        } catch (e: IOException) {
            throw DownloadException("Download failed: ${e.message ?: "I/O error."}", e)
        } finally {
            connection?.disconnect()
        }
    }

    private fun parseUrl(urlText: String): URL {
        val url = try {
            URL(urlText)
        } catch (e: MalformedURLException) {
            throw DownloadException("Invalid download URL.", e)
        }

        val https = isHttps(url.protocol)
        if (!https && !(allowInsecureHttp && url.protocol.equals("http", ignoreCase = true))) {
            throw DownloadException("Only HTTPS downloads are allowed.")
        }
        if (url.host.isNullOrEmpty()) {
            throw DownloadException("Download URL has no host.")
        }
        if (url.userInfo != null || url.authority?.contains('@') == true) {
            throw DownloadException("Download URL must not contain user information.")
        }
        return url
    }

    private fun validateSha256(value: String): String {
        if (value.length != 64 || value.any { it !in "0123456789abcdefABCDEF" }) {
            throw DownloadException("Expected SHA-256 must be 64 hexadecimal characters.")
        }
        return value.lowercase()
    }

    private fun digestExistingBytes(part: File, digest: MessageDigest, expectedLength: Long) {
        var seen = 0L
        FileInputStream(part).use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (cancelled.get()) {
                    throw DownloadException("Download cancelled.")
                }
                if (read == -1) break
                digest.update(buffer, 0, read)
                seen += read.toLong()
            }
        }
        if (seen != expectedLength) {
            throw DownloadException("The partial download changed while resuming.")
        }
    }

    private fun isHttps(protocol: String): Boolean =
        protocol.equals("https", ignoreCase = true)

    private fun ByteArray.toHex(): String =
        this.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    private companion object {
        private const val CONNECT_TIMEOUT_MS = 20_000
        private const val READ_TIMEOUT_MS = 30_000
        private const val BUFFER_SIZE = 64 * 1024
        private const val ZIP_OVERHEAD_BYTES = 512L * 1024 * 1024
        private const val MAX_DOWNLOAD_BYTES =
            RuntimeManifestParser.MAX_TOTAL_BYTES + ZIP_OVERHEAD_BYTES
    }
}
