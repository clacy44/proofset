package io.github.clacy44.creative.pipeline.check.document

import io.github.clacy44.creative.pipeline.check.CheckOutcome
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.slotSentenceName
import io.github.clacy44.creative.pipeline.document.style.LinkField
import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.RenderContext

internal const val EDGE_TOLERANCE_PX = 1.0 // the same half-pixel ink padding, for the artboard and safe-area edges

/**
 * The slots and links of a picture a creative can lack: the hero of one photograph, or the backdrop and the product
 * alone.
 */
private val emptyPictureSlots = setOf("hero", "backdrop", "product")
private val emptyPictureLinks = setOf(LinkField.HERO, LinkField.BACKDROP, LinkField.PRODUCT)

// ---- required content, images, glyphs, fonts

internal fun requiredContent(input: CheckInput): List<CheckOutcome> {
    val hasHeadline = input.shown.any {
        it is Layer.Text && (it.slot == "headline" || it.link == LinkField.HEADLINE) && it.text.isNotBlank()
    }
    val hasLogo = input.shown.any { it is Layer.Logo }

    // The brief's mark lives in the document's origin: the layout engine keeps the line, a person's editing can still
    // hide or delete it. A layer is the legal line by its slot or its link, as the headline is, and has to have words.
    val legalMissing = input.document.origin?.legalRequired == true &&
        input.shown.none {
            it is Layer.Text && (it.slot == "legal" || it.link == LinkField.LEGAL) && it.text.isNotBlank()
        }
    val hasPicture = input.shown.any { it is Layer.Image && it.asset.isNotBlank() }

    return buildList {
        if (!hasHeadline) {
            add(
                CheckOutcome(
                    check = "required_content",
                    status = Status.BLOCKING,
                    message = "The creative has no visible headline: add one or show the hidden layer."
                )
            )
        }
        if (!hasLogo) {
            add(
                CheckOutcome(
                    check = "required_content",
                    status = Status.BLOCKING,
                    message = "The creative has no visible logo: add the logo lockup or show the hidden layer."
                )
            )
        }
        if (legalMissing) {
            val legalLayer = input.document.layers.firstOrNull {
                it is Layer.Text && (it.slot == "legal" || it.link == LinkField.LEGAL)
            }
            add(
                CheckOutcome(
                    check = "required_content",
                    status = Status.BLOCKING,
                    message = "The brief marks the legal line required and this creative does not show it: " +
                        "show the hidden layer or add the line back.",
                    layerId = legalLayer?.id
                )
            )
        }

        // A text-only creative can be intended, so this warns and does not block; a picture that could not be loaded is
        // missing_image.
        if (!hasPicture) {
            val emptyHero = input.document.layers.firstOrNull {
                it is Layer.Image && (it.slot in emptyPictureSlots || it.link in emptyPictureLinks) &&
                    it.asset.isBlank()
            }
            add(
                CheckOutcome(
                    check = "required_content",
                    status = Status.WARNING,
                    message = "The creative shows no picture: add one, or approve it as it is if that is intended.",
                    layerId = emptyHero?.id
                )
            )
        }
    }.orPass("required_content", "A headline, a logo and a picture are present.")
}

internal fun missingImages(input: CheckInput): List<CheckOutcome> = input.shown.mapNotNull { layer ->
    val missing = when (layer) {
        is Layer.Image -> input.renderContext.images.image(layer.asset) == null
        is Layer.Logo -> logoRef(layer, input.renderContext)?.let { input.renderContext.images.image(it) } == null
        else -> false
    }

    if (!missing) null
    else CheckOutcome(
        check = "missing_image",
        status = Status.BLOCKING,
        message = "The picture for ${label(layer)} could not be loaded: choose another image or upload the file again.",
        layerId = layer.id
    )
}.orPass("missing_image", "Every picture loaded.")

private fun logoRef(layer: Layer.Logo, renderContext: RenderContext): String? =
    layer.asset ?: renderContext.tokens.logos[layer.variant] ?: renderContext.tokens.logos[LogoVariant.PRIMARY]

internal fun missingGlyphs(input: CheckInput): List<CheckOutcome> = input.copyLayers.mapNotNull { layer ->
    if (input.metrics(layer)?.text?.missingGlyphs != true) null
    else CheckOutcome(
        check = "missing_glyphs",
        status = Status.BLOCKING,
        message = "The font of ${label(layer)} cannot draw every character in it: " +
            "choose a font that has them or change the text.",
        layerId = layer.id
    )
}.orPass("missing_glyphs", "Every character can be drawn.")

internal fun fontFallback(input: CheckInput): List<CheckOutcome> = input.copyLayers.mapNotNull { layer ->
    if (input.metrics(layer)?.text?.fontFallback != true) null
    else CheckOutcome(
        check = "font_fallback",
        status = Status.WARNING,
        message = "The font of ${label(layer)} is not installed, so Inter was used instead: " +
            "choose one of the brand's fonts.",
        layerId = layer.id
    )
}.orPass("font_fallback", "Every font was found.")

// ---- spacing between the pieces of copy

internal val copySlots = setOf("eyebrow", "headline", "subheadline", "cta", "legal")
internal val copyLinks =
    setOf(LinkField.EYEBROW, LinkField.HEADLINE, LinkField.SUBHEADLINE, LinkField.CTA, LinkField.LEGAL)

internal fun safeArea(input: CheckInput): List<CheckOutcome> {
    val artboard = input.document.artboard
    val s = artboard.safeArea
    val inset = Box(
        x = s.left,
        y = s.top,
        width = artboard.width - s.left - s.right,
        height = artboard.height - s.top - s.bottom
    )

    return input.shown
        .filter { it is Layer.Text || it is Layer.Cta || it is Layer.Logo || it is Layer.Badge }
        .mapNotNull { layer ->
            val m = input.metrics(layer) ?: return@mapNotNull null
            if (m.bounds.width <= 0.0 || m.bounds.height <= 0.0) return@mapNotNull null

            val t = turnedBounds(m.bounds, layer)
            fun leaves(limit: Box, by: Double) = t.x < limit.x - by || t.y < limit.y - by ||
                t.x + t.width > limit.x + limit.width + by || t.y + t.height > limit.y + limit.height + by
            val whole = Box(
                x = 0.0,
                y = 0.0,
                width = artboard.width.toDouble(),
                height = artboard.height.toDouble()
            )

            when {
                leaves(whole, EDGE_TOLERANCE_PX) -> CheckOutcome(
                    check = "safe_area",
                    status = Status.BLOCKING,
                    message = "${label(layer)} extends past the edge of the artboard: move it inside.",
                    layerId = layer.id
                )
                leaves(inset, EDGE_TOLERANCE_PX) -> CheckOutcome(
                    check = "safe_area",
                    status = Status.WARNING,
                    message = "${label(layer)} is outside the safe area: move it inward, " +
                        "or accept that a platform may cover it.",
                    layerId = layer.id
                )
                else -> null
            }
        }
        .orPass("safe_area", "Copy and logo are inside the safe area.")
}

// ---- what the layout left out

internal fun layoutDropped(input: CheckInput): List<CheckOutcome> =
    input.document.origin?.dropped.orEmpty().map { dropped ->
        CheckOutcome(
            check = "layout_dropped",
            status = Status.INFO,
            message = "${slotSentenceName(dropped.slot).capitalized()} was left out: ${dropped.reason}.",
            layerId = dropped.slot
        )
    }.orPass("layout_dropped", "Nothing was left out of the layout.")
