package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Point
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.template.layout.Frame
import java.awt.Shape
import java.awt.geom.Rectangle2D
import kotlin.math.max
import java.awt.geom.Area as OutlineArea

/**
 * How far a corner mark of the full size reaches from its corner along each edge of the artboard, as a share of the short
 * side. The paint in reference 3 lies in the corners as large strokes and fans of dots; at this size a mark is a large part of
 * a corner without taking the middle third of the frame, where the product stands.
 */
internal const val CORNER_NOMINAL = 0.34

/**
 * The least a corner mark reaches along each edge, as a share of the short side. Under it the mark stops reading as paint or
 * as a texture and is a speck; at the sizes whose words, logo and badge leave only a margin in a corner it is also all the
 * corner has (the legal line of a portrait stands 0.06 of the short side from the bottom and 0.08 from each side).
 */
internal const val CORNER_MINIMUM = 0.10

/**
 * How far a corner mark reaches along each edge at [frame]: [length], a share from 0 to 1 of [CORNER_NOMINAL], but at
 * least [CORNER_MINIMUM].
 */
internal fun cornerExtent(length: Double, frame: Frame): Double = frame.u * max(CORNER_MINIMUM, CORNER_NOMINAL * length)

/** How many times [CornerPart.gapTo] halves the range it searches. */
private const val GAP_STEPS = 12

/**
 * One shape of a corner mark as it is drawn: the [corner] it belongs to, its [box] on the artboard (a dot at the corner
 * reaches past the artboard's edge, the picture being cut to the artboard), its [shape] and its [points] when a polygon,
 * as shares of the box. The laws measure the outline, not the box, against the words.
 */
internal class CornerPart(
    val corner: FrameCorner,
    val box: Box,
    val shape: ShapeKind,
    val points: List<Point>
) {

    /** The outline of this part as it is drawn. */
    fun outline(): Shape = shapePath(shape, box, 0.0, points)

    /**
     * How far the outline of this part lies from [other], found to within a fraction of a pixel by the least margin at which [meets] says it meets it:
     * 0 where it does, [limit] where it keeps off by more.
     */
    fun gapTo(other: Box, limit: Double): Double {
        if (meets(other, 0.0))
            return 0.0

        if (!meets(other, limit))
            return limit

        var near = 0.0
        var far = limit

        repeat(GAP_STEPS) {
            val middle = (near + far) / 2

            if (meets(other, middle))
                far = middle
            else
                near = middle
        }

        return far
    }

    /** Whether the outline shares any area with [other] grown by [margin] on every side. */
    fun meets(other: Box, margin: Double = 0.0): Boolean {
        val reach = Rectangle2D.Double(other.x - margin, other.y - margin, other.width + 2 * margin, other.height + 2 * margin)
        val outline = outline()

        if (!outline.bounds2D.intersects(reach))
            return false

        val shared = OutlineArea(outline)
        shared.intersect(OutlineArea(reach))

        return !shared.isEmpty
    }
}
