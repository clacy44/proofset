package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.layout.Frame

/** The rows of the fan of dots: one dot in the corner, two in the next row, and so on, fifteen in all. */
private const val FAN_ROWS = 5

/** The radius of the largest dot, in the corner, as a share of the distance between the dots' centers. */
private const val FAN_DOT = 0.42

/** How much smaller each row's dots are than the row before's, as a share of the largest dot's radius. */
private const val FAN_FADE = 0.14

/**
 * The dot texture fanning out of [corner]: [FAN_ROWS] rows of dots on a square lattice, the dot at the corner itself
 * centered on it, so that the dots on the artboard's edges bleed off them, each row's dots a little smaller than the row
 * before's, so that the texture thins out into the frame. The fan reaches [cornerExtent] of [length], a share from 0 to 1, along each edge.
 */
internal fun dotsFan(corner: FrameCorner, length: Double, frame: Frame): List<CornerPart> = dotsFanAt(corner, cornerExtent(length, frame), frame)

/** The fan of dots at [corner] that reaches [extent] pixels along each edge: [dotsFan] with the reach given, not read from a length. */
internal fun dotsFanAt(corner: FrameCorner, extent: Double, frame: Frame): List<CornerPart> {
    val last = FAN_ROWS - 1
    val pitch = extent / (last + FAN_DOT * (1 - FAN_FADE * last))

    return (0 until FAN_ROWS).flatMap { row ->
        (0..row).map { i ->
            val p = i * pitch
            val q = (row - i) * pitch
            val radius = FAN_DOT * pitch * (1 - FAN_FADE * row)
            val x = if (corner.atRight) frame.width - p else p
            val y = if (corner.atBottom) frame.height - q else q

            CornerPart(
                corner = corner,
                box = Box(x - radius, y - radius, 2 * radius, 2 * radius),
                shape = ShapeKind.ELLIPSE,
                points = emptyList()
            )
        }
    }
}
