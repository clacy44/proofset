package io.github.clacy44.creative.pipeline.generate.gemini

import com.google.genai.errors.ApiException
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.KEY_CHECK_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.KeyReply
import io.github.clacy44.creative.pipeline.generate.MAX_KEY_CHECK_REPLY_BYTES
import io.github.clacy44.creative.pipeline.generate.causes
import io.github.clacy44.creative.pipeline.generate.codeWordOf
import io.github.clacy44.creative.pipeline.generate.replyTooLarge
import io.github.clacy44.creative.pipeline.generate.tooLarge
import io.github.clacy44.creative.pipeline.generate.unreadableReply
import java.net.SocketTimeoutException
import kotlin.time.Duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Asks Gemini for one model with [apiKey]; the reply says whether the key is accepted. One try, within
 * [KEY_CHECK_TIMEOUT]. A time-out is thrown as the [SocketTimeoutException] it is, and a reply of more than
 * [MAX_KEY_CHECK_REPLY_BYTES] or one that is not the listing as an
 * [ImageGenerationException]; a missing reply is status 0.
 */
suspend fun probeGeminiKey(apiKey: String, baseUrl: String = GEMINI_BASE): KeyReply {
    val once = retryOptions(1, Duration.ZERO, rateLimited = false)
    val client = geminiClient(apiKey, baseUrl, once, MAX_KEY_CHECK_REPLY_BYTES, KEY_CHECK_TIMEOUT)

    try {
        // A valid key lists at least one model; an empty page is a reply that is not the listing.
        return KeyReply(200, listed = client.listsAModel())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()

        if (e.tooLarge != null)
            throw replyTooLarge(GEMINI, MAX_KEY_CHECK_REPLY_BYTES)

        if (e.causes.any { it is SocketTimeoutException })
            throw SocketTimeoutException()

        val refusal = e.causes.filterIsInstance<ApiException>().firstOrNull()

        if (refusal != null)
            return KeyReply(refusal.code(), codeWordOf(refusal.status().takeIf(::isStatusWord)))

        if (e.noReply)
            return KeyReply(0)

        throw unreadableReply(GEMINI)
    }
}

/**
 * True for the status the service puts in an error body (INVALID_ARGUMENT): the SDK falls back to the HTTP reason
 * phrase ("Unauthorized") when the body has none, and that is not the service's own word.
 */
private fun isStatusWord(word: String) = word.all { it.isUpperCase() || it == '_' }
