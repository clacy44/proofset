package io.github.clacy44.creative.pipeline.generate.gemini

import com.google.genai.Client
import com.google.genai.gaos.models.interactions.CreateModelInteraction
import com.google.genai.gaos.models.interactions.Interaction
import com.google.genai.gaos.models.operations.CreateInteractionRequest
import com.google.genai.gaos.models.operations.CreateInteractionRequestBody
import com.google.genai.types.ClientOptions
import com.google.genai.types.HttpOptions
import com.google.genai.types.HttpRetryOptions
import com.google.genai.types.ListModelsConfig
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.ListedModel
import io.github.clacy44.creative.pipeline.generate.MAX_LISTED_MODELS
import io.github.clacy44.creative.pipeline.generate.ProviderFailure
import io.github.clacy44.creative.pipeline.generate.REQUEST_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.ReplyCap
import io.github.clacy44.creative.pipeline.generate.cancellableCall
import io.github.clacy44.creative.pipeline.generate.causes
import io.github.clacy44.creative.pipeline.generate.providerHttp
import io.github.clacy44.creative.pipeline.generate.replyTooLarge
import io.github.clacy44.creative.pipeline.generate.requireHeaderSafe
import io.github.clacy44.creative.pipeline.generate.tooLarge
import io.github.clacy44.creative.pipeline.generate.unreadableReply
import java.net.SocketTimeoutException
import kotlin.jvm.optionals.getOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

// The official Java SDK (com.google.genai:google-genai) makes every call; the pages of the API it speaks are the
// authority, as read on 2026-12-05 and 2026-12-06: the Interactions API (create-interaction.md, structured-output,
// thinking, models) and the model listing that proves a key is accepted without making anything. The key travels in
// the SDK's own x-goog-api-key header, which is the one place this code ever puts it.

/** The service's address; the SDK adds the API version and the path of the call. Another only in a test. */
const val GEMINI_BASE = "https://generativelanguage.googleapis.com"

private const val GEMINI_API_VERSION = "v1beta"

/** The provider as every sentence of a Gemini call names it. */
internal const val GEMINI = "Gemini"

/** The largest reply of a text call (layout, locate, look) that is read, in bytes. */
const val MAX_LAYOUT_REPLY_BYTES = 512 * 1024

/** How long the first retry waits; the second waits twice as long. */
internal val DEFAULT_RETRY_WAIT = 2.seconds

private const val SEND_TRIES = 3

/** How many models the service is asked for in one page of its listing. */
private const val MODEL_PAGE_SIZE = 100

private val SERVER_ERRORS = (500..599).toList()

/**
 * How the SDK sends a request again, up to [tries] requests in all: after no reply (a time-out excepted) and after a
 * server error, the second request after [wait] and the third after twice that, with no jitter; and after a 429 only
 * when [rateLimited].
 */
internal fun retryOptions(tries: Int, wait: Duration, rateLimited: Boolean): HttpRetryOptions =
    HttpRetryOptions.builder()
        .attempts(tries)
        .initialDelay(wait.toDouble(DurationUnit.SECONDS))
        .expBase(2.0)
        .jitter(0.0)
        .httpStatusCodes(if (rateLimited) listOf(429) + SERVER_ERRORS else SERVER_ERRORS)
        .build()

/** The retry of the text callers: a 429 ends the call, because each more request would be one more after it. */
internal fun textRetry(wait: Duration = DEFAULT_RETRY_WAIT) = retryOptions(SEND_TRIES, wait, rateLimited = false)

/** The retry of the image generator: a 429 is sent again. */
internal fun imageRetry(wait: Duration = DEFAULT_RETRY_WAIT) = retryOptions(SEND_TRIES, wait, rateLimited = true)

/**
 * The SDK client for one caller. The [apiKey] only ever travels in a request header, and is refused before the client
 * is built when a header cannot carry it. Nothing is read from the environment: the base URL, the API version and the
 * Gemini API (not Vertex) are set here. The SDK applies [timeout] to each connect, read and write of a request, not to
 * the request as a whole, with [retry] on top; [GeminiClient.interaction] ends a whole call at [timeout] itself, and
 * [GeminiClient.askText] at the limit its caller gives. A reply of more than [maxReplyBytes] bytes (any size when null)
 * is refused. The client is never closed: that would shut the connections every client shares.
 */
internal fun geminiClient(
    apiKey: String,
    baseUrl: String = GEMINI_BASE,
    retry: HttpRetryOptions,
    maxReplyBytes: Long? = null,
    timeout: Duration = REQUEST_TIMEOUT
): GeminiClient {
    requireHeaderSafe(GEMINI, apiKey)
    val http = HttpOptions.builder()
        .baseUrl(baseUrl)
        .apiVersion(GEMINI_API_VERSION)
        .timeout(timeout.inWholeMilliseconds.toInt())
        .retryOptions(retry)
        .build()
    val okHttp = providerHttp.newBuilder().apply { maxReplyBytes?.let { addInterceptor(ReplyCap(it, GEMINI)) } }.build()

    return GeminiClient(
        Client.builder()
            .apiKey(apiKey)
            .vertexAI(false)
            .httpOptions(http)
            .clientOptions(ClientOptions.builder().customHttpClient(okHttp).build())
            .build(),
        timeout
    )
}

/** The client of the three text callers and the translator: a reply is refused past [MAX_LAYOUT_REPLY_BYTES]. */
internal fun geminiTextClient(apiKey: String, baseUrl: String = GEMINI_BASE): GeminiClient =
    geminiClient(apiKey, baseUrl, textRetry(), MAX_LAYOUT_REPLY_BYTES.toLong())

/** An SDK client and the calls made through it. Every blocking call of the SDK runs in [cancellableCall]. */
internal class GeminiClient(
    private val sdk: Client,
    private val interactionLimit: Duration
) {

    /**
     * Sends [request] as every text caller does, within [timeout], and reads the reply. A failed call is an outcome,
     * not an exception ([GeminiOutcome.failure]); only a failure that is not the provider's reply is thrown (a
     * cancellation passes through).
     */
    suspend fun askText(request: CreateModelInteraction, timeout: Duration): GeminiOutcome =
        withTimeoutOrNull(timeout) {
            try {
                GeminiOutcome.of(create(request))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A call stopped by its job fails as an I/O error of its own; the time-out of the call is thrown then.
                currentCoroutineContext().ensureActive()
                GeminiOutcome.failure(e) ?: GeminiOutcome.NotAsked(e)
            }
        } ?: GeminiOutcome.TimedOut(timeout)

    /**
     * Sends [request] for a caller that wants the reply or a failure: an [ImageGenerationException] told as the image
     * providers tell it, whose cause is the [ProviderFailure]. A call that takes more than the client's limit in all
     * (retries included), or whose request is not answered in time, is a [SocketTimeoutException], which the studio
     * tells apart.
     */
    suspend fun interaction(request: CreateModelInteraction): Interaction =
        withTimeoutOrNull(interactionLimit) {
            try {
                create(request)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ImageGenerationException) {
                throw e
            } catch (e: Exception) {
                // A call stopped by its job fails as an I/O error of its own; the time-out of the call is thrown then.
                currentCoroutineContext().ensureActive()

                if (e.causes.any { it is SocketTimeoutException })
                    throw SocketTimeoutException()

                e.tooLarge?.let { throw replyTooLarge(GEMINI, it.maxBytes) }

                when (val failed = GeminiOutcome.failure(e)) {
                    is GeminiOutcome.Failed -> throw failed.error
                    is GeminiOutcome.RateLimited -> throw failed.error
                    else -> throw e
                }
            }
        } ?: throw SocketTimeoutException()

    /** True when the first page of the model listing has a model; a failure is thrown as the SDK throws it. */
    suspend fun listsAModel(): Boolean =
        cancellableCall { sdk.models.list(ListModelsConfig.builder().pageSize(1).build()) }.page().isNotEmpty()

    /**
     * The models the service lists, at most [MAX_LISTED_MODELS], read a page of 100 at a time (the SDK asks for the next
     * page as the list is read), all within the client's time limit; a failure is thrown as the SDK throws it. A model
     * with no name is left out. A first page with no model in it is not a listing ([listsAModel] reads it so too: the SDK
     * does not tell a missing list from an empty one) and is thrown as an [ImageGenerationException].
     */
    suspend fun listedModels(): List<ListedModel> =
        withinLimit {
            val models = sdk.models.list(ListModelsConfig.builder().pageSize(MODEL_PAGE_SIZE).build())

            if (models.page().isEmpty())
                throw unreadableReply(GEMINI)

            models.take(MAX_LISTED_MODELS).mapNotNull { model ->
                model.name().getOrNull()?.let {
                    ListedModel(it.removePrefix("models/"), model.supportedActions().getOrNull(), model.thinking().getOrNull())
                }
            }
        }

    /**
     * Runs [call] within the client's time limit in all; a call that takes longer is a [SocketTimeoutException], though the
     * call it stops fails as an I/O error of its own first.
     */
    private suspend fun <T> withinLimit(call: () -> T): T = withTimeoutOrNull(interactionLimit) {
        try {
            cancellableCall(call)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A call stopped by the limit fails as an I/O error of its own; the time-out of the call is thrown then.
            currentCoroutineContext().ensureActive()

            throw e
        }
    } ?: throw SocketTimeoutException()

    /**
     * Sends [request] once as a call of the SDK, which tries again on its own as [geminiClient] says. It is told not to
     * continue a cut-off reply by itself, so that a cut-off answer is one request and one outcome.
     */
    private suspend fun create(request: CreateModelInteraction): Interaction =
        cancellableCall {
            sdk.interactions.create(
                CreateInteractionRequest.builder()
                    .body(CreateInteractionRequestBody.of(request))
                    .automaticContinuation(false)
                    .build()
            ).interaction().getOrNull()
        } ?: throw unreadableReply(GEMINI)
}
