package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.layout.seam.dotsProductSentence
import io.github.clacy44.creative.pipeline.template.layout.seam.isRiderPart
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMarkSlot
import io.github.clacy44.creative.pipeline.template.plan.rules.subject

/** The slot of a dot of a seam's rider or of a corner fan: its rider's number is the first group. */
private val dotSlot = Regex("rider-(\\d+)-dots-\\d+")

/**
 * Takes out each small shape of a mark (dots, hatch, rays and the like, see [isMarkSlot]) and each dots or swath part of
 * a seam's rider ([isRiderPart]) drawn after the picture that lies within [PRODUCT_EDGE_BAND] of the artboard's width of
 * the product's box ([productBox]), as [placeProductClear] left it; a part of a rider is measured by its outline, and within that share of the
 * short side. A fan of dots is whole or it is not drawn: where the product takes one dot of a rider's dots, the rest of that rider's dots are taken out too, and the origin's
 * device note says so. A mark may cross the photograph, but it must not meet
 * the product, and the product is where this measures it. A mark drawn before the picture hides nothing and stays. What
 * is taken out is decoration, as a device of a banner is ([dropBannerDevices]): it is not recorded in the origin's list of
 * what was left out, and what remains never decides whether a layout builds. On a single photograph the product is where
 * its located subject is drawn ([productBox]); with no subject nothing is taken out. In a cut-out the seam's parts lie beneath the
 * Product layer, which stands over them: only what is drawn after it (the corner marks) is taken out, and a part beneath it may meet
 * the product's box.
 */
internal fun LayoutBuilder.dropMarksOnProduct() {
    val box = productBox() ?: return
    val index = layers.indexOfFirst { it is Layer.Image && (it.slot == "product" || it.slot == "hero") }

    if (index < 0)
        return

    val band = PRODUCT_EDGE_BAND * frame.width
    val after = layers.subList(index + 1, layers.size)

    // The outline of a rider's part is measured against the product, within a band of the short side: a diagonal stroke's own box is mostly empty corner.
    val near = Box(box.x - PRODUCT_EDGE_BAND * frame.u, box.y - PRODUCT_EDGE_BAND * frame.u, box.width + 2 * PRODUCT_EDGE_BAND * frame.u, box.height + 2 * PRODUCT_EDGE_BAND * frame.u)

    val riders = mutableSetOf<String>()

    after.removeAll { layer ->
        val out =
            layer is Layer.Shape &&
            ((isMarkSlot(layer.slot) && turnedBox(layer).overlaps(box, band)) || (isRiderPart(layer.slot) && meets(layer, near)))

        if (out) {
            options.cornerTrace?.add("${layer.slot} taken out by the product at ${box.x.toInt()},${box.y.toInt()} ${box.width.toInt()}x${box.height.toInt()}")
            dotSlot.matchEntire(layer.slot.orEmpty())?.let { riders += it.groupValues[1] }
        }

        out
    }

    if (riders.isEmpty())
        return

    after.removeAll { layer -> dotSlot.matchEntire(layer.slot.orEmpty())?.groupValues?.get(1) in riders }
    deviceNotes += dotsProductSentence(aspectClassOf(format).subject)
}

/** The box that holds [layer] turned about its center. */
private fun turnedBox(layer: Layer.Shape): Box {
    val box = Box(
        x = layer.x,
        y = layer.y,
        width = layer.width,
        height = layer.height
    )

    return turned(box, layer.rotation)
}
