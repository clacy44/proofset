package io.github.clacy44.creative.pipeline.generate.openai

import com.openai.models.responses.ResponseCreateParams
import io.github.clacy44.creative.pipeline.generate.AnswerSchema
import io.github.clacy44.creative.pipeline.generate.LayoutCutOff
import io.github.clacy44.creative.pipeline.generate.LayoutDeclined
import io.github.clacy44.creative.pipeline.generate.LayoutNone
import io.github.clacy44.creative.pipeline.generate.LayoutReply
import io.github.clacy44.creative.pipeline.generate.LayoutText
import io.github.clacy44.creative.pipeline.generate.LayoutWriter
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import io.github.clacy44.creative.pipeline.generate.SchemaDroppedFailure
import io.github.clacy44.creative.pipeline.generate.asQuotedLine
import io.github.clacy44.creative.pipeline.generate.gemini.DEFAULT_LAYOUT_THINKING
import io.github.clacy44.creative.pipeline.generate.gemini.LAYOUT_CALL_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.gemini.LAYOUT_THINKING_LEVELS
import io.github.clacy44.creative.pipeline.generate.gemini.MAX_LAYOUT_REPLY_BYTES
import io.github.clacy44.creative.pipeline.generate.gemini.RateLimitedFailure
import io.github.clacy44.creative.pipeline.generate.providerError
import io.github.clacy44.creative.pipeline.generate.replyTooLarge
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject

/** The OpenAI text model that writes layout plans unless the setting OPENAI_LAYOUT_MODEL names another. */
const val DEFAULT_OPENAI_LAYOUT_MODEL = "gpt-6.2-sol"

/** The answer's token budget, the model's reasoning counted: the budget the Gemini writer has, a plan being about 2,000 tokens. */
internal const val OPENAI_MAX_OUTPUT_TOKENS = 65_536

/** The sentence of an answer the model declined to give. */
internal const val OPENAI_DECLINED_SENTENCE = "$OPENAI declined to write this layout."

/** The sentence of a cast the model declined to give. */
internal const val OPENAI_CAST_DECLINED_SENTENCE = "$OPENAI declined to choose the designs' systems."

private fun requireThinkingLevel(level: String) =
    require(level in LAYOUT_THINKING_LEVELS) {
        "the thinking level must be one of ${LAYOUT_THINKING_LEVELS.joinToString(", ")}"
    }

/**
 * Writes layout plans with the OpenAI Responses API through the SDK [client] ([openAiLayoutWriter] builds the real one;
 * a test builds one on a server of its own). A request is sent and timed out as the looker's is ([OpenAiClient.askText],
 * [timeout]). A call asks for a plan (the [schema]), for an art direction (the [directionSchema]) or for the cast of a
 * request (the [castSchema]), as its [AnswerSchema] says. A 400 that names the schema is asked again once without it,
 * and this writer never sends that schema again (the studio makes one writer for a job, so a job's later calls are sent
 * without it from the start); a refused schema of one kind does not drop the schema of another kind. A call that fails
 * after that is a [SchemaDroppedFailure], so that the schema's fall-back is told even though no reply came. A 429 is a
 * [RateLimitedFailure]. A call may carry pictures: the input is then one user message with the text and one image each.
 * [thinking] is one of [LAYOUT_THINKING_LEVELS], sent as the reasoning effort.
 */
class OpenAiLayoutWriter internal constructor(
    override val model: String = DEFAULT_OPENAI_LAYOUT_MODEL,
    private val timeout: Duration = LAYOUT_CALL_TIMEOUT,
    private val schema: JsonObject = openAiPlanSchema(),
    private val directionSchema: JsonObject = openAiDirectionSchema(),
    private val castSchema: JsonObject = openAiCastSchema(),
    private val thinking: String = DEFAULT_LAYOUT_THINKING,
    private val client: OpenAiClient
) : LayoutWriter {

    override val id = "openai"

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

        private suspend fun askOnce(withSchema: Boolean): OpenAiOutcome = client.askText(
            openAiLayoutRequest(model, system, prompt, schemaOf(answer).takeIf { withSchema }, pictures, level, answer = answer),
            timeout - started.elapsedNow()
        )

        private fun schemaOf(answer: AnswerSchema): JsonObject = when (answer) {
            AnswerSchema.PLAN -> schema
            AnswerSchema.DIRECTION -> directionSchema
            AnswerSchema.CAST -> castSchema
        }

        /** A completed answer without text or refusal is [LayoutNone]; a refusal or a filtered answer is [LayoutDeclined]. */
        private fun layoutReply(outcome: OpenAiOutcome): LayoutReply = when (outcome) {
            is OpenAiOutcome.Answer -> {
                val told = outcome.facts.copy(schemaRefusal = schemaRefusal)

                if (outcome.text.isBlank())
                    LayoutNone(schemaDropped, told)
                else
                    LayoutText(outcome.text, schemaDropped, told)
            }
            is OpenAiOutcome.CutOff -> LayoutCutOff(
                outcome.text,
                schemaDropped,
                outcome.facts.copy(schemaRefusal = schemaRefusal)
            )
            is OpenAiOutcome.Declined -> LayoutDeclined(
                if (answer == AnswerSchema.CAST) OPENAI_CAST_DECLINED_SENTENCE else OPENAI_DECLINED_SENTENCE,
                schemaDropped,
                outcome.facts.copy(schemaRefusal = schemaRefusal)
            )
            is OpenAiOutcome.RateLimited -> throw RateLimitedFailure(outcome.error)
            OpenAiOutcome.TooLarge -> throw replyTooLarge(OPENAI, MAX_LAYOUT_REPLY_BYTES.toLong())
            is OpenAiOutcome.Failed -> throw outcome.error
            is OpenAiOutcome.TimedOut ->
                throw providerError(openAiTimedOutSentence(timeout), "$OPENAI did not answer in time")
            is OpenAiOutcome.NotAsked -> throw outcome.error
        }
    }
}

/** The provider's own message when this outcome is a 400 whose message names the schema; null for any other outcome. */
private val OpenAiOutcome.schemaRefusalMessage: String?
    get() = (this as? OpenAiOutcome.Failed)?.takeIf { it.status == 400 }?.reason
        ?.takeIf { it.contains("schema", ignoreCase = true) }

/** The writer on the real service; [baseUrl] is another only in a test. The key travels only in a request header. */
fun openAiLayoutWriter(
    apiKey: String,
    model: String,
    thinking: String = DEFAULT_LAYOUT_THINKING,
    baseUrl: String = OPENAI_BASE
): OpenAiLayoutWriter = OpenAiLayoutWriter(model, thinking = thinking, client = openAiTextClient(apiKey, baseUrl))

/**
 * One layout request: [OpenAiRequest.text] with the writer's token budget unless another is given, and the [schema]
 * when there is one, under the name of the kind of [answer] it is the schema of.
 */
internal fun openAiLayoutRequest(
    model: String,
    system: String,
    prompt: String,
    schema: JsonObject?,
    pictures: List<PromptPicture> = emptyList(),
    thinking: String = DEFAULT_LAYOUT_THINKING,
    maxOutputTokens: Int = OPENAI_MAX_OUTPUT_TOKENS,
    answer: AnswerSchema = AnswerSchema.PLAN
): ResponseCreateParams {
    val name = when (answer) {
        AnswerSchema.PLAN -> PLAN_SCHEMA_NAME
        AnswerSchema.DIRECTION -> DIRECTION_SCHEMA_NAME
        AnswerSchema.CAST -> CAST_SCHEMA_NAME
    }

    return OpenAiRequest.text(model, system, prompt, pictures, thinking, maxOutputTokens, schema, name)
}
