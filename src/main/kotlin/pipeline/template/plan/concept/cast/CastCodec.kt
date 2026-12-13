package io.github.clacy44.creative.pipeline.template.plan.concept.cast

import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.notLayoutData
import io.github.clacy44.creative.pipeline.template.plan.codec.schemaOf
import io.github.clacy44.creative.pipeline.template.plan.codec.strictProblem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** The longest cast answer, in characters, that is read at all. */
const val MAX_CAST_TEXT = 4_000

private val castJson = Json {
    ignoreUnknownKeys = false
    isLenient = false
    coerceInputValues = false
}

private val fence = Regex("^```[A-Za-z]*[ \\t]*\\r?\\n(.*?)\\r?\\n?```$", RegexOption.DOT_MATCHES_ALL)

/**
 * The JSON schema of the cast a model writes, walked off [CastAnswer]'s own types as the direction's schema is
 * (PlanSchema.kt), so that the keys and the words cannot drift from what [decodeCast] accepts. It has no list bounds:
 * the check reads the first cells that the request has candidates for.
 */
val castSchema: JsonObject by lazy { schemaOf(CastAnswer.serializer().descriptor) { _, _ -> null } }

/**
 * The cast a model answered, read as decodeDirected reads a direction: text longer than [MAX_CAST_TEXT] characters is
 * refused before it is looked at; one surrounding fence of three backticks, with or without a language word, is removed
 * and nothing else is cleaned up. A key given twice, an unknown or missing key, a word outside its list and a value of
 * the wrong kind are refused in a sentence that names the JSON path.
 */
fun decodeCast(text: String): PlanResult<CastAnswer> {
    if (text.length > MAX_CAST_TEXT)
        return PlanResult.Refused(listOf("The answer has ${text.length} characters; at most $MAX_CAST_TEXT are read."))

    val body = text.trim().let { trimmed -> fence.matchEntire(trimmed)?.groupValues?.get(1) ?: trimmed }
    strictProblem(body, CastAnswer.serializer().descriptor)?.let { return PlanResult.Refused(listOf(it)) }

    return try {
        PlanResult.Ok(castJson.decodeFromString(CastAnswer.serializer(), body))
    } catch (_: IllegalArgumentException) {
        // The strict pass has refused every fault it knows; this is for a fault of the text that it has no sentence for.
        PlanResult.Refused(listOf(notLayoutData("the text does not fit the layout format")))
    }
}
