package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.union
import io.github.clacy44.creative.pipeline.template.layout.seam.FrameCorner
import io.github.clacy44.creative.pipeline.template.plan.truth.cornerOf

/** The slot of a layer of a rider: "rider-N-<kind>", with a part number for the kinds drawn in parts. */
private val riderLayer = Regex("rider-(\\d+)-(band|ghost|outline|echo|swath|dots)(?:-(\\d+))?")

/**
 * What one built size draws of the devices: for each device with a visible layer, the corners of the frame its marks lie at. [label] names
 * the size and the product, [size] is the size as "<width>x<height>", and [shape] is the class the size is laid out as.
 */
internal class SizeDrawing(
    val label: String,
    val shape: AspectClass,
    val drawn: Map<DeviceWord, Set<FrameCorner>>,
    val size: String = ""
)

/**
 * The devices that [document] draws inside [frame] (the part of the artboard its layout is built for): its visible rider layers, each stroke
 * of a swath and each other layer alone, the dots of one fan together, read at the quadrant of their box's center.
 */
internal fun drawingOf(document: CreativeDocument, frame: Box, shape: AspectClass, label: String, size: String = ""): SizeDrawing {
    val marks = document.layers
        .filter { it.visible && it.opacity > 0.0 }
        .mapNotNull { layer -> riderLayer.matchEntire(layer.slot.orEmpty())?.let { layer to it } }
        .groupBy { (layer, match) ->
            val device = checkNotNull(deviceNamed(match.groupValues[2]))

            Triple(device, match.groupValues[1], if (device.oneMark) "" else layer.id)
        }
    val drawn = mutableMapOf<DeviceWord, MutableSet<FrameCorner>>()

    for ((key, layers) in marks) {
        val box = layers.map { layerBox(it.first) }.reduce { a, b -> a.union(b) }
        val corner = cornerOf(box, frame) ?: continue

        drawn.getOrPut(key.first) { mutableSetOf() } += corner
    }

    return SizeDrawing(label, shape, drawn, size)
}
