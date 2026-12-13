package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.plan.rules.subject
import kotlin.math.hypot
import kotlin.math.max

/** The slot of the layer of a rider's outline: the single hairline of a slanted or arc seam, the hollow outline of a straight one. */
internal val outlineSlot = Regex("rider-\\d+-outline(-\\d+)?")

/** An outline of which more than this share of its length lies inside the product's box is not drawn: what is left of it reads as a stray line beside the product. */
internal const val OUTLINE_COVERED_MAX = 0.5

/** The length of the steps an outline's edges are sampled at, in px. */
private const val SAMPLE_STEP = 2.0

/** The share, from 0 to 1, of the length of [layer]'s outline (the edges of its polygon) that lies inside [box]. */
internal fun coveredShare(layer: Layer.Shape, box: Box): Double {
    val corners = layer.points.map { Pair(layer.x + it.x * layer.width, layer.y + it.y * layer.height) }
    var length = 0.0
    var inside = 0.0

    for ((index, from) in corners.withIndex()) {
        val to = corners[(index + 1) % corners.size]
        val edge = hypot(to.first - from.first, to.second - from.second)
        val steps = max(2, (edge / SAMPLE_STEP).toInt())
        val within = (0 until steps).count { step ->
            val at = (step + 0.5) / steps
            val x = from.first + (to.first - from.first) * at
            val y = from.second + (to.second - from.second) * at

            x >= box.x && x <= box.x + box.width && y >= box.y && y <= box.y + box.height
        }

        length += edge
        inside += edge * within / steps
    }

    return if (length == 0.0) 0.0 else inside / length
}

/**
 * Takes out each outline of a seam's rider that lies beneath the Product of a cut-out ([placeProductClear] has placed it) and of which more than
 * [OUTLINE_COVERED_MAX] of its length lies inside the product's box: the product stands over it and the rest shows as a stray line beside it. It is
 * not recorded in the origin's list of what was left out, as the marks [dropMarksOnProduct] takes out are not; the origin's [LayoutBuilder.outlineNote]
 * says it once, as a mend is said. A ghost or a band of a rider is not touched.
 */
internal fun LayoutBuilder.dropOutlinesUnderProduct() {
    val index = layers.indexOfFirst { it is Layer.Image && it.slot == "product" }

    if (index < 0)
        return

    val product = layers[index].let { Box(it.x, it.y, it.width, it.height) }
    val beneath = layers.subList(0, index).filterIsInstance<Layer.Shape>().filter { outlineSlot.matches(it.slot.orEmpty()) }
    val covered = beneath.filter { coveredShare(it, product) > OUTLINE_COVERED_MAX }

    if (covered.isEmpty())
        return

    layers.removeAll { layer -> covered.any { it === layer } }
    outlineNote = listOfNotNull(outlineNote, "The ${aspectClassOf(format).subject} draws no outline on the seam: the product stands over it.").joinToString(" ")
}
