package io.github.clacy44.creative.pipeline.generate

import io.github.clacy44.creative.pipeline.generate.gemini.GeminiClient
import io.github.clacy44.creative.pipeline.generate.gemini.MAX_LAYOUT_REPLY_BYTES
import io.github.clacy44.creative.pipeline.generate.gemini.geminiClient
import io.github.clacy44.creative.pipeline.generate.gemini.textRetry
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.time.Duration
import kotlin.time.TimeSource

/**
 * A server of this machine that takes every request and never answers it, and notes when the client lets go of the
 * connection. It tells a call that was ended (the socket closed) from one that only stopped waiting (the socket left
 * open to run to its own time-out). A request is counted when its first bytes arrive. A [reply] writes to the
 * connection once the request has begun to arrive (the server holds on after it).
 */
class HoldingServer(private val reply: (OutputStream) -> Unit = {}) : AutoCloseable {
    private val socket = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    private val arrived = AtomicInteger()
    private val letGo = Semaphore(0)

    /** The address a client takes as its base URL. */
    val baseUrl: String get() = "http://127.0.0.1:${socket.localPort}"

    /** The requests that have arrived. */
    val requests: Int get() = arrived.get()

    init {
        thread(isDaemon = true, name = "holding-server") {
            try {
                while (true) {
                    val connection = socket.accept()
                    thread(isDaemon = true, name = "holding-connection") { hold(connection) }
                }
            } catch (_: SocketException) {
                // Closed by the test.
            }
        }
    }

    private fun hold(connection: Socket) = connection.use {
        try {
            val input = it.getInputStream()
            val buffer = ByteArray(8192)
            var first = true
            while (input.read(buffer) >= 0) {
                if (first) {
                    arrived.incrementAndGet()
                    thread(isDaemon = true, name = "holding-reply") { answer(it) }
                }
                first = false
            }
        } catch (_: IOException) {
            // A reset ends the connection as a close does.
        }
        letGo.release()
    }

    private fun answer(connection: Socket) {
        try {
            reply(connection.getOutputStream())
        } catch (_: IOException) {
            // The client let go of the connection, which is what a call that is ended does.
        }
    }

    /** True when [count] requests have arrived within [within]. */
    fun awaitRequests(count: Int, within: Duration): Boolean {
        val end = TimeSource.Monotonic.markNow() + within
        while (arrived.get() < count) {
            if (end.hasPassedNow()) return false
            Thread.sleep(10)
        }
        return true
    }

    /** True when the client let go of [count] connections within [within]. */
    fun awaitLetGo(count: Int, within: Duration): Boolean =
        letGo.tryAcquire(count, within.inWholeMilliseconds, TimeUnit.MILLISECONDS)

    /** A Gemini client of the text callers on this server. */
    internal fun textClient(): GeminiClient =
        geminiClient(TEST_KEY, baseUrl, textRetry(Duration.ZERO), MAX_LAYOUT_REPLY_BYTES.toLong())

    override fun close() = socket.close()

    companion object {
        private const val TRICKLE_BYTES = 600

        private fun head(length: Long) =
            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: $length\r\n\r\n".toByteArray()

        /** A server that answers with the head of a reply of [length] bytes, and sends nothing of its body. */
        fun declaring(length: Long) = HoldingServer { out ->
            out.write(head(length))
            out.flush()
        }

        /**
         * A server that answers with the head of a very long reply and then one byte every [every], so that no read of
         * the client ever waits long and only a limit on the whole call can end it.
         */
        fun trickling(every: Duration) = HoldingServer { out ->
            out.write(head(Int.MAX_VALUE.toLong()))
            out.write('{'.code)
            repeat(TRICKLE_BYTES) {
                Thread.sleep(every.inWholeMilliseconds)
                out.write(' '.code)
                out.flush()
            }
        }
    }
}
