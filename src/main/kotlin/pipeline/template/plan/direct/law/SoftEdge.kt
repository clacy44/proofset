package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_PANELS

/** The most cells a soft edge reaches into the photograph: the ground stays solid over the first half and fades out over the second. */
internal const val SOFT_EDGE_CELLS = 3

/** The fewest cells a soft edge has: one, of which the first half is solid and the second half fades (the grid has no half cell). */
internal const val SOFT_EDGE_LEAST = 1

/** The shapes of the fade panels: the ground's color solid at the named edge and clear at the opposite one. */
private val fadeShapes = setOf(PanelShape.FADE_FROM_TOP, PanelShape.FADE_FROM_BOTTOM, PanelShape.FADE_FROM_LEFT, PanelShape.FADE_FROM_RIGHT)

/** The fade of this layout's soft edge, [depth] cells deep, or null when the layout is not a photograph in a plain window at one end. */
private fun ShapeLayout.softEdgeOf(depth: Int): Panel? {
    val window = picture?.area ?: return null

    if (picture.mask != PictureMask.NONE || panels.size >= MAX_PANELS || panels.any { it.shape in fadeShapes })
        return null

    val sideways = window.h == GRID && window.w < GRID
    val upright = window.w == GRID && window.h < GRID

    val (shape, area) = when {
        sideways && window.x == 0 -> PanelShape.FADE_FROM_RIGHT to Area(window.w - depth, 0, depth, GRID)
        sideways && window.x + window.w == GRID -> PanelShape.FADE_FROM_LEFT to Area(window.x, 0, depth, GRID)
        upright && window.y == 0 -> PanelShape.FADE_FROM_BOTTOM to Area(0, window.h - depth, GRID, depth)
        upright && window.y + window.h == GRID -> PanelShape.FADE_FROM_TOP to Area(0, window.y, GRID, depth)
        else -> return null
    }

    return Panel(shape, area, background, MAX_OPACITY, true)
}

/**
 * The depths, deepest first, of the soft edge this layout can take: from half the window's extent at most [SOFT_EDGE_CELLS] cells down to
 * [SOFT_EDGE_LEAST], so that the photograph keeps as many cells clear beyond the fade as the fade takes. Empty when the layout is not a
 * photograph in a plain window of the artboard's whole height or width at one end (a full photograph over the artboard, a masked one, a
 * layout that already has a fade or the most panels the plan allows) or the window is too small.
 */
internal fun ShapeLayout.softDepths(): List<Int> {
    val window = picture?.area ?: return emptyList()
    val extent = if (window.h == GRID) window.w else window.h
    val deepest = minOf(extent / 2, SOFT_EDGE_CELLS)

    return (deepest downTo SOFT_EDGE_LEAST).filter { softEdgeOf(it) != null }
}

/**
 * This layout with the edge between its photograph's window and the ground soft: the photograph runs on to the window's edge and the
 * ground fades out over it, [depth] cells deep, solid at the window's edge, in place of the straight cut. The fade is a panel over the
 * picture only, so that it never crosses the words, which stand on the ground, and their contrast holds. The same layout when [depth]
 * is not one of [softDepths].
 */
internal fun ShapeLayout.withSoftEdge(depth: Int): ShapeLayout = softEdgeOf(depth)?.let { copy(panels = panels + it) } ?: this
