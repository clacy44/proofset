package io.github.clacy44.creative.pipeline.template.product

import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.layout.LayoutBuilder
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.layout.seam.EdgeSide
import io.github.clacy44.creative.pipeline.template.layout.seam.SeamLine
import io.github.clacy44.creative.pipeline.template.layout.seam.seamLines
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MIN_MARGIN
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.gapsOf
import kotlin.math.max

/** How far the product of a loud style's cut-out may stand across the seam's edge onto the ground, as a share of the frame's short side. */
internal const val PRODUCT_BREAKOUT = 0.12

/** The seam lines of the layout this builder lays out (the layout's hero at this frame); empty when its window has no seam. */
internal fun LayoutBuilder.productSeamLines(): List<SeamLine> {
    val layout = template.layouts[layoutClassOf(template, format)] ?: return emptyList()

    return seamLines(layout.seam, layout.hero, frame)
}

/**
 * [window] grown by [reach] px beyond each inner edge [lines] lie on, toward the ground, so that the product may stand across the seam's edge by that
 * much. The room is cut to the artboard, so the frame never cuts the product; the words, the button, the logo and the badge stay obstacles, so the
 * product crosses only where the ground beside it is free.
 */
internal fun acrossSeam(window: Box, lines: List<SeamLine>, reach: Double): Box {
    var box = window

    for (line in lines)
        box = when (line.edge.side) {
            EdgeSide.LEFT -> Box(box.x - reach, box.y, box.width + reach, box.height)
            EdgeSide.RIGHT -> Box(box.x, box.y, box.width + reach, box.height)
            EdgeSide.TOP -> Box(box.x, box.y - reach, box.width, box.height + reach)
            EdgeSide.BOTTOM -> Box(box.x, box.y, box.width, box.height + reach)
        }

    return box
}

/**
 * The gap from the product at [box] to each inner edge of [window] that [lines] lie on, as a share of the window's width or height, negative where the
 * product stands past the edge (see [gapsOf]).
 */
internal fun seamGaps(box: Box, window: Box, artboard: Box, lines: List<SeamLine>): List<Double> {
    val sides = lines.map { it.edge.side.name.lowercase() }.toSet()

    return gapsOf(box, window, artboard, reach = null).filter { (side, _, _) -> side in sides }.map { (_, gap, _) -> gap }
}

/** The least a slid product stands across the seam's edge, as a share of the frame's short side (or [PICTURE_MIN_MARGIN] of the window, if that is more). */
internal const val CLEAR_OVERHANG = 0.04

/** The px a slid product is moved past the least overhang, so that it stands across by that much and not by a rounding short of it. */
private const val SLIDE_SLACK = 0.5

/** The gap in px from [box] to the inner edge of [window] on [side]; negative where the box stands past the edge. */
internal fun insideGap(side: EdgeSide, box: Box, window: Box): Double = when (side) {
    EdgeSide.LEFT -> box.x - window.x
    EdgeSide.RIGHT -> window.x + window.width - box.x - box.width
    EdgeSide.TOP -> box.y - window.y
    EdgeSide.BOTTOM -> window.y + window.height - box.y - box.height
}

/**
 * [box], the product, slid toward the ground along the axis that crosses the seam's edge on each of [sides] where it ends as a near-miss: neither clear of the
 * edge by [PICTURE_MIN_MARGIN] of the window's extent nor standing across it by the larger of that and [CLEAR_OVERHANG] of [short]. It is slid until it stands
 * across by that least, and taken only if it then lies inside [reach] and [free] says no line of words, button, logo, plate or badge is in its way. Null
 * when the slide does not pass, which leaves the product where the window alone puts it. A box that needs no slide is given back as it is.
 */
internal fun slideAcross(box: Box, window: Box, sides: List<EdgeSide>, reach: Box, short: Double, free: (Box) -> Boolean): Box? {
    var slid = box

    for (side in sides) {
        val sideways = side == EdgeSide.LEFT || side == EdgeSide.RIGHT
        val extent = if (sideways) window.width else window.height
        val inside = insideGap(side, slid, window)
        val least = max(PICTURE_MIN_MARGIN * extent, CLEAR_OVERHANG * short)

        if (inside >= PICTURE_MIN_MARGIN * extent || -inside >= least)
            continue

        val move = inside + least + SLIDE_SLACK
        slid = movedAcross(slid, side, move)
    }

    if (slid == box)
        return box

    return if (inside(slid, reach) && free(slid)) slid else null
}

/** How far a taken crossing is slid on, by steps, as shares of the frame's short side, the largest first; the least and the cap ([PRODUCT_BREAKOUT]) bound them. */
internal val crossingSteps = listOf(0.10, 0.08, 0.06, 0.04)

/**
 * [box], which stands across the seam's edge on some of [sides] (by the least or more), slid further across on each of them to the largest overhang that is free
 * among [crossingSteps] of [short] (never past the cap, never below the overhang it has or the least [CLEAR_OVERHANG]), under the conditions of [slideAcross]:
 * inside [reach], with [free] true for it, and its far side at least a third of its extent inside [window], so that it stands across the edge and does not leave
 * the photograph. A side it does not cross, or where no step is free, keeps the box as it is.
 */
internal fun standFurtherAcross(box: Box, window: Box, sides: List<EdgeSide>, reach: Box, short: Double, free: (Box) -> Boolean): Box {
    var placed = box

    for (side in sides) {
        val sideways = side == EdgeSide.LEFT || side == EdgeSide.RIGHT
        val extent = if (sideways) placed.width else placed.height
        val over = -insideGap(side, placed, window)

        if (over <= 0.0)
            continue

        val chosen = crossingSteps
            .map { it * short }
            .filter { it >= over && extent - it >= extent / 3 }
            .firstNotNullOfOrNull { step ->
                val moved = movedAcross(placed, side, step - over)

                moved.takeIf { inside(it, reach) && free(it) }
            }

        if (chosen != null)
            placed = chosen
    }

    return placed
}

/** [box] moved [by] px toward the ground past [side]. */
private fun movedAcross(box: Box, side: EdgeSide, by: Double): Box = when (side) {
    EdgeSide.LEFT -> box.copy(x = box.x - by)
    EdgeSide.RIGHT -> box.copy(x = box.x + by)
    EdgeSide.TOP -> box.copy(y = box.y - by)
    EdgeSide.BOTTOM -> box.copy(y = box.y + by)
}

/** Whether [box] lies inside [reach], to a rounding. */
private fun inside(box: Box, reach: Box): Boolean = box.x >= reach.x - SLIDE_SLACK / 1000 &&
    box.y >= reach.y - SLIDE_SLACK / 1000 &&
    box.x + box.width <= reach.x + reach.width + SLIDE_SLACK / 1000 &&
    box.y + box.height <= reach.y + reach.height + SLIDE_SLACK / 1000
