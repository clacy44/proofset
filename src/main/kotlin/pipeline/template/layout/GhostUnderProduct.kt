package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.plan.rules.subject
import kotlin.math.abs

/** The slot of the layer of a rider's ghost: a faint copy of a band beside it, as a filled polygon. */
private val ghostSlot = Regex("rider-\\d+-ghost(-\\d+)?")

/** A ghost of which more than this share of its area lies inside the product's box is not drawn: what is left of it reads as a stray line beside the product. */
internal const val GHOST_COVERED_MAX = 0.5

/** The area of the polygon [points] (the shoelace sum), always positive. */
private fun areaOf(points: List<Pair<Double, Double>>): Double {
    var twice = 0.0

    for ((index, from) in points.withIndex()) {
        val to = points[(index + 1) % points.size]

        twice += from.first * to.second - to.first * from.second
    }

    return abs(twice) / 2
}

/** [points] cut to the half plane that [inside] says and whose crossing with the line [cross] gives: one step of clipping a polygon to a box. */
private fun clipped(points: List<Pair<Double, Double>>, inside: (Pair<Double, Double>) -> Boolean, cross: (Pair<Double, Double>, Pair<Double, Double>) -> Pair<Double, Double>): List<Pair<Double, Double>> =
    buildList {
        for ((index, current) in points.withIndex()) {
            val previous = points[(index + points.size - 1) % points.size]

            if (inside(current)) {
                if (!inside(previous))
                    add(cross(previous, current))

                add(current)
            } else if (inside(previous))
                add(cross(previous, current))
        }
    }

/** The share, from 0 to 1, of the area of [layer]'s polygon that lies inside [box]. */
internal fun coveredArea(layer: Layer.Shape, box: Box): Double {
    var polygon = layer.points.map { Pair(layer.x + it.x * layer.width, layer.y + it.y * layer.height) }
    val whole = areaOf(polygon)

    if (whole == 0.0)
        return 0.0

    val right = box.x + box.width
    val bottom = box.y + box.height

    fun atX(x: Double) = { a: Pair<Double, Double>, b: Pair<Double, Double> -> Pair(x, a.second + (b.second - a.second) * (x - a.first) / (b.first - a.first)) }
    fun atY(y: Double) = { a: Pair<Double, Double>, b: Pair<Double, Double> -> Pair(a.first + (b.first - a.first) * (y - a.second) / (b.second - a.second), y) }

    polygon = clipped(polygon, { it.first >= box.x }, atX(box.x))

    if (polygon.isNotEmpty())
        polygon = clipped(polygon, { it.first <= right }, atX(right))

    if (polygon.isNotEmpty())
        polygon = clipped(polygon, { it.second >= box.y }, atY(box.y))

    if (polygon.isNotEmpty())
        polygon = clipped(polygon, { it.second <= bottom }, atY(bottom))

    return if (polygon.isEmpty()) 0.0 else areaOf(polygon) / whole
}

/**
 * Takes out each ghost of a seam's rider that lies beneath the Product of a cut-out and of which more than [GHOST_COVERED_MAX] of its area lies inside the
 * product's box, as [dropOutlinesUnderProduct] does the outline: it is not a left-out entry, and the origin's [LayoutBuilder.ghostNote] says it once.
 */
internal fun LayoutBuilder.dropGhostsUnderProduct() {
    val index = layers.indexOfFirst { it is Layer.Image && it.slot == "product" }

    if (index < 0)
        return

    val product = layers[index].let { Box(it.x, it.y, it.width, it.height) }
    val beneath = layers.subList(0, index).filterIsInstance<Layer.Shape>().filter { ghostSlot.matches(it.slot.orEmpty()) }
    val covered = beneath.filter { coveredArea(it, product) > GHOST_COVERED_MAX }

    if (covered.isEmpty())
        return

    layers.removeAll { layer -> covered.any { it === layer } }
    ghostNote = "The ${aspectClassOf(format).subject} draws no ghost on the seam: the product stands over it."
}
