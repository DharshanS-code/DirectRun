package dev.directrun.core.runtime

import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PackageDownloaderTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val servers = mutableListOf<TestServer>()

    @After
    fun stopServers() {
        servers.forEach { it.close() }
        servers.clear()
    }

    @Test
    fun `downloads over http when explicitly allowed`() {
        val content = payload(200_000)
        val server = startServer { exchange -> exchange.respond(200, content) }
        val destination = File(folder.root, "plain.drp")

        val result = PackageDownloader(allowInsecureHttp = true)
            .download(packageUrl(server), destination)

        assertEquals(content.size.toLong(), result.bytes)
        assertEquals(0L, result.resumedFrom)
        assertArrayEquals(content, destination.readBytes())
        assertFalse(File(folder.root, "plain.drp.part").exists())
    }

    @Test
    fun `rejects http by default before making a request`() {
        val requests = AtomicInteger()
        val server = startServer { exchange ->
            requests.incrementAndGet()
            exchange.respond(200, byteArrayOf())
        }
        val destination = File(folder.root, "blocked.drp")

        val error = runCatching {
            PackageDownloader().download(packageUrl(server), destination)
        }.exceptionOrNull()

        assertTrue(error is DownloadException)
        assertTrue((error as DownloadException).message.orEmpty().contains("HTTPS"))
        assertEquals(0, requests.get())
        assertFalse(destination.exists())
    }

    @Test
    fun `resumes from a partial file using a range request`() {
        val content = payload(300_000)
        val half = content.size / 2
        val part = File(folder.root, "resume.drp.part")
        part.writeBytes(content.copyOfRange(0, half))
        val rangeSeen = AtomicReference<String?>(null)
        val server = startServer { exchange ->
            val range = exchange.header("Range")
            rangeSeen.set(range)
            if (range == "bytes=$half-") {
                exchange.respond(
                    206,
                    content.copyOfRange(half, content.size),
                    mapOf("Content-Range" to "bytes $half-${content.size - 1}/${content.size}"),
                )
            } else {
                exchange.respond(400, "range required".toByteArray())
            }
        }
        val destination = File(folder.root, "resume.drp")

        val result = PackageDownloader(allowInsecureHttp = true)
            .download(packageUrl(server), destination)

        assertEquals("bytes=$half-", rangeSeen.get())
        assertEquals(half.toLong(), result.resumedFrom)
        assertEquals(content.size.toLong(), result.bytes)
        assertArrayEquals(content, destination.readBytes())
        assertFalse(part.exists())
    }

    @Test
    fun `restarts when the server ignores the range request`() {
        val content = payload(180_000)
        val half = content.size / 2
        val part = File(folder.root, "restart.drp.part")
        part.writeBytes(content.copyOfRange(0, half))
        val server = startServer { exchange -> exchange.respond(200, content) }
        val destination = File(folder.root, "restart.drp")

        val result = PackageDownloader(allowInsecureHttp = true)
            .download(packageUrl(server), destination)

        assertEquals(0L, result.resumedFrom)
        assertEquals(content.size.toLong(), result.bytes)
        assertArrayEquals(content, destination.readBytes())
        assertFalse(part.exists())
    }

    @Test
    fun `cancellation leaves the partial file`() {
        val content = payload(256 * 1024)
        val server = startServer { exchange ->
            exchange.sendResponseHeaders(200, content.size.toLong())
            exchange.responseBody.use { output ->
                var offset = 0
                while (offset < content.size) {
                    val count = minOf(64 * 1024, content.size - offset)
                    output.write(content, offset, count)
                    output.flush()
                    offset += count
                }
            }
        }
        val destination = File(folder.root, "cancelled.drp")
        val part = File(folder.root, "cancelled.drp.part")
        val downloader = PackageDownloader(allowInsecureHttp = true)
        val progressCalls = AtomicInteger()
        val cancelRequested = AtomicBoolean(false)

        val error = runCatching {
            downloader.download(
                packageUrl(server),
                destination,
                onProgress = {
                    progressCalls.incrementAndGet()
                    if (cancelRequested.compareAndSet(false, true)) {
                        downloader.cancel()
                    }
                },
            )
        }.exceptionOrNull()

        assertTrue(error is DownloadException)
        assertEquals("Download cancelled.", error?.message)
        assertEquals(1, progressCalls.get())
        assertFalse(destination.exists())
        assertTrue(part.isFile)
        assertTrue(part.length() > 0)
    }

    @Test
    fun `deletes the partial file when the sha256 does not match`() {
        val content = payload(90_000)
        val wrongDigest = sha256(payload(90_001))
        val server = startServer { exchange -> exchange.respond(200, content) }
        val destination = File(folder.root, "bad-digest.drp")
        val part = File(folder.root, "bad-digest.drp.part")

        val error = runCatching {
            PackageDownloader(allowInsecureHttp = true).download(
                packageUrl(server),
                destination,
                expectedSha256 = wrongDigest,
            )
        }.exceptionOrNull()

        assertTrue(error is DownloadException)
        assertTrue(error?.message.orEmpty().contains("SHA-256"))
        assertFalse(part.exists())
        assertFalse(destination.exists())
    }

    @Test
    fun `accepts a matching sha256`() {
        val content = payload(70_000)
        val server = startServer { exchange -> exchange.respond(200, content) }
        val destination = File(folder.root, "good-digest.drp")
        val part = File(folder.root, "good-digest.drp.part")

        val result = PackageDownloader(allowInsecureHttp = true).download(
            packageUrl(server),
            destination,
            expectedSha256 = sha256(content),
        )

        assertEquals(content.size.toLong(), result.bytes)
        assertArrayEquals(content, destination.readBytes())
        assertFalse(part.exists())
    }

    @Test
    fun `reports a 404 response`() {
        val server = startServer { exchange ->
            exchange.respond(404, "missing".toByteArray())
        }
        val destination = File(folder.root, "missing.drp")

        val error = runCatching {
            PackageDownloader(allowInsecureHttp = true).download(packageUrl(server), destination)
        }.exceptionOrNull()

        assertTrue(error is DownloadException)
        assertTrue(error?.message.orEmpty().contains("404"))
        assertFalse(destination.exists())
    }

    private fun startServer(handler: (TestExchange) -> Unit): TestServer {
        val server = TestServer(handler)
        servers += server
        return server
    }

    private fun packageUrl(server: TestServer): String =
        "http://127.0.0.1:${server.port}/package"

    private fun payload(size: Int): ByteArray =
        ByteArray(size) { (it % 251).toByte() }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    /**
     * A one-request-per-connection HTTP/1.1 stub built on [ServerSocket].
     *
     * The Android unit-test classpath ships the `java.*` APIs but not the JDK's
     * `com.sun.net.httpserver` module, so the test server is hand-rolled. It
     * parses the request line and headers, then hands the exchange to the test
     * handler and closes the connection. Response bodies are streamed so a test
     * can cancel while bytes are still in flight.
     */
    private class TestServer(handler: (TestExchange) -> Unit) {
        // Bind the same IPv4 literal the download URL uses.
        private val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        private val acceptor = Thread {
            acceptLoop(handler)
        }.apply {
            isDaemon = true
            name = "directrun-test-http"
            start()
        }

        val port: Int get() = socket.localPort

        fun close() {
            runCatching { socket.close() }
            acceptor.interrupt()
        }

        private fun acceptLoop(handler: (TestExchange) -> Unit) {
            while (!socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: IOException) {
                    return
                }
                Thread {
                    serve(client, handler)
                }.apply {
                    isDaemon = true
                    start()
                }
            }
        }

        private fun serve(client: java.net.Socket, handler: (TestExchange) -> Unit) {
            client.use {
                try {
                    val reader = client.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                    val requestLine = reader.readLine() ?: return
                    val parts = requestLine.split(' ')
                    val headers = mutableMapOf<String, String>()
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        val separator = line.indexOf(':')
                        if (separator > 0) {
                            headers[line.substring(0, separator).trim().lowercase()] =
                                line.substring(separator + 1).trim()
                        }
                    }
                    val exchange = TestExchange(
                        method = parts.getOrElse(0) { "" },
                        path = parts.getOrElse(1) { "/" },
                        headers = headers,
                        output = client.getOutputStream(),
                    )
                    handler(exchange)
                    client.getOutputStream().flush()
                } catch (_: IOException) {
                    // A cancelled client may close the connection mid-response.
                }
            }
        }
    }

    private class TestExchange(
        val method: String,
        val path: String,
        private val headers: Map<String, String>,
        private val output: OutputStream,
    ) {
        fun header(name: String): String? = headers[name.lowercase()]

        fun respond(
            status: Int,
            body: ByteArray,
            extraHeaders: Map<String, String> = emptyMap(),
        ) {
            writeHead(status, body.size.toLong(), extraHeaders)
            output.write(body)
            output.flush()
        }

        fun sendResponseHeaders(status: Int, length: Long) {
            writeHead(status, length, emptyMap())
            output.flush()
        }

        val responseBody: OutputStream get() = output

        private fun writeHead(status: Int, length: Long, extraHeaders: Map<String, String>) {
            val head = buildString {
                append("HTTP/1.1 ").append(status).append(' ')
                append(reason(status)).append("\r\n")
                append("Content-Length: ").append(length).append("\r\n")
                append("Content-Type: application/octet-stream\r\n")
                append("Connection: close\r\n")
                extraHeaders.forEach { (name, value) ->
                    append(name).append(": ").append(value).append("\r\n")
                }
                append("\r\n")
            }
            output.write(head.toByteArray(Charsets.ISO_8859_1))
        }

        private fun reason(status: Int): String = when (status) {
            200 -> "OK"
            206 -> "Partial Content"
            400 -> "Bad Request"
            404 -> "Not Found"
            else -> "Response"
        }
    }
}
