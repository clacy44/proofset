package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.model.Seam
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape

/** Whether the direction's seam is a diagonal: the photograph then takes one cell more (ClassGrid.kt). */
internal fun ArtDirection.isDiagonal(): Boolean = arrangement == Arrangement.SPLIT && seam?.shape == SeamShape.DIAGONAL

/**
 * The seam of a split as the plan writes it, or null when it writes none. A split with no seam of its own has a straight
 * edge, so a straight seam is written when [needed] (a rider that lies along the edge, or a disc that rides it) and
 * none otherwise. Only the words that matter to the shape are kept: a diagonal's lean and rise, an arc's bulge and depth,
 * so that two directions that differ only in a word that means nothing to the shape give the same plan.
 */
internal fun seamOf(direction: ArtDirection, needed: Boolean): Seam? {
    if (direction.arrangement != Arrangement.SPLIT)
        return null

    val written = direction.seam ?: return if (needed) Seam(SeamShape.STRAIGHT) else null

    return when (written.shape) {
        SeamShape.STRAIGHT -> Seam(SeamShape.STRAIGHT)
        SeamShape.DIAGONAL -> Seam(SeamShape.DIAGONAL, lean = written.lean, rise = written.rise)
        SeamShape.ARC -> Seam(SeamShape.ARC, bulge = written.bulge, depth = written.depth)
    }
}
