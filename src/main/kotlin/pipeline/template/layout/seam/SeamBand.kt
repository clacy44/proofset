package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.seam.BAND_ON_PHOTO
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import io.github.clacy44.creative.pipeline.template.seam.SeamSpec
import kotlin.math.max
import kotlin.math.min

/**
 * The deepest the whole photograph-side band of a seam (the wedge, the riders that hide the picture, and the outline)
 * may reach into the photograph, as a share of the window's extent along the edge's normal. A rider that would pass it
 * is thinned and shortened until it fits and, when it cannot, is not drawn.
 */
internal const val SEAM_BAND_MAX = 0.45

/**
 * The opacity from which a ghost counts as lying over the photograph and the product: a product is never covered, at any
 * opacity, and a band that shows through at a quarter or more would tint it (the product's room is cut by the same share).
 */
internal const val RIDER_OBSTACLE_OPACITY = 0.25

/** How many points along the seam [bandDepth] samples the wedge's height at, the ends included. */
private const val BAND_SAMPLES = 17

/**
 * How far the photograph-side band of [line] reaches into the window, as a distance from the inner edge along the
 * normal, over the part of the seam from [from] to [to]: the wedge's greatest height there, or, for each of the [riders]
 * whose span meets that part, the wedge's greatest height over the part of the span inside it plus the rider's reach
 * ([riderReach]), whichever is the most. A diagonal's height is monotone and an arc's is unimodal, so sampling the ends
 * of a range and the arc's apex finds the greatest.
 */
internal fun bandDepth(line: SeamLine, riders: List<RiderSpec>, from: Double, to: Double, frame: Frame): Double {
    val ridden = riders.mapNotNull { riderDepth(it, line, from, to, frame) }

    return max(peakHeight(line, from, to), ridden.maxOrNull() ?: 0.0)
}

/**
 * How far [rider] and the wedge under it reach into the photograph over the part of the seam from [from] to [to]: the wedge's
 * greatest height over the part of the rider's span inside it plus the rider's reach ([riderReach]); null when the span does
 * not meet that part.
 */
internal fun riderDepth(rider: RiderSpec, line: SeamLine, from: Double, to: Double, frame: Frame): Double? {
    val span = spanOf(rider)
    val near = max(from, span.from)
    val far = min(to, span.to)

    return if (near <= far) peakHeight(line, near, far) + riderReach(rider, line, frame) else null
}

/** The greatest height of [line] between [from] and [to], found at [BAND_SAMPLES] points and the apex of an arc. */
private fun peakHeight(line: SeamLine, from: Double, to: Double): Double {
    val points = (0 until BAND_SAMPLES).map { from + (to - from) * it / (BAND_SAMPLES - 1) } + listOfNotNull(0.5.takeIf { it in from..to })

    return points.maxOf { line.height(it) }
}

/**
 * How far [rider] reaches into the photograph from the seam: a band on the photograph's side by the share of its thickness
 * that lies on the photograph ([BAND_ON_PHOTO], the rest lies on the ground; the whole of it on a straight seam, where a band lies
 * flush with the seam on whichever side the plan wrote), a ghost on that side as far as its far edge
 * ([bandEdges]), and an outline by its reach into the photograph and half its stroke.
 * A band and a ghost count their whole reach at every opacity the laws allow, and so does an echo on the photograph's side
 * ([echoReach]), so that the yield to the product and the band's cap decide whether it is drawn. On a diagonal or an arc seam a
 * rider on the ground side reaches nothing (what lies on the ground is clipped at the window's edge), and so do dots and a swath
 * (dots and a swath are taken out where they meet the product).
 */
internal fun riderReach(rider: RiderSpec, line: SeamLine, frame: Frame): Double {
    val straight = line.spec.shape == SeamKind.STRAIGHT
    val onPhoto = rider.side == RiderPlace.PHOTO
    val flush = onPhoto || (straight && rider.side != RiderPlace.CORNER)
    val share = if (straight) 1.0 else BAND_ON_PHOTO

    return when (rider.kind) {
        RiderShape.BAND -> if (flush) share * frame.length(rider.thickness) else 0.0
        RiderShape.GHOST -> if (flush) bandEdges(rider, frame.length(rider.thickness), line, frame).second else 0.0
        RiderShape.OUTLINE -> OUTLINE_PHOTO_REACH * line.edge.depth + outlineStroke(frame) / 2
        RiderShape.ECHO -> if (onPhoto) echoReach(frame) else 0.0
        RiderShape.SWATH, RiderShape.DOTS -> 0.0
    }
}

/**
 * The riders of [seam] that are drawn on [line], in plan order: those that span at least [RIDER_MIN_SPAN_PX] of the
 * seam (the corner marks are not on it and are left to [placeCornerMarks]), less, while the band's depth over the whole
 * seam is more than [SEAM_BAND_MAX] of the window's extent, the rider that reaches the farthest into the photograph, which is
 * first drawn one weight thinner, then two, then shorter along the seam (RiderThinning.kt) and only then taken out, one at a
 * time. The wedge is never removed.
 */
internal fun drawnRiders(seam: SeamSpec, line: SeamLine, frame: Frame): List<RiderSpec> {
    val kept = RiderThinning(seam.riders.filter { it.side != RiderPlace.CORNER && spanLength(it, line) >= RIDER_MIN_SPAN_PX }, line, frame)
    val cap = SEAM_BAND_MAX * line.edge.depth

    while (bandDepth(line, kept.riders, 0.0, 1.0, frame) > cap) {
        val deepest = kept.deepest(0.0, 1.0) ?: break

        if (!kept.thin(deepest, null))
            kept.remove(deepest)
    }

    return kept.riders
}
