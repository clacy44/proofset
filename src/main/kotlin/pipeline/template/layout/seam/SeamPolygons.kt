package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.MAX_POLYGON_POINTS
import io.github.clacy44.creative.pipeline.document.Point
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.Stroke
import io.github.clacy44.creative.pipeline.template.layout.Frame
import java.awt.geom.Area as OutlineArea
import java.awt.geom.Path2D
import java.awt.geom.PathIterator
import java.awt.geom.Rectangle2D
import kotlin.math.abs
import kotlin.math.hypot

/** How far a point may lie outside the artboard and still be taken to lie on it. */
private const val ARTBOARD_TOLERANCE = 1e-6

/** Two points closer than this are one. */
private const val SAME_POINT = 1e-6

/** The smallest width or height, in pixels, a polygon layer may have. */
private const val MIN_EXTENT = 1e-3

/**
 * The polygon [points] (a closed outline, in pixels) as layers drawn after the picture: cut to the artboard when any of
 * it lies off it, thinned to at most [MAX_POLYGON_POINTS] points, and written as box-relative polygon layers. One layer
 * when the outline stays in one piece, which is every outline a seam draws; its id is [slot], and when the cut leaves
 * several pieces the k-th is "[slot]-k". No layer for an outline with no area on the artboard.
 */
internal fun polygonLayers(
    slot: String,
    name: String,
    points: List<Vec>,
    frame: Frame,
    fill: Fill?,
    stroke: Stroke?,
    opacity: Double
): List<Layer.Shape> {
    val pieces = onArtboard(points, frame).map { thinned(it) }.filter { it.size >= 3 }

    return pieces.mapIndexedNotNull { i, piece ->
        val left = piece.minOf { it.x }
        val top = piece.minOf { it.y }
        val width = piece.maxOf { it.x } - left
        val height = piece.maxOf { it.y } - top

        if (width < MIN_EXTENT || height < MIN_EXTENT)
            return@mapIndexedNotNull null

        val id = if (pieces.size == 1) slot else "$slot-${i + 1}"

        Layer.Shape(
            id = id,
            name = name,
            slot = id,
            x = left,
            y = top,
            width = width,
            height = height,
            opacity = opacity,
            shape = ShapeKind.POLYGON,
            points = piece.map { Point(((it.x - left) / width).coerceIn(0.0, 1.0), ((it.y - top) / height).coerceIn(0.0, 1.0)) },
            fill = fill,
            stroke = stroke
        )
    }
}

/** [points] without a point that repeats the one before it (or the last, the first). */
private fun withoutRepeats(points: List<Vec>): List<Vec> {
    val kept = mutableListOf<Vec>()

    for (point in points) if (kept.isEmpty() || hypot(point.x - kept.last().x, point.y - kept.last().y) > SAME_POINT) kept += point

    if (kept.size > 1 && hypot(kept.first().x - kept.last().x, kept.first().y - kept.last().y) <= SAME_POINT)
        kept.removeLast()

    return kept
}

/** The outline [points] as the pieces of it that lie on the artboard of [frame]: itself when all of it does. */
private fun onArtboard(points: List<Vec>, frame: Frame): List<List<Vec>> {
    val outline = withoutRepeats(points)

    if (outline.size < 3)
        return emptyList()

    val inside = outline.all {
        it.x >= -ARTBOARD_TOLERANCE && it.y >= -ARTBOARD_TOLERANCE &&
            it.x <= frame.width + ARTBOARD_TOLERANCE && it.y <= frame.height + ARTBOARD_TOLERANCE
    }

    if (inside)
        return listOf(outline)

    val path = Path2D.Double(Path2D.WIND_NON_ZERO)
    path.moveTo(outline.first().x, outline.first().y)

    for (point in outline.drop(1))
        path.lineTo(point.x, point.y)

    path.closePath()

    val cut = OutlineArea(path)
    cut.intersect(OutlineArea(Rectangle2D.Double(0.0, 0.0, frame.width, frame.height)))

    return piecesOf(cut)
}

/** The closed pieces of [area], each as its corners. */
private fun piecesOf(area: OutlineArea): List<List<Vec>> {
    val pieces = mutableListOf<List<Vec>>()
    var current = mutableListOf<Vec>()
    val coords = DoubleArray(6)
    val iterator = area.getPathIterator(null)

    while (!iterator.isDone) {
        when (iterator.currentSegment(coords)) {
            PathIterator.SEG_MOVETO -> current = mutableListOf(Vec(coords[0], coords[1]))
            PathIterator.SEG_LINETO -> current += Vec(coords[0], coords[1])
            PathIterator.SEG_CLOSE -> {
                pieces += withoutRepeats(current)
                current = mutableListOf()
            }
        }

        iterator.next()
    }

    return pieces.filter { it.size >= 3 }
}

/** [points] with the corners that matter least removed, one at a time, until at most [MAX_POLYGON_POINTS] are left. */
private fun thinned(points: List<Vec>): List<Vec> {
    val left = points.toMutableList()

    while (left.size > MAX_POLYGON_POINTS) {
        val cost = left.indices.map { i ->
            val before = left[(i + left.size - 1) % left.size]
            val after = left[(i + 1) % left.size]
            val corner = left[i]

            abs((corner.x - before.x) * (after.y - before.y) - (after.x - before.x) * (corner.y - before.y))
        }
        left.removeAt(cost.indexOf(cost.min()))
    }

    return left
}
