package io.github.clacy44.creative.pipeline.generate.openai

import com.openai.models.responses.ResponseCreateParams
import io.github.clacy44.creative.pipeline.generate.DesignLooker
import io.github.clacy44.creative.pipeline.generate.LayoutCallFacts
import io.github.clacy44.creative.pipeline.generate.LookFailed
import io.github.clacy44.creative.pipeline.generate.LookRateLimited
import io.github.clacy44.creative.pipeline.generate.LookResult
import io.github.clacy44.creative.pipeline.generate.LookUnusable
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import io.github.clacy44.creative.pipeline.generate.gemini.CUT_OFF_SENTENCE
import io.github.clacy44.creative.pipeline.generate.gemini.LOOK_CALL_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.gemini.LOOK_MAX_OUTPUT_TOKENS
import io.github.clacy44.creative.pipeline.generate.gemini.LOOK_SYSTEM
import io.github.clacy44.creative.pipeline.generate.gemini.LOOK_THINKING
import io.github.clacy44.creative.pipeline.generate.gemini.lookPrompt
import io.github.clacy44.creative.pipeline.generate.gemini.readFaults
import kotlin.time.Duration

/** The sentence of a look the model declined to make. */
private const val LOOK_DECLINED_SENTENCE = "$OPENAI declined to look at these pictures."

/** The most pictures a look is given: the three sizes. */
private const val MAX_LOOK_PICTURES = 3

/**
 * Asks the OpenAI Responses API to look at the finished pictures of one design and name the faults of the closed list of
 * four, through the SDK [client] ([openAiDesignLooker] builds the real one; a test builds one on a server of its own).
 * The words of the request are the Gemini looker's ([LOOK_SYSTEM] and [lookPrompt]) and so is the reading of the
 * answer ([readFaults]). A call is sent and timed out as the layout writer's is ([OpenAiClient.askText], [timeout]). The
 * pictures are sent as the PNGs they are, as one inline image each after the text; nothing of them is in any result.
 */
class OpenAiDesignLooker internal constructor(
    override val model: String = DEFAULT_OPENAI_LAYOUT_MODEL,
    private val timeout: Duration = LOOK_CALL_TIMEOUT,
    private val client: OpenAiClient
) : DesignLooker {

    override val id = "openai"

    override val thinkingLevel: String get() = LOOK_THINKING

    override suspend fun look(pictures: List<PromptPicture>, sizes: List<String>): LookResult {
        if (pictures.isEmpty() || sizes.size != pictures.size || pictures.size > MAX_LOOK_PICTURES)
            return LookFailed("There is nothing to look at.")

        val request = openAiLookRequest(model, lookPrompt(sizes), pictures)

        return when (val outcome = client.askText(request, timeout)) {
            is OpenAiOutcome.Answer -> readFaults(outcome.text, outcome.facts, pictures.size)
            is OpenAiOutcome.CutOff -> LookUnusable(CUT_OFF_SENTENCE, outcome.facts)
            is OpenAiOutcome.Declined -> LookUnusable(LOOK_DECLINED_SENTENCE, outcome.facts)
            OpenAiOutcome.TooLarge -> LookUnusable(OPENAI_TOO_LARGE_SENTENCE, LayoutCallFacts())
            is OpenAiOutcome.RateLimited -> LookRateLimited()
            is OpenAiOutcome.Failed -> LookFailed(outcome.summary, outcome.facts)
            is OpenAiOutcome.TimedOut -> LookFailed(openAiTimedOutSentence(timeout), LayoutCallFacts())
            is OpenAiOutcome.NotAsked -> LookFailed(outcome.summary ?: OPENAI_COULD_NOT_BE_ASKED, LayoutCallFacts())
        }
    }
}

/**
 * Builds the looker for the real service ([baseUrl] is the service's, and another only in a test); the [apiKey] only
 * ever travels in the Authorization header.
 */
fun openAiDesignLooker(apiKey: String, model: String, baseUrl: String = OPENAI_BASE): OpenAiDesignLooker =
    OpenAiDesignLooker(model, client = openAiTextClient(apiKey, baseUrl))

/**
 * Builds the request: the model, [LOOK_SYSTEM], the [prompt] and then each picture as one inline PNG block, reasoning
 * effort [LOOK_THINKING], at most [LOOK_MAX_OUTPUT_TOKENS] tokens and no schema.
 */
internal fun openAiLookRequest(model: String, prompt: String, pictures: List<PromptPicture>): ResponseCreateParams =
    OpenAiRequest.text(model, LOOK_SYSTEM, prompt, pictures, LOOK_THINKING, LOOK_MAX_OUTPUT_TOKENS)
