package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.template.seam.SeamBulgeKind
import io.github.clacy44.creative.pipeline.template.seam.SeamEnd
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import io.github.clacy44.creative.pipeline.template.seam.SeamSpec
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** The deepest a seam cuts into the photograph, as a share of the window's extent along the edge's normal. */
internal const val SEAM_MAX_CUT = 0.30

/** The most a chord of a sampled arc may lie from the arc, in pixels. */
internal const val ARC_CHORD_ERROR = 0.25

/** The fewest segments an arc is sampled in, however flat it is. */
internal const val ARC_MIN_SEGMENTS = 4

/** The most segments an arc is sampled in, however large the artboard: a sane bound, far above what any format needs. */
internal const val ARC_MAX_SEGMENTS = 96

/**
 * The number of segments an arc of [radius] pixels that sweeps [sweep] radians is sampled in, which is the only place a
 * count of samples is decided: the least number of equal angles whose chords lie at most [ARC_CHORD_ERROR] from the arc
 * (a chord of angle a lies r(1 - cos(a / 2)) from it), between [ARC_MIN_SEGMENTS] and [ARC_MAX_SEGMENTS].
 */
internal fun arcSegments(radius: Double, sweep: Double): Int {
    if (radius <= 0.0 || sweep <= 0.0)
        return ARC_MIN_SEGMENTS

    val each = 2 * acos((1 - ARC_CHORD_ERROR / radius).coerceIn(-1.0, 1.0))

    if (each <= 0.0)
        return ARC_MAX_SEGMENTS

    return ceil(sweep / each).toInt().coerceIn(ARC_MIN_SEGMENTS, ARC_MAX_SEGMENTS)
}

/**
 * The seam line P(t) of [spec] along [edge], t from 0 to 1: the edge itself for a straight seam, a straight cut that
 * starts on the edge at one end and reaches [reach] into the photograph at the other for a diagonal one, and a circular
 * arc through the edge's two ends and the point [reach] from its middle for an arc. [height] is how far P(t) lies from
 * the edge along the normal. [drawn], when given, is the reach the line is drawn with in place of the planned one
 * ([planned]), kept between 0 and the planned reach: a seam that yields to the product (SeamYield.kt) is the same
 * line with a smaller reach, and the same shape of cut or arc through the same ends.
 */
internal class SeamLine(
    val edge: SeamEdge,
    val spec: SeamSpec,
    drawn: Double? = null
) {

    /**
     * How far the plan's seam reaches into the photograph: the diagonal's cut, capped at [SEAM_MAX_CUT] of the window's
     * extent, or the arc's sagitta (its depth over the edge's length, capped the same way); 0 for a straight seam.
     */
    val planned: Double = when (spec.shape) {
        SeamKind.STRAIGHT -> 0.0
        SeamKind.DIAGONAL -> min(edge.length * tan(Math.toRadians(spec.lean)), SEAM_MAX_CUT * edge.depth)
        SeamKind.ARC -> min(spec.depth * edge.length, SEAM_MAX_CUT * edge.depth)
    }

    /** How far the seam is drawn to reach into the photograph: [planned], or [drawn] when it was given (never more). */
    val reach: Double = if (drawn == null) planned else drawn.coerceIn(0.0, planned)

    /**
     * The angle in degrees between a diagonal seam and the photograph's inner edge as drawn: the plan's own lean when
     * the line is drawn as planned, else the lean the drawn reach makes over the edge's length.
     */
    val lean: Double = if (drawn == null) spec.lean else Math.toDegrees(atan(reach / edge.length))

    /** The same line drawn with the reach [drawn]. */
    fun drawnAt(drawn: Double): SeamLine = SeamLine(edge, spec, drawn)

    /** The radius of the arc through the edge's ends and the point [reach] from its middle. */
    val radius: Double = if (reach > 0.0) (edge.length * edge.length / 4 + reach * reach) / (2 * reach) else 0.0

    /** How far P([t]) lies from the edge, along the normal into the photograph. */
    fun height(t: Double): Double = when {
        reach <= 0.0 -> 0.0
        spec.shape == SeamKind.DIAGONAL -> if (spec.rise == SeamEnd.START) reach * (1 - t) else reach * t
        else -> {
            val x = (t - 0.5) * edge.length
            val chord = sqrt((radius * radius - x * x).coerceAtLeast(0.0))

            if (spec.bulge == SeamBulgeKind.IN)
                chord - (radius - reach)
            else
                radius - chord
        }
    }

    /** The point P([t]) of the seam. */
    fun point(t: Double): Vec = edge.at(t) + edge.normal * height(t)

    /**
     * The unit normal of the seam at [t], pointing into the photograph: the edge's normal for a straight seam, the
     * perpendicular of the chord from P(0) to P(1) for a diagonal one, and the radius through P([t]) for an arc, away
     * from the circle's center when the arc bulges in (the center lies on the ground's side) and toward it when it
     * bulges out (the center lies on the photograph's side).
     */
    fun normalAt(t: Double): Vec {
        if (reach <= 0.0)
            return edge.normal

        if (spec.shape == SeamKind.DIAGONAL) {
            val chord = point(1.0) - point(0.0)
            val across = Vec(-chord.y, chord.x)
            val sign = if ((across dot edge.normal) < 0.0) -1.0 else 1.0

            return across * (sign / hypot(across.x, across.y))
        }

        val center = if (spec.bulge == SeamBulgeKind.IN) {
            edge.at(0.5) + edge.normal * (reach - radius)
        } else {
            edge.at(0.5) + edge.normal * radius
        }

        val radial = point(t) - center
        val sign = if ((radial dot edge.normal) < 0.0) -1.0 else 1.0

        return radial * (sign / hypot(radial.x, radial.y))
    }

    /** The angle, from the circle's axis through the arc's middle, at which an arc's P([t]) lies. */
    private fun angleAt(t: Double): Double = asin(((t - 0.5) * edge.length / radius).coerceIn(-1.0, 1.0))

    /**
     * The number of segments the seam from [from] to [to] is sampled in ([arcSegments] for an arc at the radius it has
     * once [grow] is added, 1 otherwise): a polyline of [segments] + 1 points keeps every chord within [ARC_CHORD_ERROR].
     */
    fun segments(from: Double, to: Double, grow: Double = 0.0): Int =
        if (spec.shape == SeamKind.ARC && reach > 0.0) arcSegments(radius + grow, abs(angleAt(to) - angleAt(from))) else 1

    /**
     * The positions [from] to [to] (inclusive) is sampled at in [count] points: the two ends when it is not an arc, and
     * for an arc points a equal angle apart as seen from its center, which is what keeps every chord equally close to it.
     */
    fun samples(from: Double, to: Double, count: Int): List<Double> {
        val steps = if (spec.shape == SeamKind.ARC) count - 1 else 1

        if (spec.shape != SeamKind.ARC || reach <= 0.0)
            return (0..steps).map { from + (to - from) * it / steps }

        val start = angleAt(from)
        val end = angleAt(to)

        return (0..steps).map {
            when (it) {
                0 -> from
                steps -> to
                else -> 0.5 + radius * sin(start + (end - start) * it / steps) / edge.length
            }
        }
    }

    /**
     * The seam from [from] to [to] as a polyline, moved [offset] along the normal: its two ends when it is straight, and
     * [count] points a equal angle apart ([samples]) when it is an arc; [segments] says how many an arc needs.
     */
    fun curve(from: Double, to: Double, count: Int, offset: Double = 0.0): List<Vec> =
        samples(from, to, count).map { point(it) + edge.normal * offset }

    /**
     * The seam from [from] to [to] as a polyline moved [offset] along its own normal ([normalAt], into the photograph
     * when positive), sampled as [curve] samples it: a true parallel of the seam, which for an arc is concentric with it
     * and for a diagonal is parallel to its chord.
     */
    fun offsetCurve(from: Double, to: Double, count: Int, offset: Double): List<Vec> =
        samples(from, to, count).map { point(it) + normalAt(it) * offset }
}
