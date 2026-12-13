package io.github.clacy44.creative.pipeline.template.plan

import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan

/** A plan that passed checks 1 to 9: the plan as read and the template it compiles to. */
class AcceptedPlan(
    val plan: LayoutPlan,
    val template: Template
)

/**
 * Checks 1 to 9 in order for an answer's [text] (decode, then [checkPlan], then [compilePlan] under [id]); stops at the
 * first step that has something to say. What a stored plan goes through when it is read back (with the [form]
 * [PlanForm.STORED]), and what an answer goes through before it is proved.
 */
fun acceptPlan(text: String, id: String, form: PlanForm = PlanForm.ANSWER): PlanResult<AcceptedPlan> {
    val plan = when (val decoded = decodePlan(text, form)) {
        is PlanResult.Ok -> decoded.value
        is PlanResult.Refused -> return decoded
    }

    val problems = checkPlan(plan)

    if (problems.isNotEmpty())
        return PlanResult.Refused(problems)

    return when (val compiled = compilePlan(plan, id)) {
        is PlanResult.Ok -> PlanResult.Ok(AcceptedPlan(plan, compiled.value))
        is PlanResult.Refused -> compiled
    }
}
