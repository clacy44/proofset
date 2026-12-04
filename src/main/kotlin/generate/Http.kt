package io.github.clacy44.creative.generate

import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration as JavaDuration
import java.util.Base64
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.future.await
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** The most characters of a provider's raw reply that an error message or a report line will quote. */
internal const val MAX_QUOTED_CHARACTERS = 300

/** How long the first retry waits; the second waits twice as long. */
internal val DEFAULT_RETRY_WAIT = 2.seconds

/** Reads provider replies, ignoring the many fields this code does not use. */
internal val replyJson = Json { ignoreUnknownKeys = true }

private const val MAX_ATTEMPTS = 3
private const val CONNECT_TIMEOUT_SECONDS = 20L
private const val REQUEST_TIMEOUT_SECONDS = 180L

private val client = HttpClient.newBuilder().connectTimeout(JavaDuration.ofSeconds(CONNECT_TIMEOUT_SECONDS)).build()

/** The status and body of one reply. Status 0 means the request got no reply at all, with the reason in [body]. */
data class HttpReply(val status: Int, val body: String)

/** Sends one JSON POST without blocking a thread. The request timeout is long because image generation is slow. */
suspend fun postJson(url: String, headers: Map<String, String>, body: String): HttpReply {
    val request = HttpRequest.newBuilder(URI.create(url))
        .timeout(JavaDuration.ofSeconds(REQUEST_TIMEOUT_SECONDS))
        .header("Content-Type", "application/json")
        .apply { headers.forEach { (name, value) -> header(name, value) } }
        .POST(HttpRequest.BodyPublishers.ofString(body))
        .build()
    return try {
        val response = client.sendAsync(request, HttpResponse.BodyHandlers.ofString()).await()
        HttpReply(response.statusCode(), response.body())
    } catch (e: IOException) {
        // A refused connection can arrive as a ConnectException with no message.
        HttpReply(0, e.message ?: e.javaClass.simpleName)
    }
}

/**
 * Calls [send] up to three times, retrying only when there was no reply, a 429 or a server error. It waits [wait]
 * before the second attempt and twice that before the third, and returns the first reply that is not retryable.
 */
suspend fun sendWithRetries(wait: Duration, send: suspend () -> HttpReply): HttpReply {
    var reply = send()
    for (attempt in 1 until MAX_ATTEMPTS) {
        if (!reply.isRetryable()) break
        delay(wait * attempt)
        reply = send()
    }
    return reply
}

private fun HttpReply.isRetryable() = status == 0 || status == 429 || status >= 500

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
    send: suspend () -> HttpReply,
): ByteArray {
    val reply = sendWithRetries(retryWait, send)
    if (reply.status != 200) throw ImageGenerationException(failureMessage(provider, reply))
    // A SerializationException is also an IllegalArgumentException, so each try wraps only the one call it explains.
    val data = try {
        imageData(reply.body)
    } catch (e: SerializationException) {
        throw ImageGenerationException("$provider sent a reply that could not be read: ${e.message}")
    }
    return try {
        Base64.getDecoder().decode(data)
    } catch (e: IllegalArgumentException) {
        throw ImageGenerationException("$provider sent image data that is not valid Base64")
    }
}

/**
 * Describes a failed [reply] from [provider]: what went wrong, then the service's own reason. The reason is the
 * error message in the body when there is one, otherwise the start of the body, flattened onto one line so the
 * console and the report stay readable.
 */
internal fun failureMessage(provider: String, reply: HttpReply): String {
    val problem = if (reply.status == 0) "$provider did not reply" else "$provider returned HTTP ${reply.status}"
    val detail = errorMessageIn(reply.body) ?: reply.body.replace(Regex("\\s+"), " ").trim().take(MAX_QUOTED_CHARACTERS)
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
    } catch (e: SerializationException) {
        return null
    }
    val errorReply = if (root is JsonArray) root.firstOrNull() else root
    val error = (errorReply as? JsonObject)?.get("error") as? JsonObject
    val message = error?.get("message") as? JsonPrimitive
    return message?.takeIf { it.isString }?.contentOrNull
}
