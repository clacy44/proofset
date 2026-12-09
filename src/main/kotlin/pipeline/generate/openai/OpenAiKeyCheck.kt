package io.github.clacy44.creative.pipeline.generate.openai

import com.openai.errors.OpenAIInvalidDataException
import com.openai.errors.OpenAIIoException
import com.openai.errors.OpenAIServiceException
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
import kotlin.jvm.optionals.getOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Asks OpenAI for its models with [apiKey]; the reply says whether the key is accepted. One try, within
 * [KEY_CHECK_TIMEOUT]. A time-out is thrown as the [SocketTimeoutException] it is, and a reply of more than
 * [MAX_KEY_CHECK_REPLY_BYTES] or one that is not the listing as an [ImageGenerationException]; a missing reply is
 * status 0.
 */
suspend fun probeOpenAiKey(apiKey: String, baseUrl: String = OPENAI_BASE): KeyReply {
    val client = openAiClient(apiKey, baseUrl, 0, KEY_CHECK_TIMEOUT, MAX_KEY_CHECK_REPLY_BYTES)

    try {
        return KeyReply(200, listed = client.listsModels())
    } catch (e: CancellationException) {
        throw e
    } catch (e: SocketTimeoutException) {
        throw e
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()

        if (e.tooLarge != null)
            throw replyTooLarge(OPENAI, MAX_KEY_CHECK_REPLY_BYTES)

        if (e.causes.any { it is SocketTimeoutException })
            throw SocketTimeoutException()

        return when (e) {
            is OpenAIServiceException -> KeyReply(e.statusCode(), codeWordOf(e.codeOrNull(), e.typeOrNull()))
            is OpenAIIoException -> KeyReply(0)
            is OpenAIInvalidDataException -> throw unreadableReply(OPENAI)
            else -> throw e
        }
    }
}

/** The code of the error the service sent; null when it sent none, or one that is not text. */
private fun OpenAIServiceException.codeOrNull(): String? = try {
    code().getOrNull()
} catch (_: OpenAIInvalidDataException) {
    null
}

/** The type of the error the service sent; null when it sent none. */
private fun OpenAIServiceException.typeOrNull(): String? = try {
    type().getOrNull()
} catch (_: OpenAIInvalidDataException) {
    null
}
