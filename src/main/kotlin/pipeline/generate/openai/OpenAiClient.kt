package io.github.clacy44.creative.pipeline.generate.openai

import com.openai.client.OpenAIClient
import com.openai.client.okhttp.OpenAIOkHttpClient
import com.openai.core.JsonValue
import com.openai.core.LogLevel
import com.openai.core.Timeout
import com.openai.errors.OpenAIInvalidDataException
import com.openai.errors.OpenAIIoException
import com.openai.errors.OpenAIServiceException
import com.openai.models.images.ImageGenerateParams
import io.github.clacy44.creative.pipeline.generate.CONNECT_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.REQUEST_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.ReplyCap
import io.github.clacy44.creative.pipeline.generate.cancellableCall
import io.github.clacy44.creative.pipeline.generate.causes
import io.github.clacy44.creative.pipeline.generate.providerHttp
import io.github.clacy44.creative.pipeline.generate.replyTooLarge
import io.github.clacy44.creative.pipeline.generate.requireHeaderSafe
import io.github.clacy44.creative.pipeline.generate.statusFailure
import io.github.clacy44.creative.pipeline.generate.tooLarge
import io.github.clacy44.creative.pipeline.generate.unreadableReply
import java.net.SocketTimeoutException
import kotlin.jvm.optionals.getOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The official Java SDK (com.openai:openai-java) makes every call: the image generation (POST /v1/images/generations)
// and the model listing that proves a key is accepted without making anything (GET /v1/models, as read on 2026-12-07):
//   https://developers.openai.com/api/reference/resources/models/methods/list
// The key goes in the Authorization header as a bearer token, which is the one place this code ever puts it.

/** The service's address, with the API version in it; another only in a test. */
const val OPENAI_BASE = "https://api.openai.com/v1"

internal const val OPENAI = "OpenAI"

/** The most requests the SDK sends again after one that got no reply or a retryable status: two, so three in all. */
private const val IMAGE_RETRIES = 2

/** How much longer the SDK waits on a request than a call may take, so that our limit always ends a call first. */
private val SDK_MARGIN = 10.seconds

/**
 * The SDK client for one caller. The [apiKey] only ever travels in the Authorization header, and is refused before the
 * client is built when a header cannot carry it. Nothing is read from the environment: the base URL is set here, the
 * SDK's logging (which the OPENAI_LOG variable would turn on) is off, and it sends no information about this machine.
 * A call may take [timeout] in all, with [retries] more tries on the SDK's own schedule (it waits longer after each
 * one and honors the provider's Retry-After), and a reply of more than [maxReplyBytes] bytes (any size when null) is
 * refused.
 */
internal fun openAiClient(
    apiKey: String,
    baseUrl: String = OPENAI_BASE,
    retries: Int = IMAGE_RETRIES,
    timeout: Duration = REQUEST_TIMEOUT,
    maxReplyBytes: Long? = null
): OpenAiClient {
    requireHeaderSafe(OPENAI, apiKey)
    val http = providerHttp.newBuilder().apply { maxReplyBytes?.let { addInterceptor(ReplyCap(it, OPENAI)) } }.build()
    val sdk = OpenAIOkHttpClient.builder()
        .okHttpClient(http)
        .apiKey(apiKey)
        .baseUrl(baseUrl)
        .logLevel(LogLevel.OFF)
        .disableTelemetry(true)
        .maxRetries(retries)
        .timeout(
            Timeout.builder()
                .connect(CONNECT_TIMEOUT.toJavaDuration())
                .request((timeout + SDK_MARGIN).toJavaDuration())
                .build()
        )
        .build()
    return OpenAiClient(sdk, timeout)
}

/**
 * An SDK client and the calls made through it. Every blocking call of the SDK runs in [cancellableCall], and a call
 * that takes more than [timeout] in all is ended and thrown as a [SocketTimeoutException], which the SDK does not send
 * again (its own limit on a request is longer).
 */
internal class OpenAiClient(
    private val sdk: OpenAIClient,
    private val timeout: Duration
) {

    /** The first image of the reply to [request] as Base64 text, or null when the reply holds none. */
    suspend fun imageData(request: ImageGenerateParams): String? =
        within { sdk.images().generate(request) }.data().getOrNull()?.firstOrNull()?.b64Json()?.getOrNull()

    /** True when the reply to the model listing has its list of models; a failure is thrown as the SDK throws it. */
    suspend fun listsModels(): Boolean = withTimeoutOrNull(timeout) { cancellableCall { sdk.models().list() } }
        ?.data()?.isPresent ?: throw SocketTimeoutException()

    /** Runs [call] within [timeout]; a failure is told as [failureOf] says, or thrown as it is when it is no reply. */
    private suspend fun <T> within(call: () -> T): T = withTimeoutOrNull(timeout) {
        try {
            cancellableCall(call)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A call stopped by its job fails as an I/O error of its own; the time-out of the call is thrown then.
            currentCoroutineContext().ensureActive()

            if (e.causes.any { it is SocketTimeoutException })
                throw SocketTimeoutException()

            e.tooLarge?.let { throw replyTooLarge(OPENAI, it.maxBytes) }
            throw failureOf(e) ?: e
        }
    } ?: throw SocketTimeoutException()

    /**
     * The failure a call that threw [e] comes to, told from the status and the service's error body and never from the
     * SDK's own message, which may quote the reply; null for a failure that is not the provider's reply (a mistake in
     * this code).
     */
    private fun failureOf(e: Exception): ImageGenerationException? = when (e) {
        is OpenAIServiceException -> statusFailure(OPENAI, e.statusCode(), e.errorBody())
        is OpenAIInvalidDataException -> unreadableReply(OPENAI)
        is OpenAIIoException -> statusFailure(OPENAI, 0)
        else -> null
    }

    /** The service's reply to a failed request as the JSON of its error object, wrapped as the service wraps it. */
    private fun OpenAIServiceException.errorBody(): String {
        val error = body().accept(JsonValueReader)
        return if (error == JsonNull) "" else JsonObject(mapOf("error" to error)).toString()
    }

    private object JsonValueReader : JsonValue.Visitor<JsonElement> {
        override fun visitNull(): JsonElement = JsonNull

        override fun visitMissing(): JsonElement = JsonNull

        override fun visitBoolean(value: Boolean): JsonElement = JsonPrimitive(value)

        override fun visitNumber(value: Number): JsonElement = JsonPrimitive(value)

        override fun visitString(value: String): JsonElement = JsonPrimitive(value)

        override fun visitArray(values: List<JsonValue>): JsonElement = JsonArray(values.map { it.accept(this) })

        override fun visitObject(values: Map<String, JsonValue>): JsonElement = JsonObject(values.mapValues { it.value.accept(this) })
    }
}
