package io.github.clacy44.creative.pipeline.generate.impl

import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.http.HttpTimeoutException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking

/** The GET transport of the key check, over a server of this test on the loopback address: no provider is reached. */
class GetJsonTest {
    private val seen = CopyOnWriteArrayList<String>()
    private val server: HttpServer = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).also { it.start() }
    private val base get() = "http://127.0.0.1:${server.address.port}"

    @AfterTest
    fun stop() = server.stop(0)

    private fun serve(path: String, status: Int = 200, body: String = "{}", pauseMs: Long = 0) {
        server.createContext(path) { exchange: HttpExchange ->
            seen += exchange.requestMethod + " " + exchange.requestURI + " token=" + exchange.requestHeaders.getFirst("x-test-token") + " accept=" + exchange.requestHeaders.getFirst("Accept") +
                " bytes=" + exchange.requestBody.readAllBytes().size
            if (pauseMs > 0) Thread.sleep(pauseMs)
            val bytes = body.toByteArray()
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
    }

    @Test
    fun `it sends one GET with the headers and no body, and returns the status and the body of the reply`() = runBlocking {
        serve("/list", 401, """{"error": "no"}""")
        val reply = getJson(
            "$base/list?pageSize=1",
            mapOf("x-test-token" to "test-token-value"),
            "Test",
            1024,
            5.seconds
        )
        assertEquals(401, reply.status)
        assertEquals("""{"error": "no"}""", reply.body)
        assertEquals(
            listOf("GET /list?pageSize=1 token=test-token-value accept=application/json bytes=0"),
            seen.toList()
        )
    }

    @Test
    fun `a reply larger than the limit is refused after the limit, and one at the limit is read`() = runBlocking {
        serve("/big", body = "x".repeat(2000))
        assertEquals(2000, getJson("$base/big", emptyMap(), "Test", 2000, 5.seconds).body.length)
        val e = assertFailsWith<ImageGenerationException> { getJson("$base/big", emptyMap(), "Test", 1999, 5.seconds) }
        assertTrue(e.message.orEmpty().contains("Test"))
    }

    @Test
    fun `a reply that does not come in time is a timeout that is thrown, and a refused connection is status 0`() = runBlocking {
        serve("/slow", pauseMs = 3000)
        assertFailsWith<HttpTimeoutException> { getJson("$base/slow", emptyMap(), "Test", 1024, 300.milliseconds) }
        val closed = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).also { it.start() }
        val url = "http://127.0.0.1:${closed.address.port}/x"
        closed.stop(0)
        assertTrue(getJson(url, emptyMap(), "Test", 1024, 2.seconds).noReply)
    }

    @Test
    fun `a header value the transport cannot carry is refused without quoting it`() = runBlocking {
        val e = assertFailsWith<ImageGenerationException> { getJson("$base/x", mapOf("x-test-token" to "test token with a space\u200b"), "Test", 1024, 2.seconds) }
        assertFalse(e.message.orEmpty().contains("test token"))
        assertEquals(emptyList(), seen.toList(), "nothing was sent")
    }
}
