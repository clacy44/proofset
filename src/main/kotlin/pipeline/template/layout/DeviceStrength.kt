package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DEVICE_FLOOR
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.GroundColors
import java.awt.BasicStroke
import java.awt.geom.Area as OutlineArea

/** Why a device is left out: the product would cut it, a photograph of unknown colors lies under it, or it reaches too little contrast. */
private sealed interface Weakness {
    data object Product : Weakness

    data object Photograph : Weakness

    data class Low(val ratio: Double) : Weakness
}

/**
 * Holds every device of a seam's rider that is drawn as shapes of its own (an outline, an echo, a fan of dots) to full strength, or leaves it out whole: the parts of a
 * device that share a rider and a kind are kept or taken out together, and the origin's [LayoutBuilder.deviceNotes] says why in one sentence each. A line is taken out where the
 * located product, with the margin of [FRAME_PRODUCT_PAD], would cut it. A device is taken out where a photograph whose colors the build does not know shows through under any
 * part of it ([contrastOn]: no line or dot can be shown to read there), and where any part reaches under [DEVICE_FLOOR] against what it lies on. What is taken out is not
 * recorded in the origin's list of what was left out, which the fit of the words reads. Runs after the seam's parts are final and before the picture is drawn closer, so that the
 * closer reads what stays. One [GroundColors] serves the whole pass: no layer is taken out until every device is judged.
 */
internal fun LayoutBuilder.holdDeviceStrength() {
    val groups = linkedMapOf<String, Pair<DeviceKind, MutableList<Int>>>()
    layers.forEachIndexed { index, layer ->
        val slot = layer.slot

        if (layer !is Layer.Shape || !layer.visible || slot == null)
            return@forEachIndexed

        for (kind in DeviceKind.entries) {
            val key = kind.keyOf(slot) ?: continue

            groups.getOrPut(key) { kind to mutableListOf() }.second += index
        }
    }

    if (groups.isEmpty())
        return

    val ground = groundColors()
    val product = productBox()?.padded(FRAME_PRODUCT_PAD)
    val out = mutableSetOf<Int>()

    for ((kind, indices) in groups.values) {
        val weakness = indices.firstNotNullOfOrNull { weaknessOf(layers[it] as Layer.Shape, indices.first(), kind, ground, product) } ?: continue

        out += indices
        deviceNotes += when (weakness) {
            Weakness.Product -> productSentence(kind.device)
            Weakness.Photograph -> photographSentence(kind.device, kind.isLine)
            is Weakness.Low -> lowContrastSentence(kind.device, kind.isLine, weakness.ratio)
        }
    }

    out.sortedDescending().forEach { layers.removeAt(it) }
}

/**
 * What is wrong with the [layer], a part of a device of [kind] whose first part is the layer at [below]: the first of the product, the photograph and the contrast, in that
 * order, or null. The ground is what lies under the layer among the layers before [below], so that the parts of a device are not judged against one another.
 */
private fun LayoutBuilder.weaknessOf(layer: Layer.Shape, below: Int, kind: DeviceKind, ground: GroundColors, product: Box?): Weakness? {
    if (kind.isLine && product != null && crosses(layer, product))
        return Weakness.Product

    val color = (layer.fill as? Fill.Solid)?.color ?: layer.stroke?.color ?: return null
    val under = ground.underPart(below, layer)
    val contrast = contrastOver(under, color, layer.opacity)

    if (contrast == null)
        return if (under.photograph) Weakness.Photograph else null

    return if (contrast < DEVICE_FLOOR) Weakness.Low(contrast) else null
}

/**
 * Whether the line [layer] draws shares any area with [box]: a hollow outline by its stroke, a hairline polygon by its fill. A frame that stands round the box, with the box in
 * its hollow, does not cross it.
 */
private fun LayoutBuilder.crosses(layer: Layer.Shape, box: Box): Boolean {
    val stroke = layer.stroke

    if (layer.fill != null || stroke == null)
        return meets(layer, box)

    val outline = shapePath(layer.shape, Box(layer.x, layer.y, layer.width, layer.height), layer.cornerRadius, layer.points)
    val line = OutlineArea(BasicStroke(stroke.width.toFloat()).createStrokedShape(outline))

    return line.intersects(box.x, box.y, box.width, box.height)
}
