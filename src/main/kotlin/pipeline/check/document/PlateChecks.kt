package io.github.clacy44.creative.pipeline.check.document

import io.github.clacy44.creative.pipeline.check.CheckOutcome
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.document.Layer

/**
 * The note of a text whose accent plate the renderer left out because the plate would have come within 0.08 em of the line above or below it
 * (render/draw/AccentPlates.kt): the accent is then set in the color that reads on the plate, without it. Information, never a fault.
 */
internal fun plateLeftOutOutcome(input: CheckInput, layer: Layer): CheckOutcome? {
    val text = (layer as? Layer.Text)?.takeIf { it.accent?.plate != null }?.let { input.metrics(it)?.text } ?: return null

    if (text.plateLeftOut == 0)
        return null

    return CheckOutcome(
        check = "text_contrast",
        status = Status.INFO,
        message = "The accent of ${layer.name} is set without its plate: the plate would have come within 0.08 em of the line above or below it.",
        layerId = layer.id
    )
}
