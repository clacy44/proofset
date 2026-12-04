package io.github.clacy44.creative.hero

import io.github.clacy44.creative.model.AspectRatio
import io.github.clacy44.creative.model.Brand
import io.github.clacy44.creative.model.Brief
import io.github.clacy44.creative.model.Product

/**
 * Builds the text prompt for one hero image. It is deterministic because the asset library names a generated
 * image by a hash of its prompt. The campaign message and logo are never requested, as they are drawn in code.
 */
fun heroPrompt(product: Product, brief: Brief, brand: Brand, shape: AspectRatio): String {
    val composition = when (shape) {
        AspectRatio.SQUARE ->
            "Composition: product centred with clear space on every side, as this image may also be cropped tall or wide."
        AspectRatio.PORTRAIT -> "Composition: tall vertical frame, product in the upper two thirds, lower third uncluttered."
        AspectRatio.LANDSCAPE -> "Composition: wide frame, product centred, lower third uncluttered."
    }
    return listOf(
        "A product photograph of ${product.name}: ${product.description}.",
        "Style: ${brand.imageStyle}.",
        "For ${brief.audience} in ${brief.market.region}.",
        composition,
        "No text, lettering, logos or watermarks anywhere in the image.",
    ).joinToString(" ")
}
