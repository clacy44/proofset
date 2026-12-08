package io.github.clacy44.creative.pipeline.template.plan

import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanOk
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanRefused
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
 * first step that has something to say. What a stored plan goes through when it is read back, and what an answer goes
 * through before it is proved.
 */
fun acceptPlan(text: String, id: String): PlanResult<AcceptedPlan> {
    val plan = when (val decoded = decodePlan(text)) {
        is PlanOk -> decoded.value
        is PlanRefused -> return decoded
    }
    val problems = checkPlan(plan)
    if (problems.isNotEmpty()) return PlanRefused(problems)
    return when (val compiled = compilePlan(plan, id)) {
        is PlanOk -> PlanOk(AcceptedPlan(plan, compiled.value))
        is PlanRefused -> compiled
    }
}
