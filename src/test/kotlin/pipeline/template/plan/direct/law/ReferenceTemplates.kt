package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.ReferenceDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.UprightSide
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import kotlin.test.assertIs

/**
 * The directed template the laws draw for [reference], as the studio compiles it after the mend and before any fit: the family
 * of the diagonal, and with the photograph at the bottom of a tall class when [photoAtBottom] is set.
 */
internal fun referenceTemplate(reference: ReferenceDirection, photoAtBottom: Boolean = false): Template {
    val answer = reference.answer
    val written = answer.direction
    val direction = if (photoAtBottom) written.copy(photo = written.photo.copy(upright = UprightSide.BOTTOM)) else written
    val plan = mendPlan(expandDirection(direction, DirectionCampaign(answer.name, answer.idea, PlanType.DIAGONAL)).plan).plan

    return assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "law-${reference.file}"), reference.file).value
}
