package io.github.clacy44.creative.pipeline.template.plan.direct.codec

import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.notLayoutData
import io.github.clacy44.creative.pipeline.template.plan.codec.strictProblem
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import kotlinx.serialization.json.Json

/** The longest direction answer, in characters, that is read at all. */
const val MAX_DIRECTION_TEXT = 8_000

private val directionJson = Json {
    ignoreUnknownKeys = false
    isLenient = false
    coerceInputValues = false
}

private val fence = Regex("^```[A-Za-z]*[ \\t]*\\r?\\n(.*?)\\r?\\n?```$", RegexOption.DOT_MATCHES_ALL)

/**
 * The art direction a model answered, read strictly as decodePlan reads a plan (PlanStrict.kt): text longer than
 * [MAX_DIRECTION_TEXT] characters is refused before it is looked at; one surrounding fence of three backticks, with or
 * without a language word, is removed and nothing else is cleaned up. A key given twice, an unknown or missing key, a
 * word outside its list, a value of the wrong kind and a whole number that is not written as digits only are refused in
 * a sentence that names the JSON path. The ranges of the values, and which choices a style allows, are the business of
 * the rules (DirectionRules.kt, StyleRules.kt), not of the reader.
 */
fun decodeDirected(text: String): PlanResult<DirectedAnswer> {
    if (text.length > MAX_DIRECTION_TEXT)
        return PlanResult.Refused(listOf("The answer has ${text.length} characters; at most $MAX_DIRECTION_TEXT are read."))

    val body = text.trim().let { trimmed -> fence.matchEntire(trimmed)?.groupValues?.get(1) ?: trimmed }
    strictProblem(body, DirectedAnswer.serializer().descriptor)?.let { return PlanResult.Refused(listOf(it)) }

    return try {
        PlanResult.Ok(directionJson.decodeFromString(DirectedAnswer.serializer(), body))
    } catch (_: IllegalArgumentException) {
        // The strict pass has refused every fault it knows; this is for a fault of the text that it has no sentence
        // for.
        PlanResult.Refused(listOf(notLayoutData("the text does not fit the layout format")))
    }
}

/** The answer as JSON text, the form a stored one is kept in; the keys follow the order of the types. */
fun encodeDirected(answer: DirectedAnswer): String = directionJson.encodeToString(DirectedAnswer.serializer(), answer)
