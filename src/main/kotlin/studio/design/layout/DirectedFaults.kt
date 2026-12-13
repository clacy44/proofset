package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.direct.rules.DirectionCell
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.cellPhrases

/** What a design that looks like another design of its request that has already passed is told it looks like. */
private const val LIKE_SIBLING = "another design of this request that has already passed"

/** What a design that looks like a design made earlier for the campaign is told it looks like. */
private const val LIKE_EARLIER = "a design already made for this campaign"

/**
 * The sentence that asks a direction to differ from the design it looks like: [sibling] is true for another design of the
 * request that has already passed, false for a design already made for the campaign. It names the axes the direction may
 * differ in and the values of this candidate's [cell], which is its assignment.
 */
internal fun directedLikeness(sibling: Boolean, cell: DirectionCell): String {
    val like = if (sibling) LIKE_SIBLING else LIKE_EARLIER
    val phrases = cellPhrases(cell).joinToString(", ") { it.phrase }

    return "direction: this design looks like $like; make it differ in at least two of skeleton, riders, ground, photograph position and type contrast, as this candidate's cell asks: $phrases."
}
