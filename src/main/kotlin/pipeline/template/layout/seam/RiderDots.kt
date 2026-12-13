package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.plan.compiler.RING_WIDTH
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.MarkFrame
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.MarkPart
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.onArtboard
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.partsOf
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.rules.DIAGONAL_DEGREES
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import kotlin.math.roundToInt

/** The side, in cells, of the square patch of the grid that a dots rider fills. */
private const val PATCH_CELLS = 3

/** How far the patch stands off the seam, as a share of the artboard's short side. */
private const val PATCH_GAP = 0.02

/**
 * Dots: the plan compiler's dots mark in a 3 by 3 cell patch of the grid next to the seam at the rider's position along
 * it, on the rider's side, kept on the artboard: a dot of the mark that would reach past the artboard (the mark is laid
 * out for areas that are not very wide) is left out, as the banners do.
 */
internal fun riderDots(rider: RiderSpec, line: SeamLine, frame: Frame): List<Layer.Shape> =
    markLayers(rider, dotParts(rider, line, frame), frame)

/** The dots [riderDots] draws, as the parts of the mark: each keeps its own box, which the laws measure against the words. */
internal fun dotParts(rider: RiderSpec, line: SeamLine, frame: Frame): List<MarkPart> {
    val cellWidth = frame.width / GRID
    val cellHeight = frame.height / GRID
    val sign = if (rider.side == RiderPlace.GROUND) -1.0 else 1.0
    val across = if (line.edge.normal.x != 0.0) PATCH_CELLS * cellWidth else PATCH_CELLS * cellHeight
    val center = line.point(rider.at) + line.edge.normal * (sign * (across / 2 + PATCH_GAP * frame.u))
    val area = Area(
        x = (center.x / cellWidth - PATCH_CELLS / 2.0).roundToInt().coerceIn(0, GRID - PATCH_CELLS),
        y = (center.y / cellHeight - PATCH_CELLS / 2.0).roundToInt().coerceIn(0, GRID - PATCH_CELLS),
        w = PATCH_CELLS,
        h = PATCH_CELLS
    )
    val frameOfCells = MarkFrame(area, frame.width / frame.height, RING_WIDTH, DIAGONAL_DEGREES)

    return partsOf(PanelShape.DOTS, frameOfCells).filter { it.reach.onArtboard() }
}
