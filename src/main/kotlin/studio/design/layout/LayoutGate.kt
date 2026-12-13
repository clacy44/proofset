package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.studio.keys.holdsKey

/**
 * The one door by which text from a provider, or from the import route, comes toward storage, the catalog or the
 * engine: it is decoded, checked and compiled by the pipeline's [acceptPlan] under [id] (made by the server, never
 * taken from the text), and then proved by the caller. Text that holds a configured key, or anything shaped like one
 * ([holdsKey]), is refused first: a plan is stored and shown, and a key must not be in it. The plan that is read is
 * tested too, written again ([encodePlan]): a value that the text writes with JSON unicode escapes is not in the text
 * as it stands, and is in the plan. [form] is [PlanForm.STORED] only for a plan the studio itself stored.
 */
fun gateLayout(
    text: String,
    id: String,
    secrets: Collection<String>,
    form: PlanForm = PlanForm.ANSWER
): PlanResult<AcceptedPlan> {
    if (holdsKey(text, secrets))
        return PlanResult.Refused(listOf(KEY_IN_TEXT_SENTENCE))

    val accepted = acceptPlan(text, id, form)

    if (accepted is PlanResult.Ok && holdsKey(encodePlan(accepted.value.plan), secrets))
        return PlanResult.Refused(listOf(KEY_IN_TEXT_SENTENCE))

    return accepted
}

private const val KEY_IN_TEXT_SENTENCE = "The text holds something that looks like a secret key, so it was not read."

/**
 * The plan that [text] reads as, written again, or null when [text] is not a plan: what a person is shown of it, with
 * every escape of its text decoded.
 */
fun decodedPlanText(text: String): String? = (decodePlan(text) as? PlanResult.Ok)?.let { encodePlan(it.value) }

private val unicodeEscape = Regex("""\\u([0-9a-fA-F]{4})""")

/**
 * [text] with every JSON unicode escape (a backslash, u and four hexadecimal digits in either case) written as its
 * character: the one place a text that is not a plan is read so.
 */
internal fun escapesRead(text: String): String = unicodeEscape.replace(text) {
    it.groupValues[1]
        .toInt(16)
        .toChar()
        .toString()
}

/**
 * True when [text] holds a key as it is written, or with its unicode escapes read ([escapesRead]), or when the plan it
 * reads as ([decodedPlanText]) holds one: such an answer is not stored and is not sent back, whether or not it is a
 * plan.
 */
fun answerRepeatsKey(text: String, secrets: Collection<String>): Boolean =
    holdsKey(text, secrets) ||
        holdsKey(escapesRead(text), secrets) ||
        decodedPlanText(text)?.let { holdsKey(it, secrets) } == true
