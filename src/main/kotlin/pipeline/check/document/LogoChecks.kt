package io.github.clacy44.creative.pipeline.check.document

import io.github.clacy44.creative.pipeline.check.CheckOutcome
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.check.format
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.render.logo.MIN_SEEN_SHARE
import io.github.clacy44.creative.pipeline.render.logo.flatGroundsUnder
import io.github.clacy44.creative.pipeline.render.logo.worstSeenShare
import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

private const val MIN_LOGO_SIDE_FRACTION = 0.05
private const val MIN_LOGO_HEIGHT_PX = 20.0

internal fun logoMinSize(input: CheckInput): List<CheckOutcome> {
    val a = input.document.artboard
    val limit = max(MIN_LOGO_SIDE_FRACTION * min(a.width, a.height), MIN_LOGO_HEIGHT_PX)
    val logos = input.shown.filterIsInstance<Layer.Logo>()

    if (logos.none { input.metrics(it) != null })
        return listOf(
            notChecked(
                "logo_min_size",
                "The creative has no visible logo to measure, so its size was not checked; see required_content."
            )
        )

    return logos.mapNotNull { layer ->
        val drawn = input.metrics(layer)?.bounds ?: return@mapNotNull null

        if (drawn.height >= limit) null
        else CheckOutcome(
            check = "logo_min_size",
            status = Status.WARNING,
            message = "The logo is ${drawn.height.format()} px tall and should be at least ${limit.format()} px: " +
                "make it larger.",
            layerId = layer.id,
            measured = "${drawn.height.format()} px",
            limit = "${limit.format()} px"
        )
    }.orPass("logo_min_size", "The logo is large enough to read.")
}

/**
 * Warns when most of a logo cannot be seen on the flat color under it (a panel or the page): the share of the logo's
 * own opaque pixels that stand out from that color by at least the contrast ratio the logo ink check names
 * (MIN_INK_CONTRAST in render/LogoReadability.kt) is at most half. A logo with a background of its own is always
 * readable. A logo over a picture or a gradient, one drawn from a file the kit does not describe, and a kit whose logo
 * colors are not known are not measured, and give no outcome: there is no flat ground, or no ink, to measure against.
 */
internal fun logoReadable(input: CheckInput): List<CheckOutcome> {
    val tokens = input.renderContext.tokens
    val measured = input.shown.filterIsInstance<Layer.Logo>().mapNotNull { layer ->
        if (layer.asset != null)
            return@mapNotNull null

        val variant = if (layer.variant in tokens.logos) layer.variant else LogoVariant.PRIMARY
        val ink = tokens.logoInks[variant] ?: return@mapNotNull null
        val drawn = input.metrics(layer)?.bounds ?: return@mapNotNull null
        val below = input.shown.takeWhile { it !== layer }
        val grounds = flatGroundsUnder(below, drawn, tokens) ?: return@mapNotNull null

        layer to worstSeenShare(ink, grounds)
    }
    val unreadable = measured.filter { (_, seen) -> seen < MIN_SEEN_SHARE }.map { (layer, seen) ->
        CheckOutcome(
            check = "logo_readable",
            status = Status.WARNING,
            message = "The logo is drawn in nearly the same color as what it sits on, so most of it cannot be seen: put it on a plate, use a logo version that shows, or change the color behind it.",
            layerId = layer.id,
            measured = "${(seen * 100).format(decimals = 0)} percent of the logo shows",
            limit = "more than ${(MIN_SEEN_SHARE * 100).format(decimals = 0)} percent"
        )
    }

    return if (measured.isEmpty()) {
        emptyList()
    } else {
        unreadable.orPass("logo_readable", "The logo can be read on what it sits on.")
    }
}

// ---- contrast

/**
 * The mean color of the opaque pixels of [image] inside [box], or null when none of its pixels are inside the image.
 */
internal fun meanColor(image: BufferedImage, box: Box): Color? {
    val x0 = max(0, floor(box.x).toInt())
    val y0 = max(0, floor(box.y).toInt())
    val x1 = min(image.width, ceil(box.x + box.width).toInt())
    val y1 = min(image.height, ceil(box.y + box.height).toInt())

    if (x1 <= x0 || y1 <= y0)
        return null

    val pixels = image.getRGB(x0, y0, x1 - x0, y1 - y0, null, 0, x1 - x0)
    var red = 0L
    var green = 0L
    var blue = 0L
    var count = 0
    for (pixel in pixels) {
        if (pixel ushr 24 == 0)
            continue

        red += pixel shr 16 and 0xFF
        green += pixel shr 8 and 0xFF
        blue += pixel and 0xFF
        count++
    }

    if (count == 0)
        return null

    return Color((red / count).toInt(), (green / count).toInt(), (blue / count).toInt())
}

// The color a button or badge's own fill gives the text to sit on, or null when it has no fill that shows: none at all,
// or one that is fully transparent. The caller then measures against the picture behind it.
internal fun fillColor(fill: Fill?, input: CheckInput): Color? = when (fill) {
    null -> null
    is Fill.Solid -> resolveColor(fill.color, input.renderContext.tokens).takeIf { it.alpha > 0 }
    // A gradient has no single color; its stops averaged give the one the text is judged against.
    is Fill.Linear -> {
        val visible = fill.stops
            .filter { it.opacity > 0.0 }
            .map { resolveColor(it.color, input.renderContext.tokens) }
            .filter { it.alpha > 0 }

        visible.takeIf { it.isNotEmpty() }?.let { colors ->
            val red = colors.sumOf { it.red } / colors.size
            val green = colors.sumOf { it.green } / colors.size
            val blue = colors.sumOf { it.blue } / colors.size
            Color(red, green, blue)
        }
    }
}
