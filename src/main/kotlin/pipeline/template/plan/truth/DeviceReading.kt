package io.github.clacy44.creative.pipeline.template.plan.truth

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.union
import io.github.clacy44.creative.pipeline.template.layout.seam.FrameCorner
import io.github.clacy44.creative.pipeline.template.layout.seam.STROKE_MOVED
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind

/** The name of a rider's layer: "rider-N-<kind>" with the number of its part after it, as the builder names them. */
private val riderSlot = Regex("^rider-(\\d+)-([a-z]+)(?:-\\d+)?$")

/** The sentences of a builder's device note, which joins them with a space: each begins with "The". */
private val noteBreak = Regex("(?<=\\.) (?=The )")

/**
 * What [document] draws of each kind of rider inside [frame] (the artboard unless the layout is built for part of it): its visible layers
 * named "rider-N-<kind>-k", with the corner each mark lies at (the quadrant of the center of its box inside the frame): each stroke of a swath
 * and each other layer alone, the dots of one rider together as one fan. It also reads the sentences its origin carries about a device it
 * left out or moved (the device note, the slide note and the reason of each stroke moved to another corner). [size] names the size.
 */
internal fun readDevices(document: CreativeDocument, size: String, frame: Box = artboardBox(document)): SizeReading {
    val marks = document.layers
        .filter { it.visible && it.opacity > 0.0 }
        .mapNotNull { layer -> layer.slot?.let { riderSlot.matchEntire(it) }?.let { layer to it } }
        .groupBy { (layer, match) ->
            val kind = match.groupValues[2]

            Triple(match.groupValues[1], kind, if (kind == RiderKind.DOTS.name.lowercase()) "" else layer.id)
        }
    val drawn = mutableMapOf<RiderKind, MutableSet<FrameCorner>>()

    for ((key, layers) in marks) {
        val rider = RiderKind.entries.firstOrNull { it.name.lowercase() == key.second } ?: continue
        val corner = cornerOf(layers.map { layerBox(it.first) }.reduce { a, b -> a.union(b) }, frame) ?: continue

        drawn.getOrPut(rider) { mutableSetOf() } += corner
    }

    val origin = document.origin

    return SizeReading(
        size = size,
        corners = drawn,
        notes = origin?.deviceNote.orEmpty().split(noteBreak).filter { it.isNotBlank() } + listOfNotNull(origin?.slideNote),
        moves = origin?.dropped.orEmpty().map { it.reason }.filter { it.startsWith(STROKE_MOVED) }
    )
}

/** The whole artboard of [document] as a box. */
private fun artboardBox(document: CreativeDocument) = Box(0.0, 0.0, document.artboard.width.toDouble(), document.artboard.height.toDouble())
