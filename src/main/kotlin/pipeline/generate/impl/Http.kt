package io.github.clacy44.creative.pipeline.generate.impl

import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.MAX_QUOTED_CHARACTERS
import io.github.clacy44.creative.pipeline.generate.providerError
import io.github.clacy44.creative.pipeline.onOneLine
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.HttpTimeoutException
import java.util.Base64
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.future.await
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** How long the first retry waits; the second waits twice as long. */
internal val DEFAULT_RETRY_WAIT = 2.seconds

/** Reads provider replies, ignoring the many fields this code does not use. */
internal val replyJson = Json { ignoreUnknownKeys = true }

/** The most requests one call sends when the provider does not answer or fails: the first and two more. */
private const val SEND_TRIES = 3
private val CONNECT_TIMEOUT = 20.seconds
private val REQUEST_TIMEOUT = 180.seconds

private val client = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT.toJavaDuration()).build()

/** The transport a provider class is given: one POST of [body], answered with its reply. Tests pass a scripted one. */
typealias Send = suspend (body: String) -> HttpReply

/** The status and body of one reply. Status 0 means the request got no reply at all, with the reason in [body]. */
data class HttpReply(
    val status: Int,
    val body: String
) {
    val noReply: Boolean get() = status == 0
    val rateLimited: Boolean get() = status == 429
    val serverError: Boolean get() = status >= 500
}

private fun keyRefused(provider: String) = ImageGenerationException(
    "$provider: the API key contains characters an HTTP header cannot carry"
)

/**
 * Sends one JSON POST without blocking a thread. The request timeout is long because image generation is slow. A header
 * the JDK refuses (a key with a character a header cannot carry) is reported as [provider] saying so, without the
 * value: the JDK's own error quotes the whole value. With [maxBytes] the reply is read as a stream and never held past
 * that many bytes: a reply that declares more, or turns out to hold more, is a "too large" failure after at most
 * [maxBytes] + 1 bytes have been read (without it the whole reply is read, as the image providers need).
 */
suspend fun postJson(
    url: String,
    headers: Map<String, String>,
    body: String,
    provider: String,
    maxBytes: Long? = null
): HttpReply {
    // The JDK accepts some characters a server will not (it sends a curly quote as it is), so the check is made here as
    // well as by the JDK.
    if (headers.values.any { value -> value.any { it.code !in 0x20..0x7E } }) {
        throw keyRefused(provider)
    }
    val request = try {
        HttpRequest.newBuilder(URI.create(url))
            .timeout(REQUEST_TIMEOUT.toJavaDuration())
            .header("Content-Type", "application/json")
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build()
    } catch (_: IllegalArgumentException) {
        throw keyRefused(provider)
    }
    return try {
        if (maxBytes == null) {
            val response = client.sendAsync(request, HttpResponse.BodyHandlers.ofString()).await()
            HttpReply(response.statusCode(), response.body())
        } else {
            sendBounded(request, provider, maxBytes)
        }
    } catch (e: IOException) {
        // A refused connection can arrive as a ConnectException with no message.
        HttpReply(0, e.message ?: e.javaClass.simpleName)
    }
}

/**
 * Sends one JSON GET without blocking a thread and reads the reply through a stream, never past [maxBytes] (a larger
 * reply is a "too large" failure). Nothing is retried. A header the JDK refuses is reported as [provider] saying so,
 * without the value. A request that gets no reply is status 0; one that outlasts [timeout] throws
 * [HttpTimeoutException], so that a caller can tell a timeout from no answer.
 */
suspend fun getJson(
    url: String,
    headers: Map<String, String>,
    provider: String,
    maxBytes: Long,
    timeout: Duration
): HttpReply {
    if (headers.values.any { value -> value.any { it.code !in 0x20..0x7E } }) throw keyRefused(provider)
    val request = try {
        HttpRequest.newBuilder(URI.create(url))
            .timeout(timeout.toJavaDuration())
            .header("Accept", "application/json")
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .GET()
            .build()
    } catch (_: IllegalArgumentException) {
        throw keyRefused(provider)
    }
    return try {
        sendBounded(request, provider, maxBytes)
    } catch (e: HttpTimeoutException) {
        throw e
    } catch (e: IOException) {
        HttpReply(0, e.message ?: e.javaClass.simpleName)
    }
}

/** The failure of a reply of more than [maxBytes] bytes. */
internal fun replyTooLarge(provider: String, maxBytes: Long) =
    providerError(
        "$provider sent a reply of more than ${maxBytes / 1024} KB, which is not read",
        "$provider sent a reply that was too large"
    )

/**
 * Sends [request] and reads the reply through a stream: refused at once when it declares more than [maxBytes], and read
 * no further than [maxBytes] + 1 bytes.
 */
private suspend fun sendBounded(request: HttpRequest, provider: String, maxBytes: Long): HttpReply {
    val response = client.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream()).await()
    response.body().use { stream ->
        val declared = response.headers().firstValueAsLong("Content-Length")
        if (declared.isPresent && declared.asLong > maxBytes) throw replyTooLarge(provider, maxBytes)
        // Interruptible, so that a time limit above this call ends a read that waits for a slow sender.
        val bytes = runInterruptible(Dispatchers.IO) { readAtMost(stream, maxBytes) } ?: throw replyTooLarge(provider, maxBytes)
        return HttpReply(response.statusCode(), String(bytes, Charsets.UTF_8))
    }
}

/**
 * All of [stream] when it holds at most [maxBytes] bytes; null when it holds more, and then no more than [maxBytes] + 1
 * bytes have been read.
 */
internal fun readAtMost(stream: InputStream, maxBytes: Long): ByteArray? {
    val bytes = stream.readNBytes((maxBytes + 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
    return bytes.takeIf { it.size <= maxBytes }
}

/**
 * Calls [send] up to [SEND_TRIES] times, retrying when there was no reply, a 429 or a server error. It waits [wait]
 * before the second attempt and twice that before the third, and returns the first reply that is not retryable. The
 * images send through this.
 */
suspend fun sendWithRetries(wait: Duration, send: suspend () -> HttpReply): HttpReply =
    sendTrying(wait, send) { it.noReply || it.rateLimited || it.serverError }

/**
 * Like [sendWithRetries] but a 429 ends the call at once: the provider is limiting the account, and each further
 * request would be one more after it. The layout writer, the subject locator and the design looker send through this.
 */
suspend fun sendUnlessLimited(wait: Duration, request: suspend () -> HttpReply): HttpReply =
    sendTrying(wait, request) { it.noReply || it.serverError }

/**
 * Sends up to [SEND_TRIES] times while [retry] holds for the reply, waiting [wait] before the second try and twice that
 * before the third.
 */
private suspend fun sendTrying(
    wait: Duration,
    send: suspend () -> HttpReply,
    retry: (HttpReply) -> Boolean
): HttpReply {
    var reply = send()
    for (attempt in 1 until SEND_TRIES) {
        if (!retry(reply)) break
        delay(wait * attempt)
        reply = send()
    }
    return reply
}

/**
 * The steps shared by every provider that answers one JSON POST with an inline Base64 image: send with retries,
 * turn a failed status into an [ImageGenerationException], pull the Base64 text out of the reply body with
 * [imageData], and decode it. [imageData] throws [SerializationException] for a body it cannot read, which becomes
 * "could not be read", and [ImageGenerationException] when the reply holds no image, which passes through untouched.
 */
internal suspend fun requestImage(
    provider: String,
    retryWait: Duration,
    imageData: (replyBody: String) -> String,
    send: suspend () -> HttpReply
): ByteArray {
    val data = parseReply(provider, sendWithRetries(retryWait, send), imageData)
    return try {
        Base64.getDecoder().decode(data)
    } catch (_: IllegalArgumentException) {
        throw providerError(
            "$provider sent image data that is not valid Base64",
            "$provider sent image data that is not valid Base64"
        )
    }
}

/**
 * What a call comes to once it has its [reply]: a status other than 200 is a [statusFailure], and [parse] reads the
 * body of a 200 reply, where a [SerializationException] becomes [unreadableReply]. Anything else [parse] throws passes
 * through untouched. The image providers read their replies here; the Gemini text callers judge the same two failures
 * in readGeminiReply.
 */
internal fun <T> parseReply(provider: String, reply: HttpReply, parse: (replyBody: String) -> T): T {
    if (reply.status != 200) throw statusFailure(provider, reply)
    // A SerializationException is also an IllegalArgumentException, so the try wraps only the one call it explains.
    return try {
        parse(reply.body)
    } catch (e: SerializationException) {
        throw unreadableReply(provider, e)
    }
}

/**
 * The failure of a [reply] whose status is not 200: [failureMessage] as its message, the status line as the summary a
 * person may be told, and the service's own error message as the reason (none when there was no reply).
 */
internal fun statusFailure(provider: String, reply: HttpReply): ImageGenerationException =
    providerError(failureMessage(provider, reply), reply.statusLine(provider), if (reply.noReply) null else errorMessageIn(reply.body))

/** The failure of a 200 reply whose body is not the JSON this code reads. */
internal fun unreadableReply(provider: String, e: SerializationException): ImageGenerationException =
    providerError(
        "$provider sent a reply that could not be read: ${e.message}",
        "$provider sent a reply that could not be read"
    )

/** "<provider> did not reply" for status 0, else "<provider> returned HTTP <status>". */
private fun HttpReply.statusLine(provider: String) = if (noReply) "$provider did not reply" else "$provider returned HTTP $status"

/**
 * Describes a failed [reply] from [provider]: what went wrong, then the service's own reason. The reason is the
 * error message in the body when there is one, otherwise the start of the body, flattened onto one line so the
 * console and the report stay readable.
 */
internal fun failureMessage(provider: String, reply: HttpReply): String {
    val problem = reply.statusLine(provider)
    val detail = errorMessageIn(reply.body) ?: reply.body.onOneLine().take(MAX_QUOTED_CHARACTERS)
    return if (detail.isBlank()) problem else "$problem: $detail"
}

/**
 * Finds the text at error.message in an error [body], or null when the body has no such text. Both providers send
 * {"error": {"message": ...}}, but Google's live service wraps that object in a one-element array, so an array is
 * unwrapped to its first element. Every step is a safe cast, so a body of any other JSON shape gives null instead
 * of an exception, and a message that is not a string is ignored.
 */
internal fun errorMessageIn(body: String): String? {
    val root = try {
        Json.parseToJsonElement(body)
    } catch (_: SerializationException) {
        return null
    }
    val errorReply = if (root is JsonArray) root.firstOrNull() else root
    val error = (errorReply as? JsonObject)?.get("error") as? JsonObject
    return error?.get("message").stringOrNull()
}

/**
 * The text of this element when it is a JSON string; null for anything else (a number, a boolean, null, a list, an
 * object) and for no element.
 */
internal fun JsonElement?.stringOrNull(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
