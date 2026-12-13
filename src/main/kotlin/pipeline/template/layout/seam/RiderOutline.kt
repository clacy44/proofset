package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.Stroke
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.layout.CLEARANCE
import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import io.github.clacy44.creative.pipeline.template.seam.SeamBulgeKind
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import java.awt.BasicStroke
import java.awt.geom.Area as OutlineArea
import java.awt.geom.Path2D
import kotlin.math.max
import kotlin.math.min

/** How far an outline reaches from the seam into the photograph, as a share of the window's extent along the normal. */
internal const val OUTLINE_PHOTO_REACH = 0.15

/** How far an outline reaches from the seam into the ground, as a share of the window's extent along the normal. */
internal const val OUTLINE_GROUND_REACH = 0.12

/** The width of an outline's stroke, as a share of the artboard's short side. */
internal const val OUTLINE_STROKE = DEVICE_LINE_SHARE

/** The narrowest an outline's stroke is drawn, in pixels. */
internal const val OUTLINE_MIN_STROKE_PX = DEVICE_LINE_MIN_PX

/** An outline is not drawn when it is less than this many strokes across the seam. */
internal const val OUTLINE_MIN_ACROSS = 6

/** The share of its reach an outline keeps each time it is shortened to keep clear of a box. */
private const val KEEP_OFF_SHRINK = 0.75

/** How many times an outline's reach to one side is shortened to keep clear of a box before that side is given up. */
private const val KEEP_OFF_TRIES = 8

/** The width of an outline's stroke on [frame]: [OUTLINE_STROKE] of the short side, but at least [OUTLINE_MIN_STROKE_PX]. */
internal fun outlineStroke(frame: Frame): Double = max(OUTLINE_MIN_STROKE_PX, OUTLINE_STROKE * frame.u)

/**
 * An outline: on a straight seam a closed outline over the rider's span (on a diagonal or an arc seam one hairline that follows the seam, [seamHairline]), its two long sides true parallels of the seam ([SeamLine.offsetCurve]):
 * [OUTLINE_PHOTO_REACH] of the window's extent into the photograph and, on a diagonal or an arc seam, [OUTLINE_GROUND_REACH] into
 * the ground, over the wedge (less where the ground has less room, so that the line is not drawn on the artboard's border), and
 * never more across than the rider's span is long. On a straight seam it lies flush with the seam on the photograph's side, its
 * stroke wholly inside the window; on the others whatever lies beyond the window's edge, where the words stand, is clipped away
 * ([clippedToWindow]), so no part of it is drawn outside the window's rectangle. Stroked as a hairline, [outlineStroke] wide,
 * whatever [RiderSpec.thickness] says; no fill. Each long side of an arc is sampled in as many segments as [SeamLine.segments]
 * says but in at most [STRIP_ARC_POINTS] points. The stroke, grown by the clearance, never meets a box of [keepOff] (the
 * text, button, logo and badge, and the located product): a box on the ground's side shortens the reach to the ground, and one on
 * the photograph's side shortens the reach to the photograph and never the reach to the ground; an outline that cannot keep clear,
 * or is under [OUTLINE_MIN_ACROSS] strokes across, is not drawn.
 */
internal fun riderOutline(rider: RiderSpec, line: SeamLine, frame: Frame, keepOff: List<Box>): List<Layer.Shape> {
    val stroke = outlineStroke(frame)
    val span = spanOf(rider)
    val edge = line.edge
    val straight = line.spec.shape == SeamKind.STRAIGHT

    if (!straight)
        return seamHairline(rider, line, frame, keepOff)

    val room = when {
        edge.normal.x > 0 -> edge.start.x
        edge.normal.x < 0 -> frame.width - edge.start.x
        edge.normal.y > 0 -> edge.start.y
        else -> frame.height - edge.start.y
    }

    var photo = OUTLINE_PHOTO_REACH * edge.depth
    var ground = if (straight) 0.0 else max(0.0, min(OUTLINE_GROUND_REACH * edge.depth, room - stroke))
    val across = photo + ground
    val along = spanLength(rider, line)

    if (across > along) {
        photo *= along / across
        ground *= along / across
    }

    fun outline(toGround: Double, toPhoto: Double): List<Vec> {
        val larger = if (line.spec.bulge == SeamBulgeKind.IN) toPhoto else toGround
        val count = minOf(STRIP_ARC_POINTS, line.segments(span.from, span.to, larger) + 1)
        val lower = if (straight) stroke / 2 else -toGround
        val upper = max(toPhoto, lower)

        return clippedToWindow(
            line.offsetCurve(span.from, span.to, count, lower) + line.offsetCurve(span.from, span.to, count, upper).reversed(),
            edge,
            stroke / 2
        )
    }

    val onGround = keepOff.filter { ((Vec(it.x + it.width / 2, it.y + it.height / 2) - edge.start) dot edge.normal) < 0.0 }

    fun meets(toGround: Double, toPhoto: Double, boxes: List<Box>): Boolean =
        meetsAny(outline(toGround, toPhoto), stroke + 2 * CLEARANCE * frame.u, boxes)

    if (!straight) {
        ground = shortened(ground) { meets(it, photo, onGround) }

        if (meets(ground, photo, onGround))
            ground = 0.0
    }

    photo = shortened(photo) { meets(ground, it, keepOff) }

    if (photo + ground < OUTLINE_MIN_ACROSS * stroke || meets(ground, photo, keepOff))
        return emptyList()

    return polygonLayers(
        slot = "${rider.slot}-outline",
        name = "Rider ${rider.slot.removePrefix("rider-")} outline",
        points = outline(ground, photo),
        frame = frame,
        fill = null,
        stroke = Stroke(rider.color, stroke),
        opacity = rider.opacity
    )
}

/**
 * The outline on a diagonal or an arc seam: one hairline that follows the seam, [OUTLINE_PHOTO_REACH] of the window's extent into the
 * photograph from it and as long as the rider's span of the seam, cut at the window's edge, never a closed frame (a frame across a slanted seam
 * reads as a skewed box). It is drawn as a thin polygon, [outlineStroke] wide and filled, since a shape has no open path. Its reach is shortened
 * until it keeps clear of every box of [keepOff]; one that cannot is not drawn.
 */
private fun seamHairline(rider: RiderSpec, line: SeamLine, frame: Frame, keepOff: List<Box>): List<Layer.Shape> {
    val stroke = outlineStroke(frame)
    val span = spanOf(rider)
    val edge = line.edge
    var reach = OUTLINE_PHOTO_REACH * edge.depth

    fun hairline(at: Double): List<Vec> {
        val count = minOf(STRIP_ARC_POINTS, line.segments(span.from, span.to, at) + 1)

        return clippedToWindow(
            line.offsetCurve(span.from, span.to, count, at - stroke / 2) + line.offsetCurve(span.from, span.to, count, at + stroke / 2).reversed(),
            edge
        )
    }

    fun meets(at: Double): Boolean = meetsAny(hairline(at), 2 * CLEARANCE * frame.u, keepOff)

    reach = shortened(reach) { meets(it) }

    if (reach < OUTLINE_MIN_ACROSS * stroke || meets(reach))
        return emptyList()

    return polygonLayers(
        slot = "${rider.slot}-outline",
        name = "Rider ${rider.slot.removePrefix("rider-")} outline",
        points = hairline(reach),
        frame = frame,
        fill = Fill.Solid(rider.color),
        stroke = null,
        opacity = rider.opacity
    )
}

/** [start] multiplied by [KEEP_OFF_SHRINK] while [meets] holds, at most [KEEP_OFF_TRIES] times. */
private fun shortened(start: Double, meets: (Double) -> Boolean): Double {
    var value = start
    var tries = 0

    while (tries < KEEP_OFF_TRIES && meets(value)) {
        value *= KEEP_OFF_SHRINK
        tries++
    }

    return value
}

/** Whether the closed outline [points] stroked [width] wide shares any area with a box of [boxes]. */
private fun meetsAny(points: List<Vec>, width: Double, boxes: List<Box>): Boolean {
    if (boxes.isEmpty())
        return false

    val path = Path2D.Double()
    path.moveTo(points.first().x, points.first().y)

    for (point in points.drop(1))
        path.lineTo(point.x, point.y)

    path.closePath()

    val stroked = OutlineArea(BasicStroke(width.toFloat()).createStrokedShape(path))

    return boxes.any { stroked.intersects(it.x, it.y, it.width, it.height) }
}
