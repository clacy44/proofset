package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.point
import kotlin.math.max
import kotlin.math.sqrt

/** The edge of its own corner that a slid stroke runs along: the horizontal one (top or bottom) or the vertical one (left or right). */
internal enum class SlideEdge { ALONG_HORIZONTAL, ALONG_VERTICAL }

/** A slide of a stroke: along [edge], inward from its corner by [px] pixels. */
internal class Slide(val edge: SlideEdge, val px: Double)

/** How thick a stroke of paint is, as a share of its corner's reach, in the wide banner and the strip, whose marks keep the numbers they had. */
private const val STROKE_THICKNESS = 0.54

/** How far a stroke runs on past each edge of the artboard, as a share of its length from edge to edge. */
private const val STROKE_BLEED = 0.25

/** How far the long edges of a stroke wander from a straight line, as a share of its thickness, at the most. */
private const val STROKE_RAGGED = 0.16

/** The places along a stroke, from its start to its end, as shares of its whole length, where its edges are set. */
private val strokeStops = listOf(0.0, 0.25, 0.5, 0.75, 1.0)

/**
 * The free end of a slid stroke, the end that does not run off the artboard, in the outline the brush mark of the plan compiler gives its strokes
 * at theirs (brush, BrushMark.kt): each point is how far back from the end it lies, as a share of the stroke's whole length, and how far across,
 * as a share of the half thickness, from the outer long edge (positive) to the inner one: the edge narrows, the bristles part in a notch and the
 * end is ragged, as a dry brush leaves it.
 */
private val strokeTip = listOf(0.12 to 0.8, 0.0 to 0.35, 0.08 to 0.05, 0.0 to -0.25, 0.14 to -0.8)

/** The least a clipped stroke is across, in pixels: one smaller is not drawn. */
private const val STROKE_LEAST = 1.0

/**
 * A number from -1 to 1 that depends only on [seed] and [i]: the same ones every time, so that a stroke is the same
 * wherever and whenever it is drawn.
 */
internal fun wobble(seed: Int, i: Int): Double {
    var h = seed * 1_000_003 + i * 7919
    h = h xor (h ushr 13)
    h *= 1_274_126_177
    h = h xor (h ushr 16)

    return (h and 0xFFFF) / 65535.0 * 2 - 1
}

/**
 * The strokes of a swath at corners: one ragged stroke of paint at [primary] and one at the corner opposite it, each cutting
 * its corner on the diagonal, as long as the corner's reach ([cornerExtent] of [length], a share from 0 to 1) allows. A
 * stroke that has no part on the artboard is left out.
 */
internal fun swathStrokes(primary: FrameCorner, length: Double, frame: Frame): List<CornerPart> =
    listOf(primary, primary.opposite).mapNotNull { stroke(it, cornerExtent(length, frame), frame, STROKE_THICKNESS) }

/**
 * The strokes of a swath at corners as in [swathStrokes], each drawn with its longer side at least [least] pixels: a stroke whose ragged edges and the artboard's edges leave it
 * shorter than that is drawn longer by the shortfall, and one that still falls short after three tries is not drawn.
 */
internal fun swathStrokesReaching(primary: FrameCorner, least: Double, frame: Frame): List<CornerPart> =
    listOf(primary, primary.opposite).mapNotNull { corner ->
        var extent = least
        repeat(STROKE_TRIES) {
            val part = stroke(corner, extent, frame, STROKE_THICKNESS) ?: return@mapNotNull null
            val longer = max(part.box.width, part.box.height)

            if (longer >= least)
                return@mapNotNull part

            extent *= least / longer
        }

        null
    }

/** How many times a stroke is drawn longer to reach its least ([swathStrokesReaching]). */
private const val STROKE_TRIES = 3

/** The stroke of paint at [corner] reaching [extent] pixels along each edge, [thickness] of it thick: one stroke sized alone, slid along an edge by [slide] where one is given. */
internal fun swathStroke(corner: FrameCorner, extent: Double, frame: Frame, thickness: Double, slide: Slide? = null): CornerPart? =
    stroke(corner, extent, frame, thickness, slide)

/**
 * The stroke of paint at [corner]: a band at 45 degrees across the corner, [thickness] of [extent] thick and reaching
 * [extent] along each edge, whose two long edges are ragged and whose ends run on past the edges of the artboard; it is cut
 * to the artboard, so it bleeds off both edges; a slid stroke keeps one end on the artboard, and that end is the brush's end ([strokeTip]).
 * In the corner's own frame, p runs inward along the horizontal edge and q along the vertical one, and the band's middle runs from (0, middle) to
 * (middle, 0).
 */
private fun stroke(corner: FrameCorner, extent: Double, frame: Frame, thickness: Double, slide: Slide? = null): CornerPart? {
    val thick = thickness * extent
    val half = thick / 2
    val middle = extent - thick / sqrt(2.0)
    val run = middle * sqrt(2.0)
    val bleed = STROKE_BLEED * run
    val seed = corner.ordinal * 31 + 7

    fun at(s: Double, n: Double): Vec {
        // A slid stroke is the corner's own stroke translated inward along one of the corner's two edges: it bleeds off that edge as before and ends
        // inside the frame at its other end.
        val p = (s + n) / sqrt(2.0) + if (slide?.edge == SlideEdge.ALONG_HORIZONTAL) slide.px else 0.0
        val q = middle + (n - s) / sqrt(2.0) + if (slide?.edge == SlideEdge.ALONG_VERTICAL) slide.px else 0.0

        return Vec(if (corner.atRight) frame.width - p else p, if (corner.atBottom) frame.height - q else q)
    }

    val lengths = strokeStops.map { -bleed + it * (run + 2 * bleed) }
    val outer = lengths.mapIndexed { i, s -> at(s, half + STROKE_RAGGED * thick * wobble(seed, i)) }
    val inner = lengths.mapIndexed { i, s -> at(s, -half + STROKE_RAGGED * thick * wobble(seed, strokeStops.size + i)) }

    // The end of a slid stroke that stays on the artboard is the brush's end and not a straight cut: a slide along the horizontal edge frees
    // the stroke's start, one along the vertical edge its end.
    fun tip(end: Double, inward: Double): List<Vec> = strokeTip.map { (back, across) -> at(end + inward * back * (run + 2 * bleed), across * half) }

    val outline = when (slide?.takeIf { it.px > 0.0 }?.edge) {
        SlideEdge.ALONG_HORIZONTAL -> outer.drop(1) + inner.drop(1).reversed() + tip(lengths.first(), 1.0).reversed()
        SlideEdge.ALONG_VERTICAL -> outer.dropLast(1) + tip(lengths.last(), -1.0) + inner.dropLast(1).reversed()
        null -> outer + inner.reversed()
    }

    val points = clipToArtboard(outline, frame.width, frame.height)

    if (points.size < 3)
        return null

    val left = points.minOf { it.x }
    val top = points.minOf { it.y }
    val wide = points.maxOf { it.x } - left
    val high = points.maxOf { it.y } - top

    if (max(wide, high) < STROKE_LEAST || wide <= 0.0 || high <= 0.0)
        return null

    return CornerPart(
        corner = corner,
        box = Box(left, top, wide, high),
        shape = ShapeKind.POLYGON,
        points = points.map { point((it.x - left) / wide, (it.y - top) / high) }
    )
}

/** [points], a polygon, cut to the artboard of [width] by [height]. */
internal fun clipToArtboard(points: List<Vec>, width: Double, height: Double): List<Vec> {
    val left = clipAt(points, { it.x }, 0.0, true)
    val right = clipAt(left, { it.x }, width, false)
    val top = clipAt(right, { it.y }, 0.0, true)

    return clipAt(top, { it.y }, height, false)
}

/**
 * [points] cut by the line where [axis] is [limit], keeping the side where it is more ([keepMore]) or less: each edge that
 * crosses the line is cut at it.
 */
private fun clipAt(points: List<Vec>, axis: (Vec) -> Double, limit: Double, keepMore: Boolean): List<Vec> {
    if (points.isEmpty())
        return points

    fun inside(point: Vec): Boolean = if (keepMore) axis(point) >= limit else axis(point) <= limit

    fun cross(from: Vec, to: Vec): Vec {
        val t = (limit - axis(from)) / (axis(to) - axis(from))

        return from + (to - from) * t
    }

    return buildList {
        var previous = points.last()

        for (current in points) {
            if (inside(current) != inside(previous))
                add(cross(previous, current))

            if (inside(current))
                add(current)

            previous = current
        }
    }
}
