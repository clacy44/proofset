package io.github.clacy44.creative.pipeline.generate.openai

import com.openai.errors.OpenAIInvalidDataException
import com.openai.errors.OpenAIIoException
import com.openai.errors.OpenAIServiceException
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.KEY_CHECK_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.KeyReply
import io.github.clacy44.creative.pipeline.generate.MAX_KEY_CHECK_REPLY_BYTES
import io.github.clacy44.creative.pipeline.generate.MAX_LISTED_MODELS
import io.github.clacy44.creative.pipeline.generate.ModelListing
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
    val client = checkClient(apiKey, baseUrl)

    try {
        return KeyReply(200, listed = client.listsModels())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        return replyOfFailure(e)
    }
}

/**
 * Asks OpenAI for its models with [apiKey], at most [MAX_LISTED_MODELS]. It is the call of [probeOpenAiKey] with the
 * same client: one try, within [KEY_CHECK_TIMEOUT] in all, a reply of more than [MAX_KEY_CHECK_REPLY_BYTES] refused. A
 * refusal is a listing with its status and no models, and a missing reply is status 0; a time-out and a reply that
 * cannot be read are thrown as [probeOpenAiKey] throws them.
 */
suspend fun listOpenAiModels(apiKey: String, baseUrl: String = OPENAI_BASE): ModelListing {
    val client = checkClient(apiKey, baseUrl)

    try {
        return ModelListing(KeyReply(200, listed = true), client.listedModels())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        return ModelListing(replyOfFailure(e))
    }
}

/** The client of a check: it tries once, and a reply of more than [MAX_KEY_CHECK_REPLY_BYTES] is refused. */
private fun checkClient(apiKey: String, baseUrl: String): OpenAiClient =
    openAiClient(apiKey, baseUrl, 0, KEY_CHECK_TIMEOUT, MAX_KEY_CHECK_REPLY_BYTES)

/**
 * What a failed request of a check came to: the reply of a refusal, or status 0 when there was none. A time-out and a
 * reply that is too large or cannot be read are thrown.
 */
private suspend fun replyOfFailure(e: Exception): KeyReply {
    if (e is SocketTimeoutException)
        throw e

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
