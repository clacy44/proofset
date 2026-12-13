package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.seam.BAND_ON_GROUND
import io.github.clacy44.creative.pipeline.template.seam.BAND_ON_PHOTO
import io.github.clacy44.creative.pipeline.template.seam.GHOST_BAND_SHARE
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import io.github.clacy44.creative.pipeline.template.seam.SeamKind

/**
 * The gap between a band and its ghost, as a share of the artboard's short side; it is never between 0 and the sliver
 * limit (proof/Slivers.kt, 4.5 percent of the short side), so a ghost cannot make a sliver.
 */
internal const val GHOST_GAP = 0.06

/**
 * A band: the strip of [RiderSpec.thickness] along the normal of the seam. On a straight seam it lies flush with the seam,
 * wholly on the photograph's side and at its full thickness, whichever side the plan wrote (an opaque band looks the same on
 * either side of the seam, and the ground keeps its room for the words). On a diagonal or an arc seam it lies across the seam,
 * [BAND_ON_GROUND] of it on the ground side and the rest on the photograph's, over the wedge. A ghost is a narrower band,
 * [GHOST_BAND_SHARE] of the band's thickness, that stands a further [GHOST_GAP] of the short side beyond the strip a band lies
 * in, on the photograph's side. Whatever lies on the ground side of the picture window's inner edge, where the words stand, is
 * clipped away ([clippedToWindow]): no part of a band or a ghost is drawn outside the window's rectangle. Drawn at the rider's
 * opacity.
 */
internal fun riderBand(rider: RiderSpec, line: SeamLine, frame: Frame): List<Layer.Shape> {
    val thickness = frame.length(rider.thickness)
    val kind = rider.kind.name.lowercase()
    val (near, far) = bandEdges(rider, thickness, line, frame)

    return polygonLayers(
        slot = "${rider.slot}-$kind",
        name = "Rider ${rider.slot.removePrefix("rider-")} $kind",
        points = clippedToWindow(strip(line, spanOf(rider), near, far, endShear(line)), line.edge),
        frame = frame,
        fill = Fill.Solid(rider.color),
        stroke = null,
        opacity = rider.opacity
    )
}

/**
 * [points] with every point that lies beyond [edge], the picture window's inner edge, on the ground side (where the words stand),
 * or nearer to it than [inset], moved onto that line along its normal: the polygon then stays within the window's rectangle on that side, and a polygon wholly
 * beyond the edge is flat, which [polygonLayers] leaves out.
 */
internal fun clippedToWindow(points: List<Vec>, edge: SeamEdge, inset: Double = 0.0): List<Vec> = points.map { point ->
    val height = (point - edge.start) dot edge.normal

    if (height < inset) point - edge.normal * (height - inset) else point
}

/**
 * The two distances from the seam, along its normal (into the photograph when positive), between which the band or the ghost
 * [rider] of [thickness] lies on [line]. On a straight seam a band lies from the seam to its thickness on the photograph's side and
 * its ghost beyond it, whichever side the plan wrote. On a diagonal or an arc seam a band on the photograph's side or across the
 * seam lies from [BAND_ON_GROUND] of its thickness on the ground to the rest on the photograph, its ghost beyond it on the
 * photograph's side; on the ground's side a band lies wholly on the ground and its ghost beyond it (both are clipped at the window's
 * edge, [clippedToWindow]).
 */
internal fun bandEdges(rider: RiderSpec, thickness: Double, line: SeamLine, frame: Frame): Pair<Double, Double> {
    val ghost = rider.kind == RiderShape.GHOST
    val lead = if (ghost) thickness / GHOST_BAND_SHARE else thickness
    val gap = GHOST_GAP * frame.u

    return when {
        line.spec.shape == SeamKind.STRAIGHT && ghost -> lead + gap to lead + gap + thickness
        line.spec.shape == SeamKind.STRAIGHT -> 0.0 to thickness
        rider.side == RiderPlace.GROUND && ghost -> -(lead + gap + thickness) to -(lead + gap)
        rider.side == RiderPlace.GROUND -> -thickness to 0.0
        ghost -> BAND_ON_PHOTO * lead + gap to BAND_ON_PHOTO * lead + gap + thickness
        else -> -BAND_ON_GROUND * thickness to BAND_ON_PHOTO * thickness
    }
}

/**
 * How far the end of a band that stops short of the seam's end leans, as the tangent of the angle [swathAngle] gives (the seam's
 * lean, or the diagonal's where the seam is not diagonal: one angle for every device), in the sense in which the seam rises, so
 * that the end of a short band is a slant of the seam's angle and the band is a parallelogram. An arc's band ends square, normal to
 * the arc, as its sampled curve is held to a quarter pixel.
 */
private fun endShear(line: SeamLine): Double =
    if (line.spec.shape == SeamKind.ARC) 0.0 else Math.tan(Math.toRadians(swathAngle(line).toDouble())) * if (line.height(1.0) < line.height(0.0)) -1.0 else 1.0
