package dev.directrun.core.runtime

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpHandler
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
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

    private val servers = mutableListOf<HttpServer>()

    @After
    fun stopServers() {
        servers.forEach { it.stop(0) }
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
            val range = exchange.requestHeaders.getFirst("Range")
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

    private fun startServer(handler: (HttpExchange) -> Unit): HttpServer {
        val server = HttpServer.create(InetSocketAddress(0), 0)
        server.createContext(
            "/package",
            HttpHandler { exchange ->
                try {
                    handler(exchange)
                } catch (_: IOException) {
                    // A cancelled client may close the connection mid-response.
                } finally {
                    exchange.close()
                }
            },
        )
        server.start()
        servers += server
        return server
    }

    private fun packageUrl(server: HttpServer): String =
        "http://127.0.0.1:${server.address.port}/package"

    private fun HttpExchange.respond(
        status: Int,
        body: ByteArray,
        headers: Map<String, String> = emptyMap(),
    ) {
        headers.forEach { (name, value) -> responseHeaders.set(name, value) }
        sendResponseHeaders(status, body.size.toLong())
        responseBody.use { it.write(body) }
    }

    private fun payload(size: Int): ByteArray =
        ByteArray(size) { (it % 251).toByte() }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
}
