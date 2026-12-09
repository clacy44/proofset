package io.github.clacy44.creative.pipeline.generate

import io.github.clacy44.creative.pipeline.generate.openai.probeOpenAiKey
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

/**
 * A server closes an idle connection when it likes. The clients keep none open for another call: one that did would
 * send its next request on a connection that is gone, and (as the client does not try again by itself, so that the
 * retry rule counts requests) that call would get no reply. This server answers each request and closes the connection
 * at once, so that a connection kept would be dead by the next call.
 */
class StaleConnectionTest {
    private class ClosingServer : AutoCloseable {
        private val socket = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        val requests = AtomicInteger()
        val baseUrl: String get() = "http://127.0.0.1:${socket.localPort}"

        init {
            thread(isDaemon = true) {
                try {
                    while (true) {
                        val connection = socket.accept()
                        thread(isDaemon = true) { answerAndClose(connection) }
                    }
                } catch (_: SocketException) {
                    // Closed by the test.
                }
            }
        }

        private fun answerAndClose(connection: Socket) {
            connection.use { answer(it) }
        }

        private fun answer(connection: Socket) {
            val input = connection.getInputStream()
            val seen = StringBuilder()
            while (!seen.endsWith("\r\n\r\n")) seen.append(input.read().takeIf { b -> b >= 0 }?.toChar() ?: return)
            requests.incrementAndGet()
            val body = """{"object":"list","data":[]}"""
            // A keep-alive reply, and then the close that a server makes of an idle connection.
            connection.getOutputStream().write(
                ("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\n" +
                    "Connection: keep-alive\r\n\r\n" + body).toByteArray()
            )
            connection.getOutputStream().flush()
        }

        override fun close() = socket.close()
    }

    @Test
    fun `a key check after the server closed the connection of the one before gets its reply`() = runBlocking {
        ClosingServer().use { server ->
            repeat(3) {
                assertTrue(probeOpenAiKey(TEST_KEY, server.baseUrl + "/v1").listed, "check number ${it + 1}")
                // Time for the server's close to reach the client, so that a connection kept would be known dead.
                delay(300.milliseconds)
            }
            assertEquals(3, server.requests.get())
        }
    }
}
