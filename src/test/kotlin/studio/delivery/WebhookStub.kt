package io.github.clacy44.creative.studio.delivery

import com.sun.net.httpserver.HttpServer
import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.generate.Received
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.HttpUrl.Companion.toHttpUrl

/** The path every test address has: made up, 16 or more characters after the leading slash. */
const val STUB_PATH = "/hooks/q7Vd3mXk9TzR2wLp5NbY8sHc"

/**
 * A receiver of this machine for the tests of the delivery: a server on 127.0.0.1 and a port the system picks, which
 * answers each request with what [script] says and keeps what it was sent (the whole body). A reply of status 0 is the
 * connection closed with no answer. It is closed with [close], which each test class calls in its own teardown; nothing it
 * is sent leaves the machine and the key it is sent is made up.
 */
class WebhookStub(private val script: (Received) -> HttpReply) : AutoCloseable {
    /** Every request that came, in the order it arrived. */
    val received = CopyOnWriteArrayList<Received>()

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

    /** The address of the server, without a path. */
    val baseUrl: String get() = "http://127.0.0.1:${server.address.port}"

    /** A webhook that posts to [path] of this server with [key]. */
    fun hook(path: String = STUB_PATH, key: String = TEST_HOOK_KEY): Webhook = Webhook("$baseUrl$path".toHttpUrl(), key)

    init {
        server.executor = Executors.newCachedThreadPool { task -> Thread(task).apply { isDaemon = true } }
        server.createContext("/") { exchange ->
            try {
                val body = String(exchange.requestBody.readAllBytes(), Charsets.UTF_8)
                val request = Received(
                    exchange.requestMethod,
                    exchange.requestURI.path,
                    exchange.requestURI.rawQuery,
                    exchange.requestHeaders.toMap(),
                    body
                )
                received += request
                val reply = script(request)

                if (!reply.noReply) {
                    val bytes = reply.body.toByteArray(Charsets.UTF_8)
                    reply.headers.forEach { (name, value) -> exchange.responseHeaders.add(name, value) }
                    exchange.sendResponseHeaders(reply.status, if (reply.unsized) 0L else if (bytes.isEmpty()) -1L else bytes.size.toLong())

                    if (bytes.isNotEmpty())
                        exchange.responseBody.write(bytes)
                }
            } catch (_: IOException) {
                // The client went away, which is what it does when it has read as much as it will.
            } finally {
                exchange.close()
            }
        }
        server.start()
    }

    override fun close() = server.stop(0)
}

/** The stubs of a test class, closed together in its teardown. */
class Stubs : AutoCloseable {
    private val open = CopyOnWriteArrayList<AutoCloseable>()

    /** A receiver that answers with each of [replies] in turn, and the last again after that; closed with this set. */
    fun replying(vararg replies: HttpReply): WebhookStub {
        val taken = AtomicInteger()

        return of { replies[minOf(taken.getAndIncrement(), replies.size - 1)] }
    }

    /** A receiver that answers with what [script] says; closed with this set. */
    fun of(script: (Received) -> HttpReply): WebhookStub = WebhookStub(script).also { open += it }

    /** Adds [stub], which is closed with this set. */
    fun <T : AutoCloseable> hold(stub: T): T = stub.also { open += it }

    override fun close() = open.forEach { it.close() }
}

/** A webhook at a port of this machine where nothing listens: the port was free a moment ago and is closed again. */
fun deadHook(): Webhook {
    val port = ServerSocket(0).use { it.localPort }

    return Webhook("http://127.0.0.1:$port$STUB_PATH".toHttpUrl(), TEST_HOOK_KEY)
}
