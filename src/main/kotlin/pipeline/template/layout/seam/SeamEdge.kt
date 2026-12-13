package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.render.Box
import kotlin.math.abs

/**
 * A side of the photograph's window that lies inside the artboard: the edge where the seam is drawn. [start] and [end]
 * are its ends, [normal] is the unit normal pointing into the photograph, [depth] is the window's extent along the
 * normal, and [side] says which side of the window it is.
 */
internal class SeamEdge(
    val side: EdgeSide,
    val start: Vec,
    val end: Vec,
    val normal: Vec,
    val depth: Double
) {

    /** The edge's length. */
    val length: Double = abs(end.x - start.x) + abs(end.y - start.y)

    /** The unit direction from [start] to [end]. */
    val direction = Vec((end.x - start.x) / length, (end.y - start.y) / length)

    /** The point of the edge at [t], from 0 at [start] to 1 at [end]. */
    fun at(t: Double): Vec = start + direction * (length * t)
}

/** Which side of the photograph's window an edge is. */
internal enum class EdgeSide {
    LEFT,
    RIGHT,
    TOP,
    BOTTOM
}

/**
 * A side of the window is an inner edge when it lies more than this share of the artboard's extent on its axis away from
 * the artboard's border.
 */
internal const val INNER_EDGE_MIN = 0.02

/**
 * The edges the seam of a window lies on: the one inner edge of [window], or the two that face each other (left and
 * right, or top and bottom), the left or the top one first. [window] is the photograph's box clipped to the artboard of
 * [width] by [height]. A window with no inner edge, more than two, or two that do not face each other has no seam: the
 * list is empty.
 */
internal fun seamEdges(window: Box, width: Double, height: Double): List<SeamEdge> {
    val left = window.x
    val top = window.y
    val right = window.x + window.width
    val bottom = window.y + window.height
    val edges = buildList {
        if (left > INNER_EDGE_MIN * width)
            add(SeamEdge(EdgeSide.LEFT, Vec(left, top), Vec(left, bottom), Vec(1.0, 0.0), window.width))

        if (right < width - INNER_EDGE_MIN * width)
            add(SeamEdge(EdgeSide.RIGHT, Vec(right, top), Vec(right, bottom), Vec(-1.0, 0.0), window.width))

        if (top > INNER_EDGE_MIN * height)
            add(SeamEdge(EdgeSide.TOP, Vec(left, top), Vec(right, top), Vec(0.0, 1.0), window.height))

        if (bottom < height - INNER_EDGE_MIN * height)
            add(SeamEdge(EdgeSide.BOTTOM, Vec(left, bottom), Vec(right, bottom), Vec(0.0, -1.0), window.height))
    }
    val sides = edges.map { it.side }.toSet()
    val facing = sides == setOf(EdgeSide.LEFT, EdgeSide.RIGHT) || sides == setOf(EdgeSide.TOP, EdgeSide.BOTTOM)

    return if (edges.size == 1 || facing) edges else emptyList()
}
