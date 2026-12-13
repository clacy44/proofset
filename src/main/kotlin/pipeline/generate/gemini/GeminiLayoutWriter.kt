package io.github.clacy44.creative.pipeline.generate.gemini

import com.google.genai.gaos.models.interactions.CreateModelInteraction
import io.github.clacy44.creative.pipeline.generate.AnswerSchema
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.LayoutCutOff
import io.github.clacy44.creative.pipeline.generate.LayoutNone
import io.github.clacy44.creative.pipeline.generate.LayoutReply
import io.github.clacy44.creative.pipeline.generate.LayoutText
import io.github.clacy44.creative.pipeline.generate.LayoutWriter
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import io.github.clacy44.creative.pipeline.generate.ProviderFailure
import io.github.clacy44.creative.pipeline.generate.SchemaDroppedFailure
import io.github.clacy44.creative.pipeline.generate.asQuotedLine
import io.github.clacy44.creative.pipeline.generate.providerError
import io.github.clacy44.creative.pipeline.generate.replyTooLarge
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject

/**
 * The Gemini text model that writes layout plans unless the setting GEMINI_LAYOUT_MODEL names another. Measured on
 * 2026-12-06: all 3 of its plans passed the rules and the render proof first time and none of the 8 plans of
 * gemini-3.8-flash passed the rules. At thinking level "low" it took 16 to 21 seconds a call and used about 2,300 to
 * 2,900 thinking tokens and 1,600 to 2,300 output tokens, where gemini-3.8-flash took 12 to 13 seconds and used no
 * thinking tokens.
 */
const val DEFAULT_GEMINI_LAYOUT_MODEL = "gemini-4-hydrogen"

/** The longest one call may take, retries included; each request is also bounded by the client ([geminiClient]). */
val LAYOUT_CALL_TIMEOUT: Duration = 240.seconds

/**
 * The answer's token budget, the model's thinking counted: its documented maximum output
 * (https://aistudio.google.com/docs/thinking.md). A plan is about 2,000 tokens; a call that thinks up to the cap ends
 * with the status "incomplete", and the designer then asks again one level lower ([lowerLayoutThinking]).
 */
internal const val MAX_OUTPUT_TOKENS = 65_536

/** The values of generation_config.thinking_level that this model takes, lowest first ("minimal" is not supported). */
val LAYOUT_THINKING_LEVELS: List<String> = listOf("low", "medium", "high", "xhigh")

/**
 * How much the model thinks before it answers, unless the setting GEMINI_LAYOUT_THINKING names another level. Measured
 * on the first live batch of
 * layouts with pictures (2026-12-06): at "high" a request took 86 to 149 s and used 18,000 to 32,768 thinking tokens,
 * and two answers were cut off; at "medium" one request took 40 s, used 7,545 thinking tokens and came back complete.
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
    require(level in LAYOUT_THINKING_LEVELS) {
        "the thinking level must be one of ${LAYOUT_THINKING_LEVELS.joinToString(", ")}"
    }

/**
 * Writes layout plans with the Gemini Interactions API through the SDK [client] ([geminiLayoutWriter] builds the real
 * one; a test builds one on a server of its own). A request is sent and timed out as the locator's and the looker's are
 * ([GeminiClient.askText], [timeout]). A call asks for a plan (the [schema]), for an art direction (the
 * [directionSchema]) or for the cast of a request (the [castSchema]), as its [AnswerSchema] says. A 400 that names the
 * schema is asked again once without it, and this writer never sends that schema again (the studio makes one writer for
 * a job, so a job's later calls are sent without it from the start); a refused schema of one kind does not drop the
 * schema of another kind. A call that fails after that is a [SchemaDroppedFailure], so that the schema's fall-back is
 * told even though no reply came. A 429 is a [RateLimitedFailure]. A call may carry pictures: the input is then the
 * text and one image block each. [thinking] is one of [LAYOUT_THINKING_LEVELS].
 */
class GeminiLayoutWriter internal constructor(
    override val model: String = DEFAULT_GEMINI_LAYOUT_MODEL,
    private val timeout: Duration = LAYOUT_CALL_TIMEOUT,
    private val schema: JsonObject = geminiPlanSchema(),
    private val directionSchema: JsonObject = geminiDirectionSchema(),
    private val castSchema: JsonObject = geminiCastSchema(),
    private val thinking: String = DEFAULT_LAYOUT_THINKING,
    private val client: GeminiClient
) : LayoutWriter {

    override val id = "gemini"

    override val thinkingLevel: String get() = thinking

    /** Set once the provider has refused the schema of that kind of answer: no later call of this writer sends it. */
    private val schemaRefused = AnswerSchema.entries.associateWith { AtomicBoolean(false) }

    init {
        requireThinkingLevel(thinking)
    }

    override suspend fun write(
        system: String,
        prompt: String,
        pictures: List<PromptPicture>,
        thinking: String?,
        schema: AnswerSchema
    ): LayoutReply {
        thinking?.let(::requireThinkingLevel)
        val call = Call(system, prompt, pictures, level = thinking ?: this.thinking, answer = schema)

        try {
            return call.ask()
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
        val level: String,
        val answer: AnswerSchema
    ) {

        var schemaDropped = false
        var schemaRefusal: String? = null

        // The limit is that of the whole call: the second ask has what the first left of it.
        private val started = TimeSource.Monotonic.markNow()

        suspend fun ask(): LayoutReply {
            val refusedFlag = schemaRefused.getValue(answer)

            if (!refusedFlag.get()) {
                val outcome = askOnce(withSchema = true)
                val refused = outcome.schemaRefusalMessage ?: return layoutReply(outcome)
                refusedFlag.set(true)
                schemaRefusal = refused.asQuotedLine()
            }

            schemaDropped = true
            return layoutReply(askOnce(withSchema = false))
        }

        private suspend fun askOnce(withSchema: Boolean): GeminiOutcome = client.askText(
            geminiLayoutRequest(model, system, prompt, schemaOf(answer).takeIf { withSchema }, pictures, level),
            timeout - started.elapsedNow()
        )

        private fun schemaOf(answer: AnswerSchema): JsonObject = when (answer) {
            AnswerSchema.PLAN -> schema
            AnswerSchema.DIRECTION -> directionSchema
            AnswerSchema.CAST -> castSchema
        }

        /**
         * A completed answer without text is [LayoutNone]; the reply has no field in which a model refuses, so this
         * writer never answers with a LayoutDeclined.
         */
        private fun layoutReply(outcome: GeminiOutcome): LayoutReply = when (outcome) {
            is GeminiOutcome.Answer -> {
                val told = outcome.facts.copy(schemaRefusal = schemaRefusal)

                if (outcome.text.isBlank())
                    LayoutNone(schemaDropped, told)
                else
                    LayoutText(outcome.text, schemaDropped, told)
            }
            is GeminiOutcome.CutOff -> LayoutCutOff(
                outcome.text,
                schemaDropped,
                outcome.facts.copy(schemaRefusal = schemaRefusal)
            )
            is GeminiOutcome.RateLimited -> throw RateLimitedFailure(outcome.error)
            GeminiOutcome.TooLarge -> throw replyTooLarge(GEMINI, MAX_LAYOUT_REPLY_BYTES.toLong())
            is GeminiOutcome.Failed -> throw outcome.error
            is GeminiOutcome.TimedOut ->
                throw providerError(timedOutSentence(timeout), "$GEMINI did not answer in time")
            is GeminiOutcome.NotAsked -> throw outcome.error
        }
    }
}

/**
 * A call the provider answered with HTTP 429, the first one: the writer sends no request after it. It is the failure
 * the call came to, [original], with a type that says the provider is limiting the account: the designer sends no
 * further request in that job. Like every failed call it is an [ImageGenerationException] whose cause chain holds the
 * [ProviderFailure] of what a person may be told.
 */
class RateLimitedFailure(
    val original: ImageGenerationException
) : ImageGenerationException(original.message.orEmpty()) {

    init {
        initCause(original)
    }
}

/** The provider's own message when this outcome is a 400 whose message names the schema; null for any other outcome. */
private val GeminiOutcome.schemaRefusalMessage: String?
    get() = (this as? GeminiOutcome.Failed)?.takeIf { it.status == 400 }?.reason
        ?.takeIf { it.contains("schema", ignoreCase = true) }

/** The writer on the real service; [baseUrl] is another only in a test. The key travels only in a request header. */
fun geminiLayoutWriter(
    apiKey: String,
    model: String,
    thinking: String = DEFAULT_LAYOUT_THINKING,
    baseUrl: String = GEMINI_BASE
): GeminiLayoutWriter = GeminiLayoutWriter(model, thinking = thinking, client = geminiTextClient(apiKey, baseUrl))

/**
 * One layout request: [GeminiRequest.text] with the writer's token budget unless another is given, and the [schema]
 * when there is one.
 */
internal fun geminiLayoutRequest(
    model: String,
    system: String,
    prompt: String,
    schema: JsonObject?,
    pictures: List<PromptPicture> = emptyList(),
    thinking: String = DEFAULT_LAYOUT_THINKING,
    maxOutputTokens: Int = MAX_OUTPUT_TOKENS
): CreateModelInteraction = GeminiRequest.text(model, system, prompt, pictures, thinking, maxOutputTokens, schema)
