package io.github.clacy44.creative.pipeline.generate.impl

import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.LayoutCutOff
import io.github.clacy44.creative.pipeline.generate.LayoutNone
import io.github.clacy44.creative.pipeline.generate.LayoutReply
import io.github.clacy44.creative.pipeline.generate.LayoutText
import io.github.clacy44.creative.pipeline.generate.LayoutWriter
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import io.github.clacy44.creative.pipeline.generate.SchemaDroppedFailure
import io.github.clacy44.creative.pipeline.generate.asQuotedLine
import io.github.clacy44.creative.pipeline.generate.providerError
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject

/**
 * The Gemini text model that writes layout plans unless the setting GEMINI_LAYOUT_MODEL names another. Measured on
 * 2026-12-06: all 3 of its plans passed the rules and the render proof first time and none of the 8 plans of
 * gemini-3.8-flash passed the rules. At thinking level "low" it took 16 to 21 seconds a call and used about 2,300 to
 * 2,900 thinking tokens and 1,600 to 2,300 output tokens, where gemini-3.8-flash took 12 to 13 seconds and used no
 * thinking tokens.
 */
const val DEFAULT_GEMINI_LAYOUT_MODEL = "gemini-4-hydrogen"

/** The longest one call may take, retries included; each request is also bounded by the transport (Http.kt). */
val LAYOUT_CALL_TIMEOUT: Duration = 240.seconds

/**
 * The answer's token budget, the model's thinking counted: its documented maximum output (https://aistudio.google.com/docs/thinking.md). A plan is
 * about 2,000 tokens; a call that thinks up to the cap ends with the status "incomplete", and the designer then asks
 * again one level lower ([lowerLayoutThinking]).
 */
private const val MAX_OUTPUT_TOKENS = 65_536

/** The values of generation_config.thinking_level that this model takes, lowest first ("minimal" is not supported). */
val LAYOUT_THINKING_LEVELS: List<String> = listOf("low", "medium", "high", "xhigh")

/**
 * How much the model thinks before it answers, unless the setting GEMINI_LAYOUT_THINKING names another level. Measured
 * on the first live batch of
 * layouts with pictures (2026-12-06): at "high" a request took 86 to 149 s and used 18,000 to 32,768 thinking tokens, and two answers were cut off;
 * at "medium" one request took 40 s, used 7,545 thinking tokens and came back complete.
 */
const val DEFAULT_LAYOUT_THINKING = "medium"

/**
 * The level below [level] in [LAYOUT_THINKING_LEVELS] (xhigh, high, medium, low), or [level] itself when it is already
 * the lowest or is not a level.
 */
fun lowerLayoutThinking(level: String): String {
    val at = LAYOUT_THINKING_LEVELS.indexOf(level)
    return if (at > 0) LAYOUT_THINKING_LEVELS[at - 1] else level
}

private val modelIdPattern = Regex("[a-z0-9][a-z0-9.-]{0,63}")

/**
 * True for a model id that is safe to send: lower-case letters, digits, dots and hyphens, 64 at most, beginning with a
 * letter or digit.
 */
fun isModelId(text: String): Boolean = modelIdPattern.matches(text)

private fun requireThinkingLevel(level: String) =
    require(level in LAYOUT_THINKING_LEVELS) { "the thinking level must be one of ${LAYOUT_THINKING_LEVELS.joinToString(", ")}" }

/**
 * Writes layout plans with the Gemini Interactions API; [send] is the transport ([geminiLayoutWriter] wires the real
 * one, tests script it). A request is sent and timed out as the locator's and the looker's are ([sendTextRequest],
 * [timeout]). A 400 that names the schema is asked again once without it, and this writer never sends the schema again
 * (the studio makes one writer for a job, so a job's later calls are sent without it from the start); a call that fails
 * after that is a [SchemaDroppedFailure], so that the schema's fall-back is told even though no reply came. A 429 is a
 * [RateLimitedFailure]. A call may carry pictures: the input is then the text and one image block each. [thinking] is
 * one of [LAYOUT_THINKING_LEVELS].
 */
class GeminiLayoutWriter(
    override val model: String = DEFAULT_GEMINI_LAYOUT_MODEL,
    private val retryWait: Duration = DEFAULT_RETRY_WAIT,
    private val timeout: Duration = LAYOUT_CALL_TIMEOUT,
    private val schema: JsonObject = geminiPlanSchema(),
    private val thinking: String = DEFAULT_LAYOUT_THINKING,
    private val send: Send
) : LayoutWriter {
    override val id = "gemini"

    override val thinkingLevel: String get() = thinking

    /** Set once the provider has refused the schema: no later call of this writer sends it. */
    private val schemaRefused = AtomicBoolean(false)

    init {
        requireThinkingLevel(thinking)
    }

    override suspend fun write(
        system: String,
        prompt: String,
        pictures: List<PromptPicture>,
        thinking: String?
    ): LayoutReply {
        thinking?.let(::requireThinkingLevel)
        val call = Call(system, prompt, pictures, level = thinking ?: this.thinking)
        try {
            return withTimeoutOrNull(timeout) { call.ask() }
                ?: throw providerError(timedOutSentence(timeout), "$GEMINI did not answer in time")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw if (call.schemaDropped) SchemaDroppedFailure(e, call.schemaRefusal) else e
        }
    }

    /** One call of [write]: whether its schema was dropped, and the provider's words when this call had it refused. */
    private inner class Call(
        val system: String,
        val prompt: String,
        val pictures: List<PromptPicture>,
        val level: String
    ) {
        var schemaDropped = false
        var schemaRefusal: String? = null

        suspend fun ask(): LayoutReply {
            if (!schemaRefused.get()) {
                val outcome = askOnce(withSchema = true)
                val refused = outcome.schemaRefusalMessage ?: return layoutReply(outcome)
                schemaRefused.set(true)
                schemaRefusal = refused.asQuotedLine()
            }
            schemaDropped = true
            return layoutReply(askOnce(withSchema = false))
        }

        private suspend fun askOnce(withSchema: Boolean): GeminiOutcome =
            sendTextRequest(
                send,
                geminiLayoutRequestBody(model, system, prompt, schema.takeIf { withSchema }, pictures, level),
                retryWait
            )

        /**
         * A completed answer without text is [LayoutNone]; the reply has no field in which a model refuses, so this
         * writer never answers with a LayoutDeclined.
         */
        private fun layoutReply(outcome: GeminiOutcome): LayoutReply = when (outcome) {
            is GeminiOutcome.Answer -> {
                val told = outcome.facts.copy(schemaRefusal = schemaRefusal)
                if (outcome.text.isBlank()) LayoutNone(schemaDropped, told) else LayoutText(outcome.text, schemaDropped, told)
            }
            is GeminiOutcome.CutOff -> LayoutCutOff(
                outcome.text,
                schemaDropped,
                outcome.facts.copy(schemaRefusal = schemaRefusal)
            )
            is GeminiOutcome.RateLimited -> throw RateLimitedFailure(outcome.error)
            GeminiOutcome.TooLarge -> throw replyTooLarge(GEMINI, MAX_LAYOUT_REPLY_BYTES.toLong())
            is GeminiOutcome.Failed -> throw outcome.error
        }
    }
}

/**
 * A call the provider answered with HTTP 429, the first one: the writer sends no request after it. It is the failure
 * the call came to, [original], with a type that says the provider is limiting the account: the designer sends no
 * further request in that job. Like every failed call it is an [ImageGenerationException] whose cause chain holds the
 * [ProviderFailure] of what a person may be told.
 */
class RateLimitedFailure(val original: ImageGenerationException) : ImageGenerationException(original.message.orEmpty()) {
    init {
        initCause(original)
    }
}

/** The provider's own message when this outcome is a 400 whose message names the schema; null for any other outcome. */
private val GeminiOutcome.schemaRefusalMessage: String?
    get() = (this as? GeminiOutcome.Failed)?.takeIf { it.status == 400 }?.reason?.takeIf { it.contains("schema", ignoreCase = true) }

/** The writer on the real service; [url] is another only in a test. The key travels only in a request header. */
fun geminiLayoutWriter(
    apiKey: String,
    model: String,
    thinking: String = DEFAULT_LAYOUT_THINKING,
    url: String = GEMINI_URL
): GeminiLayoutWriter =
    GeminiLayoutWriter(model, thinking = thinking, send = geminiTextSend(apiKey, url))

/**
 * The body of one layout request: [geminiTextRequest] with the writer's token budget unless another is given, and the
 * [schema] when there is one.
 */
internal fun geminiLayoutRequestBody(
    model: String,
    system: String,
    prompt: String,
    schema: JsonObject?,
    pictures: List<PromptPicture> = emptyList(),
    thinking: String = DEFAULT_LAYOUT_THINKING,
    maxOutputTokens: Int = MAX_OUTPUT_TOKENS
): String = geminiTextRequest(model, system, prompt, pictures, thinking, maxOutputTokens, schema).toJson()
