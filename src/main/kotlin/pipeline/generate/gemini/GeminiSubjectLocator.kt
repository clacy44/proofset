package io.github.clacy44.creative.pipeline.generate.gemini

import com.google.genai.gaos.models.interactions.CreateModelInteraction
import io.github.clacy44.creative.pipeline.generate.LayoutCallFacts
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import io.github.clacy44.creative.pipeline.generate.ShortAnswer
import io.github.clacy44.creative.pipeline.generate.SubjectFailed
import io.github.clacy44.creative.pipeline.generate.SubjectFound
import io.github.clacy44.creative.pipeline.generate.SubjectLocation
import io.github.clacy44.creative.pipeline.generate.SubjectLocator
import io.github.clacy44.creative.pipeline.generate.SubjectNotFound
import io.github.clacy44.creative.pipeline.generate.SubjectRateLimited
import io.github.clacy44.creative.pipeline.generate.SubjectUnusable
import io.github.clacy44.creative.pipeline.generate.subjectBoxOf
import io.github.clacy44.creative.pipeline.generate.wholeNumber
import io.github.clacy44.creative.pipeline.template.plan.prompt.cutPromptValue
import io.github.clacy44.creative.pipeline.utils.onOneLine
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The longest a locating call may take, from the first request to the last retry. */
val LOCATE_CALL_TIMEOUT: Duration = 60.seconds

/** The thinking level of a locating call: finding a box needs no long thought. */
const val LOCATE_THINKING = "low"

/** The most tokens one answer may use, the model's thinking counted; the answer itself is a line. */
const val LOCATE_MAX_OUTPUT_TOKENS = 4_096

/** What the model is told: the standing instructions of every locating call, word for word. */
const val LOCATE_SYSTEM = "You locate one product in one photograph for a layout program. Answer only JSON."

/**
 * What the model is asked for [name] and [description]: the text of the contract word for word, with the two texts
 * filled in. Each is cut as the layout request cuts a product's texts ([cutPromptValue]: trimmed, then its first
 * characters), so that this request tells nothing of the campaign that the layout request
 * of the same job does not; then reduced to one line (every run of white space is one space) and trimmed, so that
 * neither can add a line to the request;
 * an empty description leaves no gap.
 */
fun locatePrompt(name: String, description: String): String {
    val product = listOf(name, description).map { cutPromptValue(it).onOneLine() }.filter { it.isNotEmpty() }
    val named = when (product.size) {
        2 -> product[0] + ". " + product[1]
        else -> product.firstOrNull()?.let { "$it." }.orEmpty()
    }
    return "The photograph may show this product: " + named +
        " Find the product itself (the pack, bottle, can, jar or object that is sold), " +
        "not the props, hands, table or scenery around it, and not its shadow or reflection. If several units of it " +
        "are shown together, box the group that reads as the subject. " +
        "Answer {\"found\": true, \"box_2d\": [ymin, xmin, ymax, xmax]} with the tightest box around it, " +
        "each number an integer from 0 to 1000, in thousandths of the photograph's height (y) and width (x). " +
        "Answer {\"found\": false} when the product is not clearly in the photograph."
}

/**
 * Asks the Gemini Interactions API where the product is in one photograph, through the SDK [client]
 * ([geminiSubjectLocator] builds the real one; a test builds one on a server of its own). A call is sent and timed out
 * as the layout writer's is ([GeminiClient.askText], [timeout]). [holdsKey] is the
 * studio's own test for a text that looks like a secret key (the one the designer applies to a brief); a name or
 * description that fails it, tested whole before it is cut, sends nothing. The photograph is sent as the PNG it is, as
 * one inline image after the text; nothing of it is in any result.
 */
class GeminiSubjectLocator internal constructor(
    override val model: String = DEFAULT_GEMINI_LAYOUT_MODEL,
    private val holdsKey: (String) -> Boolean,
    private val timeout: Duration = LOCATE_CALL_TIMEOUT,
    private val client: GeminiClient
) : SubjectLocator {
    override val id = "gemini"

    override val thinkingLevel: String get() = LOCATE_THINKING

    override suspend fun locate(photograph: ByteArray, name: String, description: String): SubjectLocation {
        if (photograph.isEmpty()) return SubjectFailed("There is no photograph to look at.")
        if (holdsKey(name) || holdsKey(description)) {
            return SubjectFailed(
                "The product's name or description holds something that looks like a secret key, so nothing was sent."
            )
        }
        val request = geminiLocateRequest(model, locatePrompt(name, description), photograph)
        return when (val outcome = client.askText(request, timeout)) {
            is GeminiOutcome.Answer -> readLocation(outcome.text, outcome.facts)
            is GeminiOutcome.CutOff -> SubjectUnusable(CUT_OFF_SENTENCE, outcome.facts)
            GeminiOutcome.TooLarge -> SubjectUnusable(TOO_LARGE_SENTENCE, LayoutCallFacts())
            is GeminiOutcome.RateLimited -> SubjectRateLimited()
            is GeminiOutcome.Failed -> SubjectFailed(outcome.summary, outcome.facts)
            is GeminiOutcome.TimedOut -> SubjectFailed(timedOutSentence(timeout), LayoutCallFacts())
            is GeminiOutcome.NotAsked -> SubjectFailed(outcome.summary ?: COULD_NOT_BE_ASKED, LayoutCallFacts())
        }
    }
}

/**
 * Builds the locator for the real service ([baseUrl] is the service's, and another only in a test); the [apiKey] only
 * ever travels in a request header.
 */
fun geminiSubjectLocator(
    apiKey: String,
    model: String,
    holdsKey: (String) -> Boolean,
    baseUrl: String = GEMINI_BASE
): GeminiSubjectLocator = GeminiSubjectLocator(model, holdsKey, client = geminiTextClient(apiKey, baseUrl))

/**
 * Builds the request: the model, [LOCATE_SYSTEM], the [prompt] and then the [photograph] as one inline PNG image block,
 * nothing kept on the provider's side, thinking [LOCATE_THINKING], at most [LOCATE_MAX_OUTPUT_TOKENS] tokens, and JSON
 * as the answer's type (no schema).
 */
internal fun geminiLocateRequest(model: String, prompt: String, photograph: ByteArray): CreateModelInteraction =
    GeminiRequest.text(
        model,
        LOCATE_SYSTEM,
        prompt,
        listOf(PromptPicture(photograph, "image/png", "photograph")),
        LOCATE_THINKING,
        LOCATE_MAX_OUTPUT_TOKENS
    )

/** The answer's text as a location: total, whatever the text is. */
internal fun readLocation(text: String, facts: LayoutCallFacts): SubjectLocation =
    ShortAnswer.read(text, { SubjectUnusable(it, facts) }) { locationIn(it, facts) }

private fun locationIn(root: JsonElement, facts: LayoutCallFacts): SubjectLocation {
    val answer = root as? JsonObject
    val flag = (answer?.get("found") as? JsonPrimitive)?.takeIf { !it.isString }?.content
    val found = when (flag) {
        "true" -> true
        "false" -> false
        else -> null
    } ?: return SubjectUnusable("The answer did not say whether the product was found.", facts)
    if (!found) return SubjectNotFound(facts)
    val numbers = (answer?.get("box_2d") as? JsonArray)?.takeIf { it.size == 4 }?.map { wholeNumber(it) }
        ?: return SubjectUnusable("The answer had no box of four numbers.", facts)
    if (numbers.any { it == null }) return SubjectUnusable("The box held a number that was not a whole number.", facts)
    val (ymin, xmin, ymax, xmax) = numbers.filterNotNull()
    val box = subjectBoxOf(ymin, xmin, ymax, xmax)
    return when (box) {
        null -> SubjectUnusable("The box was outside the photograph or not a plausible size for a product.", facts)
        else -> SubjectFound(box, facts)
    }
}
