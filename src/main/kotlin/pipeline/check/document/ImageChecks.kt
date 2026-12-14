package io.github.clacy44.creative.pipeline.check.document

import io.github.clacy44.creative.pipeline.check.CheckOutcome
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.check.format
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.ImageFit
import kotlin.math.max
import kotlin.math.min

private const val UPSCALE_WARNING = 1.5

// ---- image resolution

internal fun imageResolution(input: CheckInput): List<CheckOutcome> {
    val pictures = input.shown.filterIsInstance<Layer.Image>()

    if (pictures.isEmpty())
        return listOf(
            notChecked("image_resolution", "The creative has no picture to measure, so resolution was not checked.")
        )

    return pictures
        .flatMap { imageResolutionOf(input, it) }
        .orPass("image_resolution", "Every picture has enough pixels.")
}

private fun imageResolutionOf(input: CheckInput, layer: Layer.Image): List<CheckOutcome> = listOfNotNull(run {
    val loaded = input.renderContext.images.image(layer.asset)
    // The picture is reported as missing_image; here it is only said that its resolution could not be measured.
    val image = loaded ?: return@run notChecked(
        "image_resolution",
        "The picture in ${label(layer)} did not load, so its resolution was not checked.",
        layer.id
    )
    val iw = image.width.toDouble()
    val ih = image.height.toDouble()

    // Drawn pixels per source pixel: how much the picture is enlarged.
    val enlargement = when (layer.fit) {
        ImageFit.COVER -> max(layer.width / iw, layer.height / ih) * layer.crop.zoom.coerceAtLeast(1.0)
        ImageFit.CONTAIN -> min(layer.width / iw, layer.height / ih)
    }
    val measured = "${enlargement.format(decimals = 2)}x"

    // A picture of one flat color has no detail to lose, so enlarging it never makes it look soft. The picture is scanned
    // whenever it is enlarged at all (more than 1.0, the crop's zoom included), also in the band that only informs.
    when {
        enlargement > 1.0 && image.isOneColor() -> null
        enlargement > UPSCALE_WARNING -> CheckOutcome(
            check = "image_resolution",
            status = Status.WARNING,
            message = "The picture in ${label(layer)} is enlarged ${enlargement.format()} times and will look soft: use a larger image.",
            layerId = layer.id,
            measured = measured,
            limit = "${UPSCALE_WARNING.format()}x"
        )
        enlargement > 1.0 -> CheckOutcome(
            check = "image_resolution",
            status = Status.INFO,
            message = "The picture in ${label(layer)} is enlarged ${enlargement.format()} times: acceptable, but a larger image would be sharper.",
            layerId = layer.id,
            measured = measured,
            limit = "1.0x"
        )
        else -> null
    }
})
