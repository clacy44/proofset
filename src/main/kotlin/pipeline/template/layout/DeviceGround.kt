package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.ColorRef
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.GroundColors
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.GroundUnder
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.mix
import java.awt.geom.Area as OutlineArea
import kotlin.math.ceil
import kotlin.math.max

/** The most cells along the longer side of a line whose ground is read cell by cell ([underPart]). */
private const val PART_CELLS = 64.0

/** The least side of such a cell, in pixels. */
private const val PART_LEAST_CELL = 2.0

/** How many times a cell that shows a photograph is cut into quarters. */
private const val PART_REFINE = 4

/**
 * The colors that lie under a box among the layers as they stand, worked out the way the proof works them out (no pixel is drawn): the document is the
 * layers alone, as the wash reads them. The layers must not change while the result is in use, since each layer's coat is read once.
 */
internal fun LayoutBuilder.groundColors(): GroundColors {
    val insets = Insets(top = 0.0, right = 0.0, bottom = 0.0, left = 0.0)
    val artboard = Artboard(width = format.width, height = format.height, background = null, safeArea = insets)

    return GroundColors(CreativeDocument(artboard = artboard, layers = layers.toList(), origin = null), tokens)
}

/**
 * The least contrast ratio of [color] at [opacity] against any color that can lie under [box] among the layers before the one at [index] ([ground]), or null when
 * that cannot be told: a photograph whose pixels the build does not know shows through under the box, or nothing is drawn there.
 */
internal fun LayoutBuilder.contrastOn(ground: GroundColors, color: ColorRef, opacity: Double, index: Int, box: Box): Double? =
    contrastOver(ground.under(index, box), color, opacity)

/** The least contrast ratio of [color] at [opacity] against the colors of [under], or null when a photograph of unknown colors shows through or nothing is drawn there. */
internal fun LayoutBuilder.contrastOver(under: GroundUnder, color: ColorRef, opacity: Double): Double? {
    if (under.photograph || under.colors.isEmpty())
        return null

    val paint = resolveColor(color, tokens)
    val shown = opacity * paint.alpha / 255.0

    return under.colors.minOf { contrastRatio(mix(paint, shown, it.color), it.color) }
}

/**
 * What lies under the shape of [layer] itself among the layers before the one at [index]: for a polygon, under the cells of a grid of at most [PART_CELLS] along its longer
 * side that the polygon meets, so that a long thin line on a curve is not read under the whole of its box. A cell under which a photograph shows through and that the layers cover
 * only in part is cut into quarters, down to [PART_REFINE] times, and the quarters the polygon does not meet are not read: a line that runs along the edge of a photograph and
 * lies, in its own width, wholly on what covers the photograph there is not said to lie on it. Any other shape is read under its box. The reading stops at the first cell or
 * quarter that shows a photograph: the result then says so and carries no colors, since the colors of a part on a photograph say nothing about it.
 */
internal fun GroundColors.underPart(index: Int, layer: Layer.Shape): GroundUnder {
    val whole = Box(layer.x, layer.y, layer.width, layer.height)

    if (!isGridded(layer, whole))
        return if (showsPhotograph(index, whole)) onPhotograph() else under(index, whole)

    val leaves = settledLeaves(index, layer, whole) ?: return onPhotograph()

    return GroundUnder(leaves.flatMap { under(index, it).colors }.distinctBy { it.color.rgb }, emptyList(), false)
}

/** Whether a photograph shows through under the part of [layer] that [underPart] reads, worked out without building any color. */
internal fun GroundColors.partOnPhotograph(index: Int, layer: Layer.Shape): Boolean {
    val whole = Box(layer.x, layer.y, layer.width, layer.height)

    return if (isGridded(layer, whole)) settledLeaves(index, layer, whole) == null else showsPhotograph(index, whole)
}

/** What lies under a part on a photograph: the colors are left out, since no reader of such a result looks at them. */
private fun onPhotograph(): GroundUnder = GroundUnder(emptyList(), emptyList(), true)

/** The least side of a cell of the grid of a part with the box [whole]. */
private fun cellSide(whole: Box): Double = max(max(whole.width, whole.height) / PART_CELLS, PART_LEAST_CELL)

/** Whether the part of [layer] with the box [whole] is read cell by cell: a polygon whose longer side is more than two cells. */
private fun isGridded(layer: Layer.Shape, whole: Box): Boolean = layer.shape == ShapeKind.POLYGON && max(whole.width, whole.height) > 2 * cellSide(whole)

/**
 * The cells and quarters under which the polygon [layer] with the box [whole] is read, in reading order, or null at the first of them that shows a photograph. A cell that the
 * polygon meets and that shows no photograph is one of them; one that shows a photograph is cut into the quarters the polygon meets, at most [PART_REFINE] times, and at the
 * last cut it ends the walk.
 */
private fun GroundColors.settledLeaves(index: Int, layer: Layer.Shape, whole: Box): List<Box>? {
    val step = cellSide(whole)
    val area = OutlineArea(shapePath(layer.shape, whole, layer.cornerRadius, layer.points))
    val leaves = mutableListOf<Box>()

    for (row in 0 until ceil(whole.height / step).toInt()) {
        for (column in 0 until ceil(whole.width / step).toInt()) {
            val cell = Box(whole.x + column * step, whole.y + row * step, step, step)

            if (area.intersects(cell.x, cell.y, cell.width, cell.height) && !settled(index, cell, area, PART_REFINE, leaves))
                return null
        }
    }

    return leaves
}

/**
 * Adds to [leaves] the cells under which [cell] is read, down to [depth] more cuts into quarters that [area] meets, and stops at the first that shows a photograph: false then,
 * and true when none does.
 */
private fun GroundColors.settled(index: Int, cell: Box, area: OutlineArea, depth: Int, leaves: MutableList<Box>): Boolean {
    if (!showsPhotograph(index, cell)) {
        leaves += cell

        return true
    }

    if (depth == 0)
        return false

    val half = Box(cell.x, cell.y, cell.width / 2, cell.height / 2)
    val quarters = listOf(
        half,
        half.copy(x = half.x + half.width),
        half.copy(y = half.y + half.height),
        half.copy(x = half.x + half.width, y = half.y + half.height)
    )

    return quarters.filter { area.intersects(it.x, it.y, it.width, it.height) }.all { settled(index, it, area, depth - 1, leaves) }
}
