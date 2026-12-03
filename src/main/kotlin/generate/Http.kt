package io.github.clacy44.creative.generate

import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration as JavaDuration
import kotlin.time.Duration
import kotlinx.coroutines.delay
import kotlinx.coroutines.future.await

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
