package io.github.clacy44.creative.pipeline.check.document

import io.github.clacy44.creative.pipeline.check.CheckOutcome
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.defaultSafeArea
import io.github.clacy44.creative.pipeline.template.layout.productLayers
import kotlin.math.max
import kotlin.math.roundToInt

/** The sentence said when the product stands inside the safe area. */
internal const val PRODUCT_INSIDE_SAFE_AREA = "The product stands inside the safe area."
/** The sentence said when the product was not located in the photograph, so its place against the bands is not checked. */
internal const val PRODUCT_NOT_LOCATED = "The product was not located in this photograph, so its place against the bands is not checked."

/** px: how far a product may stand past the band the apps cover before it is said: the rounding of a placed box. */
private const val BAND_TOLERANCE = 1.0

/** How far a product stands under one band, by the band's name in the sentence. */
private class UnderBand(val layerId: String, val band: String, val past: Double)

/**
 * Where the product stands against the bands the apps cover. It reads the document alone: its safe area, its product layers and the
 * located subject its origin carries. A document whose safe area has no band beyond the usual margin of its size makes no claim. Each
 * product is read at the box it is drawn in ([productLayers], the box the layout's own product rules use). A product that runs under a
 * band is a warning that names the band and the whole pixels; products all inside the safe area pass once; a photograph whose product was
 * not located is said to be not checked.
 */
internal fun productSafeArea(input: CheckInput): List<CheckOutcome> {
    val document = input.document
    val safe = document.artboard.safeArea
    val usual = defaultSafeArea(document.artboard.width, document.artboard.height)
    val bands = listOfNotNull(
        "top".takeIf { safe.top > usual.top + BAND_TOLERANCE },
        "foot".takeIf { safe.bottom > usual.bottom + BAND_TOLERANCE },
        "left".takeIf { safe.left > usual.left + BAND_TOLERANCE },
        "right".takeIf { safe.right > usual.right + BAND_TOLERANCE }
    )

    if (bands.isEmpty())
        return emptyList()

    val products = productLayers(document, document.origin?.heroSubject)

    if (products.isEmpty()) {
        val photograph = input.shown.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "hero" }

        return listOfNotNull(photograph?.let { notChecked("product_safe_area", PRODUCT_NOT_LOCATED, it.id) })
    }

    val width = document.artboard.width.toDouble()
    val height = document.artboard.height.toDouble()
    val under = products.flatMap { (layer, box) ->
        listOf(
            UnderBand(layer.id, "top", safe.top - box.y),
            UnderBand(layer.id, "foot", box.y + box.height - (height - safe.bottom)),
            UnderBand(layer.id, "left", safe.left - box.x),
            UnderBand(layer.id, "right", box.x + box.width - (width - safe.right))
        )
    }.filter { it.band in bands && it.past > BAND_TOLERANCE }

    return under.groupBy { it.band }.map { (band, found) ->
        val worst = found.maxBy { it.past }

        CheckOutcome(
            check = "product_safe_area",
            status = Status.WARNING,
            message = "The product runs ${max(1, worst.past.roundToInt())} px under the band the app covers at the $band.",
            layerId = worst.layerId
        )
    }.ifEmpty { listOf(CheckOutcome("product_safe_area", Status.PASS, PRODUCT_INSIDE_SAFE_AREA)) }
}
