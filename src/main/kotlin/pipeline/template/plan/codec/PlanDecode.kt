package io.github.clacy44.creative.pipeline.template.plan.codec

import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import kotlinx.serialization.json.Json

/** The longest answer, in characters, that is read at all. */
const val MAX_PLAN_TEXT = 24_000

/** The outcome of a step that turns its input into a value or into sentences saying why not. */
sealed interface PlanResult<out T> {
    class Ok<out T>(val value: T) : PlanResult<T>

    /** [problems] are sentences a person may read, in the order the checks found them. */
    class Refused(val problems: List<String>) : PlanResult<Nothing>
}

private val planJson = Json {
    ignoreUnknownKeys = false
    isLenient = false
    coerceInputValues = false
}

private val fence = Regex("^```[A-Za-z]*[ \\t]*\\r?\\n(.*?)\\r?\\n?```$", RegexOption.DOT_MATCHES_ALL)

/**
 * The first check, then the second (PlanRules.kt lists them in order). Text longer than [MAX_PLAN_TEXT] characters is
 * refused before it is looked at; one surrounding fence of three backticks, with or without a language word, is removed
 * and nothing else is cleaned up. The plan is read strictly (PlanStrict.kt) before the decoder sees it: a key given
 * twice, an unknown or missing key, a word outside its list, a value of the wrong kind (a number or true or false
 * written as a string, text where a number goes), and a whole number with a fraction, an exponent, a plus sign, a
 * leading zero or too large for an Int are all refused, in a sentence that names the JSON path. A text of the [form]
 * ANSWER, the default, does not know the key direction and refuses it as an unknown key; a stored plan is read as
 * [PlanForm.STORED].
 */
fun decodePlan(text: String, form: PlanForm = PlanForm.ANSWER): PlanResult<LayoutPlan> {
    if (text.length > MAX_PLAN_TEXT)
        return PlanResult.Refused(listOf("The answer has ${text.length} characters; at most $MAX_PLAN_TEXT are read."))

    val body = text.trim().let { trimmed -> fence.matchEntire(trimmed)?.groupValues?.get(1) ?: trimmed }
    strictProblem(body, form)?.let { return PlanResult.Refused(listOf(it)) }

    return try {
        PlanResult.Ok(planJson.decodeFromString(LayoutPlan.serializer(), body))
    } catch (_: IllegalArgumentException) {
        // The strict pass has refused every fault it knows; this is for a fault of the text that it has no sentence
        // for.
        PlanResult.Refused(listOf(notLayoutData("the text does not fit the layout format")))
    }
}

/** The plan as JSON text, the form a decoded plan is stored in; the keys follow the order of the types. */
fun encodePlan(plan: LayoutPlan): String = planJson.encodeToString(LayoutPlan.serializer(), plan)

/** One shape of a plan as a single line of JSON, written as [encodePlan] writes it. */
internal fun encodeShape(layout: ShapeLayout): String = planJson.encodeToString(ShapeLayout.serializer(), layout)
