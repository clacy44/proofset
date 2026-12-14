package io.github.clacy44.creative.pipeline.generate.openai

import com.openai.client.OpenAIClient
import com.openai.client.okhttp.OpenAIOkHttpClient
import com.openai.core.LogLevel
import com.openai.core.Timeout
import com.openai.models.images.ImageGenerateParams
import com.openai.models.responses.ResponseCreateParams
import io.github.clacy44.creative.pipeline.generate.CONNECT_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.ListedModel
import io.github.clacy44.creative.pipeline.generate.MAX_LISTED_MODELS
import io.github.clacy44.creative.pipeline.generate.REQUEST_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.ReplyCap
import io.github.clacy44.creative.pipeline.generate.cancellableCall
import io.github.clacy44.creative.pipeline.generate.causes
import io.github.clacy44.creative.pipeline.generate.gemini.LAYOUT_CALL_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.gemini.MAX_LAYOUT_REPLY_BYTES
import io.github.clacy44.creative.pipeline.generate.providerHttp
import io.github.clacy44.creative.pipeline.generate.replyTooLarge
import io.github.clacy44.creative.pipeline.generate.requireHeaderSafe
import io.github.clacy44.creative.pipeline.generate.tooLarge
import io.github.clacy44.creative.pipeline.generate.unreadableReply
import java.net.SocketTimeoutException
import kotlin.jvm.optionals.getOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

// The official Java SDK (com.openai:openai-java) makes every call: the image generation (POST /v1/images/generations)
// and the model listing that proves a key is accepted without making anything (GET /v1/models, as read on 2026-12-07):
//   https://developers.openai.com/api/reference/resources/models/methods/list
// The key goes in the Authorization header as a bearer token, which is the one place this code ever puts it.

/** The service's address, with the API version in it; another only in a test. */
const val OPENAI_BASE = "https://api.openai.com/v1"

internal const val OPENAI = "OpenAI"

/** The most requests the SDK sends again after one that got no reply or a retryable status: two, so three in all. */
private const val IMAGE_RETRIES = 2

/** The most requests a text call sends again after no reply or a server error: two, so three in all. */
private const val TEXT_RESENDS = 2

/** How long the first resend of a text call waits; the second waits twice as long. */
internal val TEXT_RETRY_WAIT = 2.seconds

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
    maxReplyBytes: Long? = null,
    retryWait: Duration = TEXT_RETRY_WAIT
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
    return OpenAiClient(sdk, timeout, retryWait)
}

/**
 * The client of the layout writer and the design looker: the SDK sends no request again (a 429 must end the call, and
 * [OpenAiClient.askText] sends again after no reply or a server error as the Gemini callers do), and a reply is refused
 * past [MAX_LAYOUT_REPLY_BYTES].
 */
internal fun openAiTextClient(
    apiKey: String,
    baseUrl: String = OPENAI_BASE,
    retryWait: Duration = TEXT_RETRY_WAIT
): OpenAiClient = openAiClient(apiKey, baseUrl, 0, LAYOUT_CALL_TIMEOUT, MAX_LAYOUT_REPLY_BYTES.toLong(), retryWait)

/**
 * An SDK client and the calls made through it. Every blocking call of the SDK runs in [cancellableCall], and a call
 * that takes more than [timeout] in all is ended and thrown as a [SocketTimeoutException], which the SDK does not send
 * again (its own limit on a request is longer).
 */
internal class OpenAiClient(
    private val sdk: OpenAIClient,
    private val timeout: Duration,
    private val retryWait: Duration = TEXT_RETRY_WAIT
) {

    /** The first image of the reply to [request] as Base64 text, or null when the reply holds none. */
    suspend fun imageData(request: ImageGenerateParams): String? =
        within { sdk.images().generate(request) }.data().getOrNull()?.firstOrNull()?.b64Json()?.getOrNull()

    /** True when the reply to the model listing has its list of models; a failure is thrown as the SDK throws it. */
    suspend fun listsModels(): Boolean = withTimeoutOrNull(timeout) { cancellableCall { sdk.models().list() } }
        ?.data()?.isPresent ?: throw SocketTimeoutException()

    /**
     * The models the service lists, at most [MAX_LISTED_MODELS], all within the client's time limit; a failure is thrown
     * as the SDK throws it. The reply names each model's id and nothing of what it can do, so no model has actions or
     * thinking. A reply with no list in it is not a listing ([listsModels] reads it so too) and is thrown as an
     * [ImageGenerationException]; a list that is there and empty is an empty list.
     */
    suspend fun listedModels(): List<ListedModel> =
        withTimeoutOrNull(timeout) {
            cancellableCall {
                val page = sdk.models().list()

                if (!page.data().isPresent)
                    throw unreadableReply(OPENAI)

                page.autoPager().take(MAX_LISTED_MODELS).mapNotNull { it.id().getOrNull()?.let { name -> ListedModel(name) } }
            }
        } ?: throw SocketTimeoutException()

    /**
     * Sends [request] as every text caller does, within [timeout], and reads the reply. A failed call is an outcome, not
     * an exception ([openAiFailureOutcomeOf]); only a failure that is not the provider's reply is thrown (a
     * cancellation passes through). A call that got no reply, or a server error, is sent again up to [TEXT_RESENDS]
     * times, after [retryWait] and then twice that, with the time of the call running on; a 429 is never sent again.
     */
    suspend fun askText(request: ResponseCreateParams, timeout: Duration): OpenAiOutcome =
        withTimeoutOrNull(timeout) {
            var outcome = askOnce(request)
            var resends = 0

            while (resends < TEXT_RESENDS && outcome.canBeSentAgain) {
                delay(retryWait * (1 shl resends))
                resends++
                outcome = askOnce(request)
            }

            outcome
        } ?: OpenAiOutcome.TimedOut(timeout)

    private suspend fun askOnce(request: ResponseCreateParams): OpenAiOutcome =
        try {
            openAiOutcomeOf(cancellableCall { sdk.responses().create(request) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A call stopped by its job fails as an I/O error of its own; the time-out of the call is thrown then.
            currentCoroutineContext().ensureActive()
            openAiFailureOutcomeOf(e) ?: OpenAiOutcome.NotAsked(e)
        }

    /** Runs [call] within [timeout]; a failure is told as [openAiFailureOf] says, or thrown as it is when it is no reply. */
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
            throw openAiFailureOf(e) ?: e
        }
    } ?: throw SocketTimeoutException()
}

/** True for an outcome that is worth sending again: no reply at all, or a server error. */
private val OpenAiOutcome.canBeSentAgain: Boolean
    get() = this is OpenAiOutcome.Failed && (status == 0 || status in SERVER_ERRORS)

private val SERVER_ERRORS = 500..599
