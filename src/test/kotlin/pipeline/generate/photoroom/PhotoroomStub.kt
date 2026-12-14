package io.github.clacy44.creative.pipeline.generate.photoroom

import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** What a request that reached a [PhotoroomStub] held: its line, every header as sent, and its whole body as bytes. */
class PhotoroomRequest(
    val method: String,
    val path: String,
    val query: String?,
    val headers: Map<String, List<String>>,
    val body: ByteArray
) {

    /** The values of the header [name], whatever case the server library gives it. */
    fun header(name: String): List<String> = headers.filterKeys { it.equals(name, ignoreCase = true) }.values.flatten()
}

/**
 * The answer of a [PhotoroomStub]: [status] (0 closes the connection with no answer), the [body] bytes, the [headers], and
 * a wait of [delayMs] before it is sent.
 */
class PhotoroomReply(
    val status: Int,
    val body: ByteArray = ByteArray(0),
    val headers: Map<String, String> = emptyMap(),
    val delayMs: Long = 0
)

/**
 * A stand-in for Photoroom's server: a server of this machine (127.0.0.1, a port the system picks) that answers each
 * request with what [script] says and keeps what it was sent, bodies as bytes. Nothing leaves the machine and no key is
 * real. It is closed with [close], which each test class calls in its own teardown.
 */
class PhotoroomStub(private val script: (PhotoroomRequest) -> PhotoroomReply) : AutoCloseable {
    /** Every request that came, in the order it arrived. */
    val received = CopyOnWriteArrayList<PhotoroomRequest>()

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

    /** The address of the server, without a path. */
    val baseUrl: String get() = "http://127.0.0.1:${server.address.port}"

    /** The address a call takes as the place to send a picture. */
    val segmentUrl: String get() = "$baseUrl/v1/segment"

    init {
        server.executor = Executors.newCachedThreadPool { task -> Thread(task).apply { isDaemon = true } }
        server.createContext("/") { exchange ->
            try {
                val request = PhotoroomRequest(
                    exchange.requestMethod,
                    exchange.requestURI.path,
                    exchange.requestURI.rawQuery,
                    exchange.requestHeaders.toMap(),
                    exchange.requestBody.readAllBytes()
                )
                received += request
                val reply = script(request)

                if (reply.delayMs > 0)
                    Thread.sleep(reply.delayMs)

                if (reply.status != 0) {
                    reply.headers.forEach { (name, value) -> exchange.responseHeaders.add(name, value) }
                    exchange.sendResponseHeaders(reply.status, if (reply.body.isEmpty()) -1L else reply.body.size.toLong())

                    if (reply.body.isNotEmpty())
                        exchange.responseBody.write(reply.body)
                }
            } catch (_: IOException) {
                // The client went away, which is what it does when it has waited as long as it will.
            } finally {
                exchange.close()
            }
        }
        server.start()
    }

    override fun close() = server.stop(0)
}

/** A [PhotoroomStub] that answers with each of [replies] in turn, and the last again after that. */
fun photoroomStubReplying(vararg replies: PhotoroomReply): PhotoroomStub {
    val taken = AtomicInteger()

    return PhotoroomStub { replies[minOf(taken.getAndIncrement(), replies.size - 1)] }
}
