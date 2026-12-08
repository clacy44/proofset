package io.github.clacy44.creative.pipeline.generate.impl

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.LayoutText
import io.github.clacy44.creative.pipeline.generate.ProviderFailure
import io.github.clacy44.creative.pipeline.generate.providerFailure
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * A reply of a layout writer is read through a stream and never held past the limit. A server of this machine stands in
 * for the provider (a port the system picks, 127.0.0.1 only); nothing leaves the machine and no key is real.
 */
class LayoutReplyLimitTest {
    private var server: HttpServer? = null
    private val executor = Executors.newCachedThreadPool()

    /** Released when the test is over, so that a handler that waits for it lets go. */
    private val over = CountDownLatch(1)

    @AfterTest
    fun stop() {
        over.countDown()
        server?.stop(0)
        executor.shutdownNow()
    }

    private fun serve(handler: (HttpExchange) -> Unit): String {
        val started = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        started.createContext("/") { exchange ->
            try {
                handler(exchange)
            } catch (e: IOException) {
                // The client went away, which is what it does when it has read as much as it will.
            } finally {
                exchange.close()
            }
        }
        started.executor = executor
        started.start()
        server = started
        return "http://127.0.0.1:${started.address.port}/"
    }

    private val key = "a-key-of-this-test-only"

    private fun writerFor(url: String) = geminiLayoutWriter(key, "some-model", url = url)

    private fun failureOf(e: Throwable): ProviderFailure = assertNotNull(e.providerFailure)

    private class Endless : InputStream() {
        var taken = 0L

        override fun read(): Int {
            taken++
            return 'x'.code
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            taken += len
            b.fill('x'.code.toByte(), off, off + len)
            return len
        }
    }

    @Test
    fun `a stream of more than the limit is refused after the limit and one byte, and one of exactly the limit is read whole`() {
        val endless = Endless()
        assertNull(readAtMost(endless, MAX_LAYOUT_REPLY_BYTES.toLong()))
        assertEquals(
            MAX_LAYOUT_REPLY_BYTES + 1L,
            endless.taken,
            "no more than 524,289 bytes were taken from a stream that never ends"
        )
        assertEquals(
            MAX_LAYOUT_REPLY_BYTES,
            readAtMost(
                ByteArray(MAX_LAYOUT_REPLY_BYTES) { 'y'.code.toByte() }.inputStream(),
                MAX_LAYOUT_REPLY_BYTES.toLong()
            )?.size
        )
        assertNull(readAtMost(ByteArray(MAX_LAYOUT_REPLY_BYTES + 1).inputStream(), MAX_LAYOUT_REPLY_BYTES.toLong()))
        assertContentEquals(ByteArray(0), readAtMost(ByteArray(0).inputStream(), 10))
    }

    @Test
    fun `a chunked reply of 2 MB is refused with the too-large sentence`() {
        val url = serve { exchange ->
            exchange.sendResponseHeaders(200, 0)
            val chunk = ByteArray(16 * 1024) { 'x'.code.toByte() }
            repeat(128) { exchange.responseBody.write(chunk) }
        }
        val e = assertFailsWith<ImageGenerationException> { runBlocking { withTimeout(30_000) { writerFor(url).write("the rules", "the request") } } }
        assertEquals("Gemini sent a reply that was too large", failureOf(e).summary)
        assertEquals("Gemini sent a reply of more than 512 KB, which is not read", e.message)
    }

    @Test
    fun `a reply that declares more than the limit is refused at once, without waiting for its body`() {
        val url = serve { exchange ->
            exchange.sendResponseHeaders(200, 2_000_000)
            exchange.responseBody.write(ByteArray(100) { 'x'.code.toByte() })
            exchange.responseBody.flush()
            over.await(60, TimeUnit.SECONDS)
        }
        val e = assertFailsWith<ImageGenerationException> { runBlocking { withTimeout(15_000) { writerFor(url).write("the rules", "the request") } } }
        assertEquals("Gemini sent a reply that was too large", failureOf(e).summary)
    }

    @Test
    fun `a reply under the limit is read through the stream as it was sent`() {
        val good = (javaClass.getResourceAsStream("/layout-answers/good-split-window.json") ?: error("no recorded answer")).use { String(it.readAllBytes(), Charsets.UTF_8) }
        val url = serve { exchange ->
            val body = good.toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.write(body)
        }
        val answer = assertIs<LayoutText>(runBlocking { writerFor(url).write("the rules", "the request") })
        assertTrue(answer.text.startsWith("{\"name\":\"Split Window\""), answer.text.take(40))
    }

    /** What a request that reached the stand-in held: its line, every header as sent, and its body. */
    private class Received(
        val line: String,
        val headers: Map<String, List<String>>,
        val body: String
    )

    @Test
    fun `the key is the value of the x-goog-api-key header of a request that was sent, and is nowhere else in it`() {
        val good = (javaClass.getResourceAsStream("/layout-answers/good-split-window.json") ?: error("no recorded answer")).use { String(it.readAllBytes(), Charsets.UTF_8) }
        val received = CopyOnWriteArrayList<Received>()
        val url = serve { exchange ->
            received += Received(
                exchange.requestMethod + " " + exchange.requestURI + " " + exchange.protocol,
                exchange.requestHeaders.toMap(),
                String(exchange.requestBody.readAllBytes(), Charsets.UTF_8)
            )
            val body = good.toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.write(body)
        }
        assertIs<LayoutText>(runBlocking { writerFor(url).write("the rules", "the request") })
        val sent = received.single()
        assertEquals("POST", sent.line.substringBefore(' '))
        // The one place of the key is a header; the lookup is by the name the provider documents, whatever case the
        // server library gives it.
        val keyHeaders = sent.headers.filterKeys { it.equals("x-goog-api-key", ignoreCase = true) }
        assertEquals(listOf(key), keyHeaders.values.single())
        assertFalse(key in sent.line, "the key is not in the request line, so not in the address")
        assertEquals(
            emptyList(),
            sent.headers
                .filterKeys { !it.equals("x-goog-api-key", ignoreCase = true) }
                .filterValues { values -> values.any { key in it } }
                .keys
                .toList()
        )
        assertEquals(emptyList(), sent.headers.keys.filter { key in it }, "nor in the name of a header")
        assertFalse(key in sent.body, "nor in the body")
        assertTrue(
            sent.body.contains("\"input\":\"the request\""),
            "the control: the body that was read is the request"
        )
    }

    @Test
    fun `an error body under the limit is told as before`() {
        val refusing = serve { exchange ->
            val body = """{"error":{"code":400,"message":"The model is not available."}}""".toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(400, body.size.toLong())
            exchange.responseBody.write(body)
        }
        val e = assertFailsWith<ImageGenerationException> { runBlocking { writerFor(refusing).write("the rules", "the request") } }
        assertEquals("Gemini returned HTTP 400", failureOf(e).summary)
        assertEquals("The model is not available.", failureOf(e).reason)
    }
}
