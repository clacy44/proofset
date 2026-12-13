package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.MarkPart
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec

/**
 * The parts of a texture mark that the plan compiler's mark code drew for [rider] ([parts]) as layers, in the rider's
 * color and opacity: "rider-N-<kind>-k" for the k-th. A part keeps its own box, shape and points.
 */
internal fun markLayers(rider: RiderSpec, parts: List<MarkPart>, frame: Frame): List<Layer.Shape> {
    val kind = rider.kind.name.lowercase()

    return parts.mapIndexed { i, part ->
        val box = frame.box(part.box)
        val slot = "${rider.slot}-$kind-${i + 1}"

        Layer.Shape(
            id = slot,
            name = "Rider ${rider.slot.removePrefix("rider-")} $kind ${i + 1}",
            slot = slot,
            x = box.x,
            y = box.y,
            width = box.width,
            height = box.height,
            opacity = rider.opacity * part.opacity,
            shape = part.kind,
            points = part.points,
            fill = Fill.Solid(rider.color)
        )
    }
}
