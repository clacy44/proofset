package io.github.clacy44.creative.pipeline.generate

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.github.clacy44.creative.pipeline.generate.gemini.GeminiClient
import io.github.clacy44.creative.pipeline.generate.gemini.MAX_LAYOUT_REPLY_BYTES
import io.github.clacy44.creative.pipeline.generate.gemini.geminiClient
import io.github.clacy44.creative.pipeline.generate.gemini.imageRetry
import io.github.clacy44.creative.pipeline.generate.gemini.textRetry
import io.github.clacy44.creative.pipeline.generate.openai.OpenAiClient
import io.github.clacy44.creative.pipeline.generate.openai.openAiClient
import io.github.clacy44.creative.pipeline.generate.openai.openAiTextClient
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration
import kotlinx.coroutines.runBlocking

/**
 * The status and body of one reply of a scripted provider. Status 0 means the request gets no reply at all: the
 * connection is closed with the reason in [body] unread. An [unsized] reply declares no length (it is sent in chunks).
 */
data class HttpReply(
    val status: Int,
    val body: String,
    val headers: Map<String, String> = emptyMap(),
    val unsized: Boolean = false
) {

    val noReply: Boolean get() = status == 0
}

/** A scripted provider: the one POST body it is sent, answered with its reply. */
typealias Send = suspend (body: String) -> HttpReply

/** The most characters of a request body that a [Received] keeps. */
private const val MAX_KEPT_BODY = 256 * 1024

/** The key of every client a test builds: made up, and only ever sent to a server of this machine. */
const val TEST_KEY = "a-key-of-this-test-only"

/** What a request that reached a [FakeProvider] held: its line, every header as sent, and its body. */
class Received(
    val method: String,
    val path: String,
    val query: String?,
    val headers: Map<String, List<String>>,
    val body: String
) {

    /** The values of the header [name], whatever case the server library gives it. */
    fun header(name: String): List<String> = headers.filterKeys { it.equals(name, ignoreCase = true) }.values.flatten()

    /** Everything of the request in which a key could be: its address, every header (name and value) and the body. */
    val everything: List<String> get() = buildList {
        add(path)
        query?.let { add(it) }
        headers.forEach { (name, values) -> add(name); addAll(values) }
        add(body)
    }
}

/**
 * A stand-in for a provider's server: a server of this machine (127.0.0.1, a port the system picks, shared by every
 * test of the JVM) that answers each POST with what [script] says and keeps what it was sent. Nothing leaves the
 * machine and no key is real. A reply of status 0 is the connection closed without a reply, and every reply that is
 * not a 200 carries "Retry-After-Ms: 0" unless it names its own, so that the OpenAI SDK, which waits as long as it is
 * told, tries again at once.
 */
class FakeProvider private constructor(private val script: Send) {
    /** Every request that came to this provider, in the order they arrived. */
    val received = CopyOnWriteArrayList<Received>()

    private val path = "/p" + counter.incrementAndGet()

    /** The address of the provider, without a trailing slash: what a client takes as its base URL. */
    val baseUrl: String get() = "http://127.0.0.1:${server.address.port}$path"

    init {
        // The shared server keeps only the most recent providers (a test often drops its provider and goes on using its
        // client): an older one is forgotten, with its script and what it was sent, and so can be collected.
        synchronized(recent) {
            recent.addLast(this)

            if (recent.size > MAX_RECENT)
                server.removeContext(recent.removeFirst().path)
        }
        server.createContext(path) { exchange ->
            try {
                answer(exchange)
            } catch (_: IOException) {
                // The client went away, which is what it does when it has read as much as it will.
            } finally {
                exchange.close()
            }
        }
    }

    private fun answer(exchange: HttpExchange) {
        val body = String(exchange.requestBody.readAllBytes(), Charsets.UTF_8)
        // What is kept is the start of a body: a request that carries pictures runs to megabytes, and a test that makes
        // hundreds of them would hold them all.
        received += Received(
            exchange.requestMethod,
            exchange.requestURI.path.removePrefix(path),
            exchange.requestURI.rawQuery,
            exchange.requestHeaders.toMap(),
            body.take(MAX_KEPT_BODY)
        )

        val reply = try {
            runBlocking { script(body) }
        } catch (_: IOException) {
            // A script that throws a network error stands for a connection that gives no reply.
            HttpReply(0, "")
        } catch (e: RuntimeException) {
            HttpReply(500, e.javaClass.simpleName)
        }

        if (reply.noReply)
            return

        val bytes = reply.body.toByteArray(Charsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", "application/json")

        if (reply.status != 200 && reply.headers.keys.none { it.equals("Retry-After-Ms", ignoreCase = true) })
            exchange.responseHeaders.add("Retry-After-Ms", "0")

        reply.headers.forEach { (name, value) -> exchange.responseHeaders.add(name, value) }
        // A length of 0 makes the server send the body in chunks, with no declared length.
        val length = if (reply.unsized) 0L else bytes.size.toLong().takeIf { it > 0 } ?: -1L
        exchange.sendResponseHeaders(reply.status, length)

        if (bytes.isNotEmpty())
            exchange.responseBody.write(bytes)
    }

    /** A Gemini client of the text callers on this provider, with no wait between tries. */
    internal fun textClient(retryWait: Duration = Duration.ZERO): GeminiClient =
        geminiClient(TEST_KEY, baseUrl, textRetry(retryWait), MAX_LAYOUT_REPLY_BYTES.toLong())

    /** A Gemini client of the image generator on this provider, with no wait between tries. */
    internal fun imageClient(
        retryWait: Duration = Duration.ZERO,
        maxReplyBytes: Long = MAX_IMAGE_REPLY_BYTES
    ): GeminiClient = geminiClient(TEST_KEY, baseUrl, imageRetry(retryWait), maxReplyBytes)

    /** An OpenAI client on this provider (its address holds the API version, as the real one does). */
    internal fun openAi(maxReplyBytes: Long = MAX_IMAGE_REPLY_BYTES): OpenAiClient =
        openAiClient(TEST_KEY, "$baseUrl/v1", maxReplyBytes = maxReplyBytes)

    /** An OpenAI client of the text callers on this provider, with no wait between tries. */
    internal fun openAiText(retryWait: Duration = Duration.ZERO): OpenAiClient = openAiTextClient(TEST_KEY, "$baseUrl/v1", retryWait)

    companion object {
        private val counter = AtomicInteger()

        private const val MAX_RECENT = 32

        private val recent = ArrayDeque<FakeProvider>()

        private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            executor = Executors.newCachedThreadPool { task -> Thread(task).apply { isDaemon = true } }
            start()
        }

        /** A provider that answers each request with what [script] says. */
        fun of(script: Send): FakeProvider = FakeProvider(script)

        /** A provider that answers each request with the next of [replies], and the last one again after that. */
        fun replying(vararg replies: HttpReply): FakeProvider {
            val taken = AtomicInteger()
            return FakeProvider { replies[minOf(taken.getAndIncrement(), replies.size - 1)] }
        }
    }
}
