package io.github.clacy44.creative.studio.design.library

import io.github.clacy44.creative.pipeline.template.plan.concept.cast.earlierDesignOf
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.cellPhrases
import io.github.clacy44.creative.studio.design.model.LayoutSystemView

/**
 * The system of [plan] in the words the layoutsCast event uses for a cast place: its style and the phrase of each axis its
 * art direction has, read with [lightRoles] as the roles whose color in the brand kit is light. Null for a plan that
 * carries no art direction, or one with no style.
 */
internal fun systemViewOf(plan: LayoutPlan, lightRoles: Set<Role>): LayoutSystemView? {
    val design = earlierDesignOf(plan, lightRoles) ?: return null

    return LayoutSystemView(design.cell.style.directionWord(), cellPhrases(design.cell.cell).associate { it.axis to it.phrase })
}
