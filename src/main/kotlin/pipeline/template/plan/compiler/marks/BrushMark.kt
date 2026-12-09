package io.github.clacy44.creative.pipeline.template.plan.compiler.marks

import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.point
import io.github.clacy44.creative.pipeline.template.plan.rules.DIAGONAL_DEGREES
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The strokes of a brush, and how far one stroke lies from the next as a multiple of a stroke's thickness (a little
 * more than 1: the strokes do not touch).
 */
private const val BRUSH_STROKES = 3
private const val BRUSH_PITCH = 1.12

/**
 * Where each stroke of a brush starts along the bundle and how long it is, as shares of the bundle's length: the first
 * is the longest, the others stand back from it.
 */
private val brushStarts = listOf(0.0, 0.06, 0.02)
private val brushLengths = listOf(0.96, 0.88, 0.76)

/** How much of the area's short side the width of the whole bundle of strokes takes. */
private const val BRUSH_BUNDLE = 0.6

/**
 * One stroke's outline in its own frame, along the stroke from 0 to 1 and across it from -1 to 1 (the stroke's edge
 * when the brush is full): the upper edge from the start to the end, a notch where the bristles part, and the lower
 * edge back to the start. Fifteen points, one under the limit of a polygon (16).
 */
private val brushOutline: List<Pair<Double, Double>> = listOf(
    0.0 to -0.55, 0.12 to -0.95, 0.3 to -1.0, 0.5 to -0.9, 0.7 to -1.0, 0.88 to -0.8, 1.0 to -0.35,
    0.92 to -0.05, 1.0 to 0.25,
    0.86 to 0.8, 0.66 to 1.0, 0.46 to 0.85, 0.26 to 1.0, 0.1 to 0.8, 0.0 to 0.5
)

/**
 * How far the points of a stroke move from [brushOutline], along it and across it, at most, as shares of the stroke's
 * length and of its half thickness.
 */
private const val BRUSH_JITTER_ALONG = 0.025
private const val BRUSH_JITTER_ACROSS = 0.14

/**
 * A number from -1 to 1 that depends only on [seed] and [i]: the same ones every time, so that a brush is the same
 * wherever and whenever it is drawn.
 */
private fun wobble(seed: Int, i: Int): Double {
    var h = seed * 1_000_003 + i * 7919
    h = h xor (h ushr 13)
    h *= 1_274_126_177
    h = h xor (h ushr 16)

    return (h and 0xFFFF) / 65535.0 * 2 - 1
}

/**
 * Two or three ragged strokes, side by side and a little apart, that rise from left to right at the design's angle, as
 * a dry brush leaves them: the bundle is centered in the area and as long as the area and the angle allow, about half
 * the area's short side wide. Each stroke is one polygon in its own box, so that the studio keeps the strokes that keep
 * off the words and leaves out the others; their edges and ends differ by the area's own numbers and by nothing that
 * changes between runs.
 */
internal fun brush(frame: MarkFrame): List<MarkPart> {
    val angle = Math.toRadians(DIAGONAL_DEGREES.toDouble())
    val run = cos(angle)
    val rise = sin(angle)
    val bundle = frame.short * BRUSH_BUNDLE
    val length = min((frame.width - bundle * rise) / run, (frame.height - bundle * run) / rise).coerceAtLeast(0.2)
    val thickness = bundle / (1 + (BRUSH_STROKES - 1) * BRUSH_PITCH)
    val seed = frame.area.x * 131 + frame.area.y * 31 + frame.area.w * 7 + frame.area.h

    val strokes = (0 until BRUSH_STROKES).map { k ->
        val start = length * (brushStarts[k] + 0.015 * (1 + wobble(seed, 900 + k)))
        val long = length * brushLengths[k]
        val center = (k - (BRUSH_STROKES - 1) / 2.0) * BRUSH_PITCH * thickness

        brushOutline.mapIndexed { i, (along, across) ->
            val u = (along + BRUSH_JITTER_ALONG * wobble(seed + k, 2 * i)).coerceIn(0.0, 1.0)
            val v = (across + BRUSH_JITTER_ACROSS * wobble(seed + k, 2 * i + 1)).coerceIn(-1.0, 1.0)
            val s = start + u * long
            val n = center + v * thickness / 2
            val pointX = s * run + n * rise
            val pointY = -s * rise + n * run

            pointX to pointY
        }
    }

    val all = strokes.flatten()
    val left = all.minOf { (x, _) -> x }
    val top = all.minOf { (_, y) -> y }
    val wide = all.maxOf { (x, _) -> x } - left
    val high = all.maxOf { (_, y) -> y } - top

    // The edges jitter a little past the nominal bundle: one scale for every point keeps the angle and the bundle
    // inside the area.
    val fit = min(1.0, min(frame.width / wide, frame.height / high))
    val dx = (frame.width - wide * fit) / 2
    val dy = (frame.height - high * fit) / 2

    return strokes.map { outline ->
        val points = outline.map { (x, y) -> (x - left) * fit + dx to (y - top) * fit + dy }
        val x0 = points.minOf { (x, _) -> x }
        val y0 = points.minOf { (_, y) -> y }
        val across = points.maxOf { (x, _) -> x } - x0
        val down = points.maxOf { (_, y) -> y } - y0

        polygon(
            frame = frame,
            x = x0,
            y = y0,
            w = across,
            h = down,
            points = points.map { (x, y) -> point((x - x0) / across, (y - y0) / down) }
        )
    }
}
