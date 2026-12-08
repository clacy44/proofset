package io.github.clacy44.creative.pipeline.check

import io.github.clacy44.creative.pipeline.document.BadgeLayer
import io.github.clacy44.creative.pipeline.document.ColorRef
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.Fill
import io.github.clacy44.creative.pipeline.document.GroupLayer
import io.github.clacy44.creative.pipeline.document.ImageFit
import io.github.clacy44.creative.pipeline.document.ImageLayer
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.LinearFill
import io.github.clacy44.creative.pipeline.document.LinkField
import io.github.clacy44.creative.pipeline.document.LogoLayer
import io.github.clacy44.creative.pipeline.document.LogoVariant
import io.github.clacy44.creative.pipeline.document.SolidFill
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.document.slotSentenceName
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.RenderedDocument
import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.render.color.neededContrast
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.render.draw.accentLineIndex
import io.github.clacy44.creative.pipeline.render.logo.MIN_SEEN_SHARE
import io.github.clacy44.creative.pipeline.render.logo.flatGroundsUnder
import io.github.clacy44.creative.pipeline.render.logo.worstSeenShare
import io.github.clacy44.creative.pipeline.template.layout.spacingOf
import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * How far glyph ink may reach past a layer's box before it is called overflow. Text bounds are the tight ink, which can
 * pass the box by the swing of a descender or an italic overhang, and the renderer pads the ink by half a pixel.
 */
internal const val OVERFLOW_TOLERANCE_EM = 0.25
private const val EDGE_TOLERANCE_PX = 1.0 // the same half-pixel ink padding, for the artboard and safe-area edges
private const val MIN_LOGO_SIDE_FRACTION = 0.05
private const val MIN_LOGO_HEIGHT_PX = 20.0
private const val UPSCALE_WARNING = 1.5

/** The slots and links of a picture a creative can lack: the hero of one photograph, or the backdrop and the product alone. */
private val emptyPictureSlots = setOf("hero", "backdrop", "product")
private val emptyPictureLinks = setOf(LinkField.HERO, LinkField.BACKDROP, LinkField.PRODUCT)

/** What the checks of one creative look at: the document, its pixels, the same pixels without the copy, and the render context. */
internal class CheckInput(
    val doc: CreativeDocument,
    val rendered: RenderedDocument,
    val background: RenderedDocument,
    val ctx: RenderContext,
) {
    private val groups = doc.layers.filterIsInstance<GroupLayer>().associateBy { it.id }

    /** The layers that are drawn: visible themselves and in a visible group, and not fully transparent; groups are not layers to draw. */
    val shown: List<Layer> = doc.layers.filter { layer ->
        val group = layer.groupId?.let { groups[it] }
        layer !is GroupLayer && layer.visible && group?.visible != false && layer.opacity * (group?.opacity ?: 1.0) > 0.0
    }

    val copyLayers: List<Layer> = shown.filter { it is TextLayer || it is CtaLayer || it is BadgeLayer }

    fun metrics(layer: Layer) = rendered.metrics[layer.id]

    fun effectiveOpacity(layer: Layer): Double = layer.opacity * (layer.groupId?.let { groups[it]?.opacity } ?: 1.0)
}

/** The checks of D.5 that read the document and its pixels; Review.kt adds the legal, brand-pixel and generated-image ones. */
internal fun documentChecks(input: CheckInput): List<CheckOutcome> =
    buildList {
        addAll(requiredContent(input))
        addAll(missingImages(input))
        addAll(missingGlyphs(input))
        addAll(textOverflow(input))
        addAll(copySpacing(input))
        addAll(safeArea(input))
        addAll(textContrast(input))
        addAll(logoMinSize(input))
        addAll(logoReadable(input))
        addAll(fontFallback(input))
        addAll(imageResolution(input))
        addAll(layoutDropped(input))
        addAll(textSqueezed(input))
    }

private fun pass(check: String, message: String) = CheckOutcome(check, Status.PASS, message)

private fun List<CheckOutcome>.orPass(check: String, message: String): List<CheckOutcome> =
    ifEmpty { listOf(pass(check, message)) }

// A check that had nothing to measure says so, and never passes: PASS would claim a measurement that was not made.
private fun notChecked(check: String, reason: String, layerId: String? = null) = CheckOutcome(check, Status.NOT_CHECKED, reason, layerId)

internal fun label(layer: Layer): String = "\"${layer.name}\""

// ---- required content, images, glyphs, fonts

internal fun requiredContent(input: CheckInput): List<CheckOutcome> {
    val hasHeadline = input.shown.any {
        it is TextLayer && (it.slot == "headline" || it.link == LinkField.HEADLINE) && it.text.isNotBlank()
    }
    val hasLogo = input.shown.any { it is LogoLayer }
    // The brief's mark lives in the document's origin: the layout engine keeps the line, a person's editing can still hide or delete it.
    // A layer is the legal line by its slot or its link, as the headline is, and has to have words.
    val legalMissing = input.doc.origin?.legalRequired == true &&
        input.shown.none { it is TextLayer && (it.slot == "legal" || it.link == LinkField.LEGAL) && it.text.isNotBlank() }
    val hasPicture = input.shown.any { it is ImageLayer && it.asset.isNotBlank() }
    return buildList {
        if (!hasHeadline) add(CheckOutcome("required_content", Status.BLOCKING, "The creative has no visible headline: add one or show the hidden layer."))
        if (!hasLogo) add(CheckOutcome("required_content", Status.BLOCKING, "The creative has no visible logo: add the logo lockup or show the hidden layer."))
        if (legalMissing) {
            add(
                CheckOutcome(
                    "required_content", Status.BLOCKING,
                    "The brief marks the legal line required and this creative does not show it: show the hidden layer or add the line back.",
                    input.doc.layers.firstOrNull { it is TextLayer && (it.slot == "legal" || it.link == LinkField.LEGAL) }?.id,
                ),
            )
        }
        // A text-only creative can be intended, so this warns and does not block; a picture that could not be loaded is missing_image.
        if (!hasPicture) {
            val emptyHero = input.doc.layers.firstOrNull { it is ImageLayer && (it.slot in emptyPictureSlots || it.link in emptyPictureLinks) && it.asset.isBlank() }
            add(CheckOutcome("required_content", Status.WARNING, "The creative shows no picture: add one, or approve it as it is if that is intended.", emptyHero?.id))
        }
    }.orPass("required_content", "A headline, a logo and a picture are present.")
}

internal fun missingImages(input: CheckInput): List<CheckOutcome> = input.shown.mapNotNull { layer ->
    val missing = when (layer) {
        is ImageLayer -> input.ctx.images.image(layer.asset) == null
        is LogoLayer -> logoRef(layer, input.ctx)?.let { input.ctx.images.image(it) } == null
        else -> false
    }
    if (!missing) null
    else CheckOutcome(
        "missing_image", Status.BLOCKING,
        "The picture for ${label(layer)} could not be loaded: choose another image or upload the file again.", layer.id,
    )
}.orPass("missing_image", "Every picture loaded.")

private fun logoRef(layer: LogoLayer, ctx: RenderContext): String? =
    layer.asset ?: ctx.tokens.logos[layer.variant] ?: ctx.tokens.logos[LogoVariant.PRIMARY]

internal fun missingGlyphs(input: CheckInput): List<CheckOutcome> = input.copyLayers.mapNotNull { layer ->
    if (input.metrics(layer)?.text?.missingGlyphs != true) null
    else CheckOutcome(
        "missing_glyphs", Status.BLOCKING,
        "The font of ${label(layer)} cannot draw every character in it: choose a font that has them or change the text.", layer.id,
    )
}.orPass("missing_glyphs", "Every character can be drawn.")

internal fun fontFallback(input: CheckInput): List<CheckOutcome> = input.copyLayers.mapNotNull { layer ->
    if (input.metrics(layer)?.text?.fontFallback != true) null
    else CheckOutcome(
        "font_fallback", Status.WARNING,
        "The font of ${label(layer)} is not installed, so Inter was used instead: choose one of the brand's fonts.", layer.id,
    )
}.orPass("font_fallback", "Every font was found.")

// ---- geometry: overflow and safe area

/** [box] turned by [layer]'s rotation about the center of the layer's box: the box that holds the turned corners. */
internal fun turnedBounds(box: Box, layer: Layer): Box {
    if (layer.rotation == 0.0) return box
    val cx = layer.x + layer.width / 2
    val cy = layer.y + layer.height / 2
    val angle = Math.toRadians(layer.rotation)
    val cos = cos(angle)
    val sin = sin(angle)
    val corners = listOf(box.x to box.y, box.x + box.width to box.y, box.x to box.y + box.height, box.x + box.width to box.y + box.height)
        .map { (x, y) -> (cx + (x - cx) * cos - (y - cy) * sin) to (cy + (x - cx) * sin + (y - cy) * cos) }
    val x0 = corners.minOf { it.first }
    val y0 = corners.minOf { it.second }
    return Box(x0, y0, corners.maxOf { it.first } - x0, corners.maxOf { it.second } - y0)
}

internal fun textOverflow(input: CheckInput): List<CheckOutcome> {
    val artboard = input.doc.artboard
    if (input.copyLayers.none { input.metrics(it)?.text != null }) {
        return listOf(notChecked("text_overflow", "The creative has no text to measure, so overflow was not checked."))
    }
    return input.copyLayers.mapNotNull { layer ->
        val m = input.metrics(layer) ?: return@mapNotNull null
        val text = m.text ?: return@mapNotNull null
        val tolerance = OVERFLOW_TOLERANCE_EM * text.fontSize
        val b = m.bounds
        val outsideBox = b.x < layer.x - tolerance || b.y < layer.y - tolerance ||
            b.x + b.width > layer.x + layer.width + tolerance || b.y + b.height > layer.y + layer.height + tolerance
        if (!text.overflow && !outsideBox) return@mapNotNull null
        val turned = turnedBounds(b, layer)
        val offArtboard = turned.x < -EDGE_TOLERANCE_PX || turned.y < -EDGE_TOLERANCE_PX ||
            turned.x + turned.width > artboard.width + EDGE_TOLERANCE_PX || turned.y + turned.height > artboard.height + EDGE_TOLERANCE_PX
        CheckOutcome(
            "text_overflow", if (offArtboard) Status.BLOCKING else Status.WARNING,
            if (offArtboard) "The text of ${label(layer)} runs off the artboard: shorten it or make the text smaller."
            else "The text of ${label(layer)} does not fit its box: shorten it, make the text smaller or enlarge the box.",
            layer.id,
            measured = "${text.lines} line(s) at ${text.fontSize.format()} px", limit = "inside ${layer.width.format(0)} x ${layer.height.format(0)} px",
        )
    }.orPass("text_overflow", "All text fits its box.")
}

// ---- spacing between the pieces of copy

private val copySlots = setOf("eyebrow", "headline", "subheadline", "cta", "legal")
private val copyLinks = setOf(LinkField.EYEBROW, LinkField.HEADLINE, LinkField.SUBHEADLINE, LinkField.CTA, LinkField.LEGAL)

/**
 * Two pieces of the layout's copy (eyebrow, headline, sub-line, button, legal line), each drawn where its ink or button lies, must not overlap, which blocks,
 * and should be as far apart as the layout rules keep them (the clearance of pipeline/template/OverlapRules.kt), which warns. The outcome names the lower of the two.
 * Copy a person added, a badge and the logo are not pieces of the layout's copy.
 */
internal fun copySpacing(input: CheckInput): List<CheckOutcome> {
    val u = min(input.doc.artboard.width, input.doc.artboard.height).toDouble()
    val pieces = input.copyLayers.filter { (it is TextLayer || it is CtaLayer) && (it.slot in copySlots || it.link in copyLinks) }.mapNotNull { layer ->
        input.metrics(layer)?.bounds?.takeIf { it.width > 0.0 && it.height > 0.0 }?.let { layer to turnedBounds(it, layer) }
    }
    return buildList {
        for (i in pieces.indices) for (j in i + 1 until pieces.size) {
            val (first, a) = pieces[i]
            val (second, b) = pieces[j]
            val spacing = spacingOf(a, b, u)
            if (spacing.gap >= spacing.needed) continue
            val lower = if (b.y >= a.y) second else first
            val upper = if (lower === second) first else second
            val overlap = spacing.gap < 0.0
            add(
                CheckOutcome(
                    "copy_spacing", if (overlap) Status.BLOCKING else Status.WARNING,
                    if (overlap) "${label(lower)} overlaps ${label(upper)}: move them apart, shorten the text or make it smaller."
                    else "${label(lower)} is only ${spacing.gap.format()} px from ${label(upper)}, closer than the ${spacing.needed.format()} px the layout keeps between copy: move them apart.",
                    lower.id,
                    measured = if (overlap) "overlaps by ${(-spacing.gap).format()} px" else "${spacing.gap.format()} px apart", limit = "${spacing.needed.format()} px apart",
                ),
            )
        }
    }.orPass("copy_spacing", "No two pieces of copy overlap or touch.")
}

internal fun safeArea(input: CheckInput): List<CheckOutcome> {
    val artboard = input.doc.artboard
    val s = artboard.safeArea
    val inset = Box(s.left, s.top, artboard.width - s.left - s.right, artboard.height - s.top - s.bottom)
    return input.shown.filter { it is TextLayer || it is CtaLayer || it is LogoLayer || it is BadgeLayer }.mapNotNull { layer ->
        val m = input.metrics(layer) ?: return@mapNotNull null
        if (m.bounds.width <= 0.0 || m.bounds.height <= 0.0) return@mapNotNull null
        val t = turnedBounds(m.bounds, layer)
        fun leaves(limit: Box, by: Double) = t.x < limit.x - by || t.y < limit.y - by ||
            t.x + t.width > limit.x + limit.width + by || t.y + t.height > limit.y + limit.height + by
        val whole = Box(0.0, 0.0, artboard.width.toDouble(), artboard.height.toDouble())
        when {
            leaves(whole, EDGE_TOLERANCE_PX) -> CheckOutcome(
                "safe_area", Status.BLOCKING,
                "${label(layer)} extends past the edge of the artboard: move it inside.", layer.id,
            )
            leaves(inset, EDGE_TOLERANCE_PX) -> CheckOutcome(
                "safe_area", Status.WARNING,
                "${label(layer)} is outside the safe area: move it inward, or accept that a platform may cover it.", layer.id,
            )
            else -> null
        }
    }.orPass("safe_area", "Copy and logo are inside the safe area.")
}

internal fun logoMinSize(input: CheckInput): List<CheckOutcome> {
    val a = input.doc.artboard
    val limit = max(MIN_LOGO_SIDE_FRACTION * min(a.width, a.height), MIN_LOGO_HEIGHT_PX)
    val logos = input.shown.filterIsInstance<LogoLayer>()
    if (logos.none { input.metrics(it) != null }) {
        return listOf(notChecked("logo_min_size", "The creative has no visible logo to measure, so its size was not checked; see required_content."))
    }
    return logos.mapNotNull { layer ->
        val drawn = input.metrics(layer)?.bounds ?: return@mapNotNull null
        if (drawn.height >= limit) null
        else CheckOutcome(
            "logo_min_size", Status.WARNING,
            "The logo is ${drawn.height.format()} px tall and should be at least ${limit.format()} px: make it larger.", layer.id,
            measured = "${drawn.height.format()} px", limit = "${limit.format()} px",
        )
    }.orPass("logo_min_size", "The logo is large enough to read.")
}

/**
 * Warns when most of a logo cannot be seen on the flat color under it (a panel or the page): the share of the logo's own opaque pixels that
 * stand out from that color by at least the contrast ratio the logo ink check names (MIN_INK_CONTRAST in render/LogoReadability.kt) is at most half.
 * A logo with a background of its own is always readable. A logo over a picture or a gradient, one drawn from a file the kit does not describe,
 * and a kit whose logo colors are not known are not measured, and give no outcome: there is no flat ground, or no ink, to measure against.
 */
internal fun logoReadable(input: CheckInput): List<CheckOutcome> {
    val tokens = input.ctx.tokens
    val measured = input.shown.filterIsInstance<LogoLayer>().mapNotNull { layer ->
        if (layer.asset != null) return@mapNotNull null
        val ink = tokens.logoInks[if (layer.variant in tokens.logos) layer.variant else LogoVariant.PRIMARY] ?: return@mapNotNull null
        val drawn = input.metrics(layer)?.bounds ?: return@mapNotNull null
        val grounds = flatGroundsUnder(input.shown.takeWhile { it !== layer }, drawn, tokens) ?: return@mapNotNull null
        layer to worstSeenShare(ink, grounds)
    }
    val unreadable = measured.filter { (_, seen) -> seen < MIN_SEEN_SHARE }.map { (layer, seen) ->
        CheckOutcome(
            "logo_readable", Status.WARNING,
            "The logo is drawn in nearly the same color as what it sits on, so most of it cannot be seen: put it on a plate, use a logo version that shows, or change the color behind it.",
            layer.id, measured = "${(seen * 100).format(0)} percent of the logo shows", limit = "more than ${(MIN_SEEN_SHARE * 100).format(0)} percent",
        )
    }
    return if (measured.isEmpty()) emptyList() else unreadable.orPass("logo_readable", "The logo can be read on what it sits on.")
}

// ---- contrast

/** The mean color of the opaque pixels of [image] inside [box], or null when none of its pixels are inside the image. */
internal fun meanColor(image: BufferedImage, box: Box): Color? {
    val x0 = max(0, floor(box.x).toInt())
    val y0 = max(0, floor(box.y).toInt())
    val x1 = min(image.width, kotlin.math.ceil(box.x + box.width).toInt())
    val y1 = min(image.height, kotlin.math.ceil(box.y + box.height).toInt())
    if (x1 <= x0 || y1 <= y0) return null
    val pixels = image.getRGB(x0, y0, x1 - x0, y1 - y0, null, 0, x1 - x0)
    var red = 0L
    var green = 0L
    var blue = 0L
    var count = 0
    for (pixel in pixels) {
        if (pixel ushr 24 == 0) continue
        red += pixel shr 16 and 0xFF
        green += pixel shr 8 and 0xFF
        blue += pixel and 0xFF
        count++
    }
    if (count == 0) return null
    return Color((red / count).toInt(), (green / count).toInt(), (blue / count).toInt())
}

// The color a button or badge's own fill gives the text to sit on, or null when it has no fill that shows: none at all, or one that
// is fully transparent. The caller then measures against the picture behind it.
private fun fillColor(fill: Fill?, input: CheckInput): Color? = when (fill) {
    null -> null
    is SolidFill -> resolveColor(fill.color, input.ctx.tokens).takeIf { it.alpha > 0 }
    // A gradient has no single color; its stops averaged give the one the text is judged against.
    is LinearFill -> fill.stops.filter { it.opacity > 0.0 }.map { resolveColor(it.color, input.ctx.tokens) }.filter { it.alpha > 0 }
        .takeIf { it.isNotEmpty() }?.let { colors ->
            Color(colors.sumOf { it.red } / colors.size, colors.sumOf { it.green } / colors.size, colors.sumOf { it.blue } / colors.size)
        }
}

internal fun textContrast(input: CheckInput): List<CheckOutcome> {
    if (input.copyLayers.none { input.metrics(it)?.text != null }) {
        return listOf(notChecked("text_contrast", "The creative has no text to measure, so contrast was not checked."))
    }
    return textContrastOf(input)
}

private fun textContrastOf(input: CheckInput): List<CheckOutcome> =
    input.copyLayers.flatMap { layer -> listOfNotNull(textContrastOutcome(input, layer), accentContrastOutcome(input, layer)) }
        .orPass("text_contrast", "All copy is readable against its background.")

private fun textContrastOutcome(input: CheckInput, layer: Layer): CheckOutcome? {
    val m = input.metrics(layer) ?: return null
    val tokens = input.ctx.tokens
    val (foreground: ColorRef, behind: Color?, weight: Int) = when (layer) {
        is TextLayer -> Triple(layer.color, meanColor(input.background.image, m.bounds), layer.font.weight)
        is CtaLayer -> Triple(layer.textColor, fillColor(layer.fill, input) ?: meanColor(input.background.image, m.bounds), layer.font.weight)
        // A badge or button with no fill of its own sits on what is behind it, so it is measured against that.
        is BadgeLayer -> Triple(layer.textColor, fillColor(layer.fill, input) ?: meanColor(input.background.image, m.bounds), layer.font.weight)
        else -> return null
    }
    val size = m.text?.fontSize ?: return null
    if (behind == null) {
        return CheckOutcome(
            "text_contrast", Status.WARNING,
            "There are no background pixels under ${label(layer)} to measure its contrast against: move it onto the artboard.", layer.id,
        )
    }
    val needed = neededContrast(size, weight)
    val ratio = contrastRatio(resolveColor(foreground, tokens), behind)
    return if (ratio >= needed) null
    else CheckOutcome(
        "text_contrast", Status.WARNING,
        "The text of ${label(layer)} has contrast ${ratio.format()} to 1 against what it sits on and needs ${needed.format()}: " +
            "change its color or put it on a panel.",
        layer.id, measured = "${ratio.format()} to 1", limit = "${needed.format()} to 1",
    )
}

/** The second outcome of a text whose accent line is drawn: the accent color against what the text sits on, by the rule the text itself is held to. */
private fun accentContrastOutcome(input: CheckInput, layer: Layer): CheckOutcome? {
    val accent = (layer as? TextLayer)?.accent ?: return null
    val m = input.metrics(layer) ?: return null
    val text = m.text ?: return null
    if (accentLineIndex(text.lineWidths, accent.line) == null) return null
    val behind = meanColor(input.background.image, m.bounds) ?: return null
    val needed = neededContrast(text.fontSize, layer.font.weight)
    val ratio = contrastRatio(resolveColor(accent.color, input.ctx.tokens), behind)
    return if (ratio >= needed) null
    else CheckOutcome(
        "text_contrast", Status.WARNING,
        "The accent line of ${label(layer)} has contrast ${ratio.format()} to 1 against what it sits on and needs ${needed.format()}: change the accent color or remove the accent.",
        layer.id, measured = "${ratio.format()} to 1", limit = "${needed.format()} to 1",
    )
}

// ---- image resolution

internal fun imageResolution(input: CheckInput): List<CheckOutcome> {
    val pictures = input.shown.filterIsInstance<ImageLayer>()
    if (pictures.isEmpty()) return listOf(notChecked("image_resolution", "The creative has no picture to measure, so resolution was not checked."))
    return pictures.flatMap { imageResolutionOf(input, it) }.orPass("image_resolution", "Every picture has enough pixels.")
}

private fun imageResolutionOf(input: CheckInput, layer: ImageLayer): List<CheckOutcome> = listOfNotNull(run {
    val image = input.ctx.images.image(layer.asset)
        // The picture is reported as missing_image; here it is only said that its resolution could not be measured.
        ?: return@run notChecked("image_resolution", "The picture in ${label(layer)} did not load, so its resolution was not checked.", layer.id)
    val iw = image.width.toDouble()
    val ih = image.height.toDouble()
    // Drawn pixels per source pixel: how much the picture is enlarged.
    val enlargement = when (layer.fit) {
        ImageFit.COVER -> max(layer.width / iw, layer.height / ih) * layer.crop.zoom.coerceAtLeast(1.0)
        ImageFit.CONTAIN -> min(layer.width / iw, layer.height / ih)
    }
    val measured = "${enlargement.format(2)}x"
    when {
        enlargement > UPSCALE_WARNING -> CheckOutcome(
            "image_resolution", Status.WARNING,
            "The picture in ${label(layer)} is enlarged ${enlargement.format()} times and will look soft: use a larger image.", layer.id,
            measured = measured, limit = "${UPSCALE_WARNING.format()}x",
        )
        enlargement > 1.0 -> CheckOutcome(
            "image_resolution", Status.INFO,
            "The picture in ${label(layer)} is enlarged ${enlargement.format()} times: acceptable, but a larger image would be sharper.", layer.id,
            measured = measured, limit = "1.0x",
        )
        else -> null
    }
})

// ---- what the layout left out

internal fun layoutDropped(input: CheckInput): List<CheckOutcome> =
    input.doc.origin?.dropped.orEmpty().map { dropped ->
        CheckOutcome("layout_dropped", Status.INFO, "${slotSentenceName(dropped.slot).capitalized()} was left out: ${dropped.reason}.", dropped.slot)
    }.orPass("layout_dropped", "Nothing was left out of the layout.")

// ---- what the layout had to make smaller than its own minimum

private fun String.capitalized() = replaceFirstChar { it.uppercase() }

internal fun textSqueezed(input: CheckInput): List<CheckOutcome> =
    input.doc.origin?.squeezed.orEmpty().map { squeezed ->
        // Template layers carry their slot's name as id; a layer the user renamed or removed leaves the slot's name to point at.
        val layerId = input.doc.layers.firstOrNull { it.slot == squeezed.slot }?.id ?: squeezed.slot
        CheckOutcome(
            "text_squeezed", Status.WARNING,
            "${slotSentenceName(squeezed.slot).capitalized()} was reduced to ${squeezed.size.format()} px to fit this size " +
                "(the layout's minimum is ${squeezed.minimum.format()} px). Shorten the copy or edit this size by hand.",
            layerId, measured = "${squeezed.size.format()} px", limit = "${squeezed.minimum.format()} px",
        )
    }.orPass("text_squeezed", "No text was reduced below the layout's minimum.")
