package io.github.clacy44.creative.pipeline.hero

import io.github.clacy44.creative.pipeline.model.AspectRatio
import io.github.clacy44.creative.pipeline.model.Brand
import io.github.clacy44.creative.pipeline.model.Brief
import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.pipeline.model.promptPlaceholderPattern

private const val NO_TEXT =
    "No text, lettering, logos or watermarks anywhere in the image."

private const val BACKDROP_COMPOSITION =
    "Composition: an empty backdrop with no product, no people and no single " +
        "focal object; even detail so words can sit on any part of it."

private const val REFERENCE_INTRO =
    "The attached photograph shows the product. " +
        "Keep the product exactly as it is in that photograph: " +
        "the same shape, packaging, colors and lettering."

private const val BACKDROP_FROM_PHOTO =
    "The attached photograph shows a product in its setting. " +
        "Make the same setting with the product taken away: " +
        "the same place, surfaces, light, colors, camera angle and framing, " +
        "with nothing standing where the product stood."

private const val BACKDROP_FROM_PHOTO_COMPOSITION =
    "Composition: the framing of the attached photograph, " +
        "with no product, no people and no new object."

private const val REFERENCE_NO_TEXT =
    "Add no text, lettering, logos or watermarks beyond " +
        "what is already on the product."

private const val LOGO_INTRO =
    "The attached image is the brand's logo. " +
        "Print it exactly as drawn, once, upright and legible, " +
        "on the front of the product's packaging; " +
        "keep its colors and proportions."

private const val LOGO_NO_TEXT =
    "Add no other text, lettering or watermarks."

/**
 * What the image attached to a request shows, which decides the opening and closing sentences of a prompt: nothing is
 * attached, a photograph of the product, or the brand's logo to print on the product's packaging.
 */
enum class PromptReference { NONE, PHOTO, LOGO }

/** The reference for a caller that knows only whether a photograph of the product is attached. */
private fun photoReference(attached: Boolean): PromptReference =
    if (attached) PromptReference.PHOTO else PromptReference.NONE

/**
 * The opening, creative, composition and closing sentences of a prompt for the product, in order, for what [reference]
 * shows.
 */
private fun sentences(
    reference: PromptReference,
    creative: String,
    composition: String
): List<String> = when (reference) {
    PromptReference.NONE -> listOf(creative, composition, NO_TEXT)
    PromptReference.PHOTO -> listOf(REFERENCE_INTRO, creative, composition, REFERENCE_NO_TEXT)
    PromptReference.LOGO -> listOf(LOGO_INTRO, creative, composition, LOGO_NO_TEXT)
}

/**
 * Builds the text prompt for one hero image. It is deterministic because the asset library names a generated
 * image by a hash of its prompt. The campaign message is never requested, as it is drawn in code; the brand's logo
 * is requested only for a product with no photograph, when it is attached as a [PromptReference.LOGO] reference to
 * be printed on the packaging.
 * The brand kit words the creative part; the composition and no-text sentences are added here, so a template
 * cannot remove them.
 *
 * With [withReference] the prompt tells the model that an attached photograph shows the product, and the closing
 * sentence allows the lettering already on that product. A product photo carries its own lettering, which must be kept,
 * so "no text anywhere" would contradict it. Without a reference the text is exactly the original, because changing any
 * character would change every saved image's name. With a [PromptReference.LOGO] reference the attached image is the
 * brand's logo, which the prompt asks to be printed once on the product's packaging, and the closing sentence forbids
 * any other text.
 */
fun heroPrompt(
    product: Product,
    brief: Brief,
    brand: Brand,
    shape: AspectRatio,
    withReference: Boolean = false
): String = heroPrompt(
    product = product,
    brief = brief,
    brand = brand,
    shape = shape,
    reference = photoReference(withReference)
)

/** [heroPrompt] for what the attached image shows. */
fun heroPrompt(product: Product, brief: Brief, brand: Brand, shape: AspectRatio, reference: PromptReference): String =
    heroPromptFrom(fillPromptTemplate(product, brief, brand), shape, reference)

/**
 * The creative part of the prompt, the brand's promptTemplate filled in for [product]: the only part of a prompt a
 * person may edit. [heroPromptFrom] adds the framing and no-text sentences to it.
 */
fun fillPromptTemplate(product: Product, brief: Brief, brand: Brand): String {
    val values = mapOf(
        "product" to product.name,
        "description" to product.description,
        "style" to brand.imageStyle,
        "audience" to brief.audience,
        "region" to brief.market.region
    )

    // One pass, so text that was just inserted is never scanned again for braces.
    return promptPlaceholderPattern.replace(brand.promptTemplate) { values[it.groupValues[1]] ?: it.value }
}

/**
 * The full prompt for a [creative] part that is already written (the filled template, or what a person made of it). The
 * sentences about composition, text and the reference photo are added here, so editing the creative part cannot remove
 * them. For the filled template the result is byte-identical to [heroPrompt], which is what the saved image names hash.
 */
fun heroPromptFrom(creative: String, shape: AspectRatio, withReference: Boolean = false): String =
    heroPromptFrom(creative, shape, photoReference(withReference))

/** [heroPromptFrom] for what the attached image shows: nothing, a photograph of the product, or the brand's logo. */
fun heroPromptFrom(creative: String, shape: AspectRatio, reference: PromptReference): String {
    val composition = when (shape) {
        // Only the square image is cropped to the other shapes, so only it carries the size rule.
        AspectRatio.SQUARE ->
            "The product is small in the frame, filling no more than a third of its height. " +
                "Composition: product centered with clear space on every side, as this image may also be cropped " +
                "tall or wide."
        AspectRatio.PORTRAIT ->
            "Composition: tall vertical frame, product in the upper two thirds, lower third uncluttered."
        AspectRatio.LANDSCAPE -> "Composition: wide frame, product centered, lower third uncluttered."
    }
    return sentences(reference, creative, composition).joinToString(" ")
}

/**
 * The creative part of a backdrop's prompt when the person has not written one: the brand's image style, then what the
 * picture is for. A style that already ends in a full stop is not given a second one. The style opens the prompt with a
 * capital letter, unless its first word already has a capital after its first letter (iPhone-shot, eBay, HDR), which is
 * kept as written. The audience is inserted as the brief has it, apart from a trailing full stop or space, so the
 * sentence ends in one full stop. Unlike [heroPrompt], nothing names a saved image by this text, so it may be tidied.
 */
fun backdropCreative(product: Product, brief: Brief, brand: Brand): String {
    val style = brand.imageStyle.trim().trimEnd('.')
    val firstWord = style.takeWhile { !it.isWhitespace() }
    val keepsCapitals = firstWord.drop(1).any { it.isUpperCase() }
    val opening = if (keepsCapitals) style else style.replaceFirstChar { it.uppercaseChar() }
    val audience = brief.audience.trimEnd { it == '.' || it.isWhitespace() }

    return "$opening. A backdrop for an advertisement of ${product.name} for $audience."
}

/**
 * The full prompt for a backdrop, a picture that sits behind the words of a creative: the [creative] part, then the
 * sentence that asks for an empty, evenly detailed image, then the no-text sentence. A backdrop has no product to
 * place, so the composition does not depend on [shape]; the shape reaches the provider as the picture's proportions,
 * not as words.
 *
 * With [withReference] an attached photograph shows the product in its setting, and the prompt asks for that setting
 * with the product taken away, in the photograph's own framing; the sentence about even detail, which would ask for a
 * different picture, is left out.
 */
@Suppress("UNUSED_PARAMETER")
fun backdropPromptFrom(creative: String, shape: AspectRatio, withReference: Boolean = false): String =
    if (withReference) {
        listOf(BACKDROP_FROM_PHOTO, creative, BACKDROP_FROM_PHOTO_COMPOSITION, NO_TEXT).joinToString(" ")
    } else {
        listOf(creative, BACKDROP_COMPOSITION, NO_TEXT).joinToString(" ")
    }

/**
 * The creative part of the prompt for the product alone, which a person may edit: the product's name and its
 * description, each ending in one full stop (a name that already ends in one is not given a second).
 */
fun productCreative(product: Product): String {
    val name = product.name.trim().trimEnd('.')
    val description = product.description.trim()
    val closed = if (description.isEmpty() || description.last() in ".!?") description else "$description."

    return listOf("$name.", closed)
        .filter { it.isNotEmpty() }
        .joinToString(" ")
}

/**
 * The full prompt for the product alone on one flat color, [colorWord] and [colorHex] being the color (the studio then
 * removes it, see studio/picture/cutout/Cutout.kt). Its composition sentence is its own and does not depend on the
 * shape of the picture: the hero's sentences keep the product small, and a small product would be a small, coarse
 * cut-out. The framing, no-text and reference sentences are added here, so editing the creative part cannot remove
 * them.
 */
fun productAlonePromptFrom(
    creative: String,
    colorWord: String,
    colorHex: String,
    withReference: Boolean = false
): String = productAlonePromptFrom(
    creative = creative,
    colorWord = colorWord,
    colorHex = colorHex,
    reference = photoReference(withReference)
)

/**
 * [productAlonePromptFrom] for what the attached image shows: nothing, a photograph of the product, or the brand's
 * logo.
 */
fun productAlonePromptFrom(
    creative: String,
    colorWord: String,
    colorHex: String,
    reference: PromptReference
): String {
    val composition = "Composition: the product alone, whole and upright, seen from the front, centered and filling " +
        "about two thirds of the frame's height, on a flat background of one pure color, $colorWord ($colorHex), " +
        "lit evenly from edge to edge: no gradient, no texture, no floor line, no shadow, no reflection, no props " +
        "and no other object. Use that color nowhere on the product."
    return sentences(reference, creative, composition).joinToString(" ")
}
