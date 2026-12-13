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
import io.github.clacy44.creative.pipeline.template.plan.rules.ANGLE_CHOICES
import io.github.clacy44.creative.pipeline.template.plan.rules.DIAGONAL_DEGREES
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** How wide a swath is along the edge, as a share of the short side. */
private const val SWATH_WIDTH = 0.35

/** How long a swath is across the edge, as a share of the artboard's extent that way. */
private const val SWATH_LENGTH = 0.6

/** How far a swath's center lies from the edge, on its own side, as a share of its length. */
private const val SWATH_SHIFT = 0.25

/** The place along the seam, as a share, from which on a swath on the photograph's side lies at the end of the seam. */
private const val SWATH_END_FROM = 0.5

/**
 * The strokes of a swath across the seam: where each lies along the edge (0 the start, 1 the end) and on which side of it
 * (1 the photograph, -1 the ground).
 */
private val acrossStrokes = listOf(0.0 to 1.0, 1.0 to -1.0)

/** What rounding forgives when a box is turned into whole cells. */
private const val CELL_EDGE = 1e-6

/**
 * The angle, in degrees to the horizontal, a swath leans at: the seam's lean turned to the horizontal for the edge it
 * lies on (an upright layout's edge is level, so the lean itself; a side edge is upright, so 90 less the lean), snapped
 * to the nearest of the plan's choices; the default angle when the seam is not diagonal.
 */
internal fun swathAngle(line: SeamLine): Int {
    if (line.spec.shape != SeamKind.DIAGONAL)
        return DIAGONAL_DEGREES

    val degrees = if (line.edge.normal.y != 0.0) line.lean else 90 - line.lean

    return ANGLE_CHOICES.minBy { abs(it - degrees) }
}

/**
 * A swath: two ragged brush strokes from the plan compiler's brush mark, one at each end of the inner edge, on opposite
 * sides of it, each as wide as [SWATH_WIDTH] of the short side and as long as [SWATH_LENGTH] of the artboard across the
 * edge, leaning at [swathAngle]. Each crosses the edge and lies on the artboard, so no stub is left. A swath on the
 * photograph's side draws only the stroke that lies there, at the start of the seam or, from its middle on, at its end.
 */
internal fun riderSwath(rider: RiderSpec, line: SeamLine, frame: Frame): List<Layer.Shape> =
    markLayers(rider, swathParts(rider, line, frame).filterNotNull(), frame)

/**
 * The part each stroke of [riderSwath] draws: of a swath across the seam the first stroke lies on the photograph's side at
 * the start of the seam and the second on the ground's side at its end; of a swath on the photograph's side the one stroke
 * lies there, at the end of the seam where [RiderSpec.at] is its half or more, else at its start. Null where a stroke has
 * no part on the artboard. The laws measure the ground's stroke against the words, and a lone stroke on the photograph
 * against the words and the product.
 */
internal fun swathParts(rider: RiderSpec, line: SeamLine, frame: Frame): List<MarkPart?> {
    val edge = line.edge
    val upright = edge.normal.x != 0.0
    val long = SWATH_LENGTH * if (upright) frame.width else frame.height
    val wide = SWATH_WIDTH * frame.u
    val cellWidth = frame.width / GRID
    val cellHeight = frame.height / GRID
    val boxWidth = if (upright) long else wide
    val boxHeight = if (upright) wide else long

    val strokes = if (rider.side == RiderPlace.PHOTO) listOf((if (rider.at >= SWATH_END_FROM) 1.0 else 0.0) to 1.0) else acrossStrokes

    return strokes.map { (t, side) ->
        val center = edge.at(t) + edge.direction * (wide / 2 * (1 - 2 * t)) + edge.normal * (side * SWATH_SHIFT * long)
        val left = (center.x - boxWidth / 2).coerceIn(0.0, frame.width - boxWidth)
        val top = (center.y - boxHeight / 2).coerceIn(0.0, frame.height - boxHeight)
        val x = floor(left / cellWidth + CELL_EDGE).toInt().coerceIn(0, GRID - 1)
        val y = floor(top / cellHeight + CELL_EDGE).toInt().coerceIn(0, GRID - 1)
        val area = Area(
            x = x,
            y = y,
            w = (ceil((left + boxWidth) / cellWidth - CELL_EDGE).toInt() - x).coerceIn(1, GRID - x),
            h = (ceil((top + boxHeight) / cellHeight - CELL_EDGE).toInt() - y).coerceIn(1, GRID - y)
        )

        partsOf(PanelShape.BRUSH, MarkFrame(area, frame.width / frame.height, RING_WIDTH, swathAngle(line)))
            .firstOrNull { it.reach.onArtboard() }
    }
}
