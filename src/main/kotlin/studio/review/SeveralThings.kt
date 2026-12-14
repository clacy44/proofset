package io.github.clacy44.creative.studio.review

import io.github.clacy44.creative.pipeline.check.CheckOutcome
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer

/** The slot of the layer that shows the product alone. */
private const val PRODUCT_SLOT = "product"

/**
 * To look at: a product picture that holds more than one separate thing. A cut-out made from a service's outline keeps
 * everything the service read as foreground, and nothing in the picture says which of it is the product, so a person
 * must look. [piecesIn] gives the number of things the picture of an asset id holds (1 for any picture not known to hold
 * more).
 */
fun severalThingsOutcomes(document: CreativeDocument, piecesIn: (String) -> Int): List<CheckOutcome> =
    document.layers
        .filterIsInstance<Layer.Image>()
        .filter { it.slot == PRODUCT_SLOT && it.visible }
        .mapNotNull { layer ->
            val pieces = piecesIn(layer.asset)

            if (pieces < 2)
                null
            else
                CheckOutcome(
                    check = "product_pieces",
                    status = Status.NOT_CHECKED,
                    message = "The product picture holds $pieces separate things: check that every one of them is the product.",
                    layerId = layer.id
                )
        }
