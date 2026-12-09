package io.github.clacy44.creative.pipeline.generate.gemini

import com.google.genai.gaos.models.interactions.CreateModelInteraction
import io.github.clacy44.creative.pipeline.generate.DesignLooker
import io.github.clacy44.creative.pipeline.generate.LayoutCallFacts
import io.github.clacy44.creative.pipeline.generate.LookClean
import io.github.clacy44.creative.pipeline.generate.LookFailed
import io.github.clacy44.creative.pipeline.generate.LookFinding
import io.github.clacy44.creative.pipeline.generate.LookFound
import io.github.clacy44.creative.pipeline.generate.LookRateLimited
import io.github.clacy44.creative.pipeline.generate.LookResult
import io.github.clacy44.creative.pipeline.generate.LookUnusable
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import io.github.clacy44.creative.pipeline.generate.ShortAnswer
import io.github.clacy44.creative.pipeline.generate.lookFaultOf
import io.github.clacy44.creative.pipeline.generate.stringOrNull
import io.github.clacy44.creative.pipeline.generate.wholeNumber
import io.github.clacy44.creative.pipeline.utils.onOneLine
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** The longest a look may take, from the first request to the last retry: the model reads three pictures. */
val LOOK_CALL_TIMEOUT: Duration = 90.seconds

/** The thinking level of a look: naming faults from a closed list of four needs no long thought. */
const val LOOK_THINKING = "low"

/** The most tokens one answer may use, the model's thinking counted; the answer itself is a line. */
const val LOOK_MAX_OUTPUT_TOKENS = 8_192

/** The most faults an answer may name. */
const val MAX_LOOK_FAULTS = 8

/**
 * The version of the look's instructions, which are [LOOK_SYSTEM] and [lookPrompt]; a look's answer file says which
 * asked.
 */
const val LOOK_PROMPT_VERSION = 2

/** What the model is told: the standing instructions of every look, word for word. */
const val LOOK_SYSTEM = "You check finished advertising creatives for four visible faults. Answer only JSON."

/**
 * What the model is asked of the pictures of one design: the text of the contract word for word, with the count and the
 * one-line [sizes] filled in (each is a built-in format's name and its pixels; no word of the campaign goes in).
 * Pictures are named by their number in the order they are sent.
 */
fun lookPrompt(sizes: List<String>): String {
    val named = sizes.mapIndexed { i, size -> "picture ${i + 1} is ${size.onOneLine()}" }
    val list = when {
        named.size <= 1 -> named.joinToString()
        else -> named.dropLast(1).joinToString(", ") + " and " + named.last()
    }
    val count = "${sizes.size} ${if (sizes.size == 1) "size" else "sizes"}"
    return LOOK_PROMPT.replace("{n} sizes", count).replace("{list}", list)
}

private val LOOK_PROMPT = listOf(
    "The pictures are one advertisement drawn by a layout program in {n} sizes: {list}. You are not asked whether " +
        "you like it. Plain gray boxes stand in for the logo and for some of the words: treat each gray box as words " +
        "or a logo that are there, and never as a fault.",
    "",
    "Look at each picture for these four faults, and only these:",
    "overProduct: a panel, band, triangle, line, outline, ring, badge or logo is drawn over the product itself (the " +
        "pack, bottle, can, jar or object that is sold), so that part of the product is hidden or crossed. A shape " +
        "over the photograph's background, beside the product, is not this fault.",
    "pictureNotched: a small panel or triangle cuts into one edge of the photograph and leaves a notch or a step in " +
        "it, where the edge would otherwise be one straight or smoothly curved line. A shape that runs along the " +
        "whole of the edge, a slanted or curved edge, and a badge that overlaps the edge are not this fault.",
    "sliver: a thin strip or wedge of a color shape, much narrower than the shapes beside it, shows between a panel " +
        "and the photograph, between two panels, or at the edge of the picture, as if it were left over.",
    "emptyEnd: at the top or the bottom of the picture (in the square picture also at its left or right side), a " +
        "quarter or more of the picture holds nothing but the background color, or the background and thin lines or " +
        "small ornaments.",
    "",
    "These are not faults: shapes that run off the edge of the picture; a badge that overlaps the edge of the " +
        "photograph but not the product; a slanted, curved, arched or round window; a tinted photograph; the colors; " +
        "the typeface; the words; the gray boxes; anything that is a matter of taste.",
    "",
    "Most designs have none of these faults. Name a fault only when you can see it plainly in that picture; when you " +
        "are unsure, leave it out.",
    "Answer {\"faults\": []} when there is none. Otherwise answer one entry for each fault you see, naming the " +
        "picture by its number, for example {\"faults\": [{\"picture\": 1, \"fault\": \"emptyEnd\"}]}. Use only the " +
        "four fault words above, at most 8 entries, and nothing else."
).joinToString("\n")

/**
 * Asks the Gemini Interactions API to look at the finished pictures of one design and name the faults of the closed
 * list of four, through the SDK [client] ([geminiDesignLooker] builds the real one; a test builds one on a server of
 * its own). A call is sent and timed out as the layout writer's is ([GeminiClient.askText], [timeout]). The pictures
 * are sent as the PNGs they are, as one inline image each after the text; nothing of them is in any result.
 */
class GeminiDesignLooker internal constructor(
    override val model: String = DEFAULT_GEMINI_LAYOUT_MODEL,
    private val timeout: Duration = LOOK_CALL_TIMEOUT,
    private val client: GeminiClient
) : DesignLooker {
    override val id = "gemini"

    override val thinkingLevel: String get() = LOOK_THINKING

    override suspend fun look(pictures: List<PromptPicture>, sizes: List<String>): LookResult {
        if (pictures.isEmpty() || sizes.size != pictures.size || pictures.size > MAX_LOOK_PICTURES) return LookFailed(
            "There is nothing to look at."
        )
        val request = geminiLookRequest(model, lookPrompt(sizes), pictures)
        return when (val outcome = client.askText(request, timeout)) {
            is GeminiOutcome.Answer -> readFaults(outcome.text, outcome.facts, pictures.size)
            is GeminiOutcome.CutOff -> LookUnusable(CUT_OFF_SENTENCE, outcome.facts)
            GeminiOutcome.TooLarge -> LookUnusable(TOO_LARGE_SENTENCE, LayoutCallFacts())
            is GeminiOutcome.RateLimited -> LookRateLimited()
            is GeminiOutcome.Failed -> LookFailed(outcome.summary, outcome.facts)
            is GeminiOutcome.TimedOut -> LookFailed(timedOutSentence(timeout), LayoutCallFacts())
            is GeminiOutcome.NotAsked -> LookFailed(outcome.summary ?: COULD_NOT_BE_ASKED, LayoutCallFacts())
        }
    }
}

/** The most pictures a look is given: the three sizes. */
private const val MAX_LOOK_PICTURES = 3

/**
 * Builds the looker for the real service ([baseUrl] is the service's, and another only in a test); the [apiKey] only
 * ever travels in a request header.
 */
fun geminiDesignLooker(apiKey: String, model: String, baseUrl: String = GEMINI_BASE): GeminiDesignLooker =
    GeminiDesignLooker(model, client = geminiTextClient(apiKey, baseUrl))

/**
 * Builds the request: the model, [LOOK_SYSTEM], the [prompt] and then each picture as one inline PNG block, thinking
 * [LOOK_THINKING], at most [LOOK_MAX_OUTPUT_TOKENS] tokens, JSON as the answer's type and no schema.
 */
internal fun geminiLookRequest(model: String, prompt: String, pictures: List<PromptPicture>): CreateModelInteraction =
    GeminiRequest.text(model, LOOK_SYSTEM, prompt, pictures, LOOK_THINKING, LOOK_MAX_OUTPUT_TOKENS)

/**
 * The answer's text as the faults it names: total, whatever the text is. The form is {"faults": [{"picture": 1,
 * "fault": "emptyEnd"}]}, at most [MAX_LOOK_FAULTS] entries, each picture a whole number from 1 to [pictures] and each
 * fault one of the four words, the case counting. A word that is not on the list spoils the whole answer (the list is
 * closed), and so does any key that is not named. Nothing of the text is kept in the result.
 */
internal fun readFaults(text: String, facts: LayoutCallFacts, pictures: Int): LookResult =
    ShortAnswer.read(text, { LookUnusable(it, facts) }) { faultsIn(it, facts, pictures) }

private fun faultsIn(root: JsonElement, facts: LayoutCallFacts, pictures: Int): LookResult {
    val faults = (root as? JsonObject)?.takeIf { it.keys == setOf("faults") }?.get("faults") as? JsonArray
    val entries = faults?.takeIf { it.size <= MAX_LOOK_FAULTS }
        ?: return LookUnusable(ShortAnswer.NOT_EXPECTED_FORM, facts)
    val findings = entries.map { entry ->
        val fields = (entry as? JsonObject)?.takeIf { it.keys == setOf("picture", "fault") }
        val picture = fields?.get("picture")?.let { wholeNumber(it) }?.takeIf { it in 1..pictures }
        val word = fields?.get("fault").stringOrNull()
        val fault = word?.let { lookFaultOf(it) }
        if (picture == null || fault == null) return LookUnusable(
            "The answer named a fault or a picture that is not on the list.",
            facts
        )
        LookFinding(picture, fault)
    }.distinct()
    return if (findings.isEmpty()) LookClean(facts) else LookFound(findings, facts)
}
