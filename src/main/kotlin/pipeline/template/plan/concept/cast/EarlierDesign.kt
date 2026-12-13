package io.github.clacy44.creative.pipeline.template.plan.concept.cast

import io.github.clacy44.creative.pipeline.template.plan.concept.CandidateCell
import io.github.clacy44.creative.pipeline.template.plan.concept.splitSkeletons
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.DirectionCell
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.contrastOf
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.groundClassOf
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.positionOf
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.riderFamiliesOf
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.skeletonOf
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Role

/**
 * A design already made for the campaign, as the [cell] its stored art direction has. It has no name: the name of a stored
 * design is what a model wrote in an earlier job, and a model's text never reaches another prompt.
 */
class EarlierDesign(
    val cell: CandidateCell
)

/**
 * The earlier design that [plan] is, read from its stored art direction on the five axes (the riders of a split only, as
 * a cast assigns them); null for a plan with no art direction or one with no style. [lightRoles] are the roles whose color
 * in the brand kit is light.
 */
fun earlierDesignOf(plan: LayoutPlan, lightRoles: Set<Role>): EarlierDesign? {
    val direction = plan.direction ?: return null
    val style = direction.style ?: return null
    val skeleton = skeletonOf(direction)
    val cell = DirectionCell(
        skeleton = skeleton,
        riders = if (skeleton in splitSkeletons) riderFamiliesOf(direction) else null,
        ground = groundClassOf(direction, lightRoles),
        position = positionOf(direction),
        contrast = contrastOf(direction)
    )

    return EarlierDesign(CandidateCell(style, cell))
}
