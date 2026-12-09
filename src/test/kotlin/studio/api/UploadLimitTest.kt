package io.github.clacy44.creative.studio.api

import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApp
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import java.io.IOException
import java.io.OutputStream
import java.net.Socket
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir

/**
 * What a browser (or a proxy in front of one) does, over a real socket: it keeps sending the file while it waits for
 * the answer, and it can only report the answer once its request is finished. The server must therefore take in what is
 * left of an over-sized body (up to a cap) before it sends the 413, instead of answering at once and leaving the sender
 * mid-stream. Ktor's test engine cannot show this, because it has no connection to be in the middle of.
 */
class UploadLimitTest {
    @TempDir
    lateinit var dir: Path

    private val boundary = "----studio-test-boundary"
    private val chunk = ByteArray(64 * 1024)

    private fun head() = "--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"big.png\"\r\nContent-Type: image/png\r\n\r\n"
    private fun tail() = "\r\n--$boundary\r\nContent-Disposition: form-data; name=\"meta\"\r\n\r\n{\"brandId\":\"larkwell\",\"kind\":\"hero\"}\r\n--$boundary--\r\n"

    private class Upload(
        val megabytes: Int,
        val chunked: Boolean
    )

    private fun OutputStream.part(upload: Upload, bytes: ByteArray) {
        if (upload.chunked)
            write("${Integer.toHexString(bytes.size)}\r\n".toByteArray())

        write(bytes)

        if (upload.chunked)
            write("\r\n".toByteArray())
    }

    /** Sends [from] to [to] megabytes of file data (the first call also sends the part header). */
    private fun OutputStream.sendMegabytes(upload: Upload, from: Int, to: Int) {
        if (from == 0)
            part(upload, head().toByteArray())

        repeat((to - from) * 16) { part(upload, chunk) }
        flush()
    }

    /**
     * Posts [upload] and returns the status line and body of the answer, after checking that the answer did not arrive
     * while the browser still had most of the file to send and that the browser's connection stayed up to the end.
     */
    private fun answerTo(upload: Upload): String {
        val app = testApp(dir)
        val server = embeddedServer(Netty, port = 0, host = "127.0.0.1") { studioModule(app) }.start(wait = false)

        try {
            val port = runBlocking { server.engine.resolvedConnectors().first().port }
            Socket("127.0.0.1", port).use { socket ->
                socket.soTimeout = 60_000
                val total = head().length + upload.megabytes * 1024 * 1024 + tail().length
                val framing = if (upload.chunked) "Transfer-Encoding: chunked" else "Content-Length: $total"
                val out = socket.getOutputStream()
                out.write("POST /api/assets HTTP/1.1\r\nHost: 127.0.0.1\r\n$STUDIO_REQUEST_HEADER: 1\r\nContent-Type: multipart/form-data; boundary=$boundary\r\n$framing\r\n\r\n".toByteArray())

                // 26 MB are sent, which is past the limit of every kind of check, and the rest is held back.
                val firstPart = 26
                var failure: IOException? = null
                val release = CountDownLatch(1)
                val sender = Thread {
                    try {
                        out.sendMegabytes(upload, 0, firstPart)
                        release.await()
                        out.sendMegabytes(upload, firstPart, upload.megabytes)
                        out.part(upload, tail().toByteArray())

                        if (upload.chunked)
                            out.write("0\r\n\r\n".toByteArray())

                        out.flush()
                    } catch (e: IOException) {
                        failure = e
                    }
                }.apply { start() }

                Thread.sleep(1500)
                assertEquals(
                    0,
                    socket.getInputStream().available(),
                    "the answer came while the browser still had data to send"
                )
                release.countDown()
                val reader = socket.getInputStream().bufferedReader()
                val status = reader.readLine() ?: ""
                val headers = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                val length = headers.firstOrNull { it.startsWith("content-length", ignoreCase = true) }?.substringAfter(
                    ":"
                )?.trim()?.toInt() ?: 0
                val body = CharArray(length).also { reader.read(it, 0, length) }
                sender.join(60_000)
                assertNull(failure, "the connection was dropped while the browser was still sending: $failure")
                return status + "\n" + String(body)
            }
        } finally {
            server.stop(0, 0)
        }
    }

    @Test
    fun `an upload that declares too large a size is answered 413 once the browser has finished sending`() {
        val answer = answerTo(Upload(megabytes = 30, chunked = false))
        assertTrue(answer.startsWith("HTTP/1.1 413"), answer.take(200))
        assertTrue("\"code\":\"too_large\"" in answer, answer.take(300))
    }

    /**
     * Restated for S6. This test used to send a multipart body with no declared length and expect the 413 to come while
     * it streamed. A multipart upload that does not say how long it is is now refused at once with 411, before any of
     * it is read, so what is checked is that refusal over a real connection (the over-size cap on a streamed body is
     * still checked for JSON bodies in ApiSupportTest).
     */
    @Test
    fun `an upload that declares no length is refused 411 before any of it is read`() {
        val app = testApp(dir)
        val server = embeddedServer(Netty, port = 0, host = "127.0.0.1") { studioModule(app) }.start(wait = false)

        try {
            val port = runBlocking { server.engine.resolvedConnectors().first().port }
            Socket("127.0.0.1", port).use { socket ->
                socket.soTimeout = 30_000
                val upload = Upload(megabytes = 0, chunked = true)
                val out = socket.getOutputStream()
                out.write("POST /api/assets HTTP/1.1\r\nHost: 127.0.0.1\r\n$STUDIO_REQUEST_HEADER: 1\r\nContent-Type: multipart/form-data; boundary=$boundary\r\nTransfer-Encoding: chunked\r\n\r\n".toByteArray())
                out.part(upload, head().toByteArray())
                out.part(upload, tail().toByteArray())
                out.write("0\r\n\r\n".toByteArray())
                out.flush()
                val reader = socket.getInputStream().bufferedReader()
                val status = reader.readLine() ?: ""
                val headers = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                val length = headers.firstOrNull { it.startsWith("content-length", ignoreCase = true) }?.substringAfter(
                    ":"
                )?.trim()?.toInt() ?: 0
                val body = CharArray(length).also { reader.read(it, 0, length) }
                assertTrue(status.startsWith("HTTP/1.1 411"), status)
                assertTrue("\"code\":\"length_required\"" in String(body), String(body).take(300))
            }
        } finally {
            server.stop(0, 0)
        }
    }
}
