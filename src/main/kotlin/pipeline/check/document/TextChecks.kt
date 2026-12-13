package io.github.clacy44.creative.pipeline.check.document

import io.github.clacy44.creative.pipeline.check.CheckOutcome
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.check.format
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.slotSentenceName
import io.github.clacy44.creative.pipeline.document.style.ColorRef
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.render.color.neededContrast
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.render.draw.accentLineIndex
import io.github.clacy44.creative.pipeline.template.layout.spacingOf
import java.awt.Color
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

// ---- geometry: overflow and safe area

/** [box] turned by [layer]'s rotation about the center of the layer's box: the box that holds the turned corners. */
internal fun turnedBounds(box: Box, layer: Layer): Box {
    if (layer.rotation == 0.0)
        return box

    val cx = layer.x + layer.width / 2
    val cy = layer.y + layer.height / 2
    val angle = Math.toRadians(layer.rotation)
    val cos = cos(angle)
    val sin = sin(angle)
    val right = box.x + box.width
    val bottom = box.y + box.height
    val corners = listOf(box.x to box.y, right to box.y, box.x to bottom, right to bottom)
        .map { (x, y) -> (cx + (x - cx) * cos - (y - cy) * sin) to (cy + (x - cx) * sin + (y - cy) * cos) }
    val x0 = corners.minOf { (cornerX, _) -> cornerX }
    val y0 = corners.minOf { (_, cornerY) -> cornerY }
    val x1 = corners.maxOf { (cornerX, _) -> cornerX }
    val y1 = corners.maxOf { (_, cornerY) -> cornerY }

    return Box(
        x = x0,
        y = y0,
        width = x1 - x0,
        height = y1 - y0
    )
}

internal fun textOverflow(input: CheckInput): List<CheckOutcome> {
    val artboard = input.document.artboard

    if (input.copyLayers.none { input.metrics(it)?.text != null })
        return listOf(notChecked("text_overflow", "The creative has no text to measure, so overflow was not checked."))

    return input.copyLayers.mapNotNull { layer ->
        val m = input.metrics(layer) ?: return@mapNotNull null
        val text = m.text ?: return@mapNotNull null

        val tolerance = OVERFLOW_TOLERANCE_EM * text.fontSize
        val b = m.bounds

        val outsideBox =
            b.x < layer.x - tolerance ||
            b.y < layer.y - tolerance ||
            b.x + b.width > layer.x + layer.width + tolerance ||
            b.y + b.height > layer.y + layer.height + tolerance

        if (!text.overflow && !outsideBox)
            return@mapNotNull null

        val turned = turnedBounds(b, layer)
        val pastTopLeft = turned.x < -EDGE_TOLERANCE_PX || turned.y < -EDGE_TOLERANCE_PX
        val pastBottomRight =
            turned.x + turned.width > artboard.width + EDGE_TOLERANCE_PX ||
            turned.y + turned.height > artboard.height + EDGE_TOLERANCE_PX
        val offArtboard = pastTopLeft || pastBottomRight
        val status = if (offArtboard) Status.BLOCKING else Status.WARNING
        val message = if (offArtboard) {
            "The text of ${label(layer)} runs off the artboard: shorten it or make the text smaller."
        } else {
            "The text of ${label(layer)} does not fit its box: shorten it, make the text smaller or enlarge the box."
        }

        CheckOutcome(
            check = "text_overflow",
            status = status,
            message = message,
            layerId = layer.id,
            measured = "${text.lines} line(s) at ${text.fontSize.format()} px",
            limit = "inside ${layer.width.format(decimals = 0)} x ${layer.height.format(decimals = 0)} px"
        )
    }.orPass("text_overflow", "All text fits its box.")
}

/**
 * Two pieces of the layout's copy (eyebrow, headline, sub-line, button, legal line), each drawn where its ink or button
 * lies, must not overlap, which blocks, and should be as far apart as the layout rules keep them (the clearance of
 * pipeline/template/OverlapRules.kt), which warns. The outcome names the lower of the two. Copy a person added, a badge
 * and the logo are not pieces of the layout's copy.
 */
internal fun copySpacing(input: CheckInput): List<CheckOutcome> {
    val u = min(input.document.artboard.width, input.document.artboard.height).toDouble()
    val pieces = input.copyLayers
        .filter { (it is Layer.Text || it is Layer.Cta) && (it.slot in copySlots || it.link in copyLinks) }
        .mapNotNull { layer ->
            val bounds = input.metrics(layer)?.bounds?.takeIf { it.width > 0.0 && it.height > 0.0 }
            bounds?.let { layer to turnedBounds(it, layer) }
        }

    return buildList {
        for (i in pieces.indices) {
            for (j in i + 1 until pieces.size) {
                val (first, a) = pieces[i]
                val (second, b) = pieces[j]
                val spacing = spacingOf(a, b, u)

                if (spacing.gap >= spacing.needed)
                    continue

                val lower = if (b.y >= a.y) second else first
                val upper = if (lower === second) first else second
                val overlap = spacing.gap < 0.0
                val status = if (overlap) Status.BLOCKING else Status.WARNING

                val message = if (overlap) {
                    "${label(lower)} overlaps ${label(upper)}: move them apart, shorten the text or make it smaller."
                } else {
                    "${label(lower)} is only ${spacing.gap.format()} px from ${label(upper)}, closer than the " +
                        "${spacing.needed.format()} px the layout keeps between copy: move them apart."
                }

                val measured = if (overlap) {
                    "overlaps by ${(-spacing.gap).format()} px"
                } else {
                    "${spacing.gap.format()} px apart"
                }

                add(
                    CheckOutcome(
                        check = "copy_spacing",
                        status = status,
                        message = message,
                        layerId = lower.id,
                        measured = measured,
                        limit = "${spacing.needed.format()} px apart"
                    )
                )
            }
        }
    }.orPass("copy_spacing", "No two pieces of copy overlap or touch.")
}

internal fun textContrast(input: CheckInput): List<CheckOutcome> {
    if (input.copyLayers.none { input.metrics(it)?.text != null })
        return listOf(notChecked("text_contrast", "The creative has no text to measure, so contrast was not checked."))

    return textContrastOf(input)
}

private fun textContrastOf(input: CheckInput): List<CheckOutcome> =
    input.copyLayers
        .flatMap { layer -> listOfNotNull(textContrastOutcome(input, layer), accentContrastOutcome(input, layer)) }
        .orPass("text_contrast", "All copy is readable against its background.")

private fun textContrastOutcome(input: CheckInput, layer: Layer): CheckOutcome? {
    val m = input.metrics(layer) ?: return null
    val tokens = input.renderContext.tokens

    val (foreground: ColorRef, behind: Color?, weight: Int) = when (layer) {
        is Layer.Text -> Triple(layer.color, meanColor(input.background.image, m.bounds), layer.font.weight)
        is Layer.Cta -> {
            Triple(
                layer.textColor,
                fillColor(layer.fill, input) ?: meanColor(input.background.image, m.bounds),
                layer.font.weight
            )
        }
        // A badge or button with no fill of its own sits on what is behind it, so it is measured against that.
        is Layer.Badge -> {
            Triple(
                layer.textColor,
                fillColor(layer.fill, input) ?: meanColor(input.background.image, m.bounds),
                layer.font.weight
            )
        }
        else -> return null
    }

    val size = m.text?.fontSize ?: return null

    if (behind == null) {
        return CheckOutcome(
            check = "text_contrast",
            status = Status.WARNING,
            message = "There are no background pixels under ${label(layer)} to measure its contrast against: move it onto the artboard.",
            layerId = layer.id
        )
    }

    val needed = neededContrast(size, weight)
    val ratio = contrastRatio(resolveColor(foreground, tokens), behind)

    return if (ratio >= needed) null
    else CheckOutcome(
        check = "text_contrast",
        status = Status.WARNING,
        message = "The text of ${label(layer)} has contrast ${ratio.format()} to 1 against what it sits on and needs ${needed.format()}: change its color or put it on a panel.",
        layerId = layer.id,
        measured = "${ratio.format()} to 1",
        limit = "${needed.format()} to 1"
    )
}

/**
 * The second outcome of a text whose accent line is drawn: the accent color against what the text sits on, by the rule
 * the text itself is held to.
 */
private fun accentContrastOutcome(input: CheckInput, layer: Layer): CheckOutcome? {
    val accent = (layer as? Layer.Text)?.accent ?: return null
    val m = input.metrics(layer) ?: return null
    val text = m.text ?: return null

    if (accentLineIndex(text.lineWidths, accent.line) == null)
        return null

    val behind = meanColor(input.background.image, m.bounds) ?: return null

    val needed = neededContrast(text.fontSize, layer.font.weight)
    val ratio = contrastRatio(resolveColor(accent.color, input.renderContext.tokens), behind)

    return if (ratio >= needed) null
    else CheckOutcome(
        check = "text_contrast",
        status = Status.WARNING,
        message = "The accent line of ${label(layer)} has contrast ${ratio.format()} to 1 against what it sits on and needs ${needed.format()}: change the accent color or remove the accent.",
        layerId = layer.id,
        measured = "${ratio.format()} to 1",
        limit = "${needed.format()} to 1"
    )
}

// ---- what the layout had to make smaller than its own minimum

internal fun String.capitalized() = replaceFirstChar { it.uppercase() }

internal fun textSqueezed(input: CheckInput): List<CheckOutcome> =
    input.document.origin?.squeezed.orEmpty().map { squeezed ->
        // Template layers carry their slot's name as id; a layer the user renamed or removed leaves the slot's name to
        // point at.
        val layerId = input.document.layers.firstOrNull { it.slot == squeezed.slot }?.id ?: squeezed.slot
        val message = """
                ${slotSentenceName(squeezed.slot).capitalized()} was reduced to ${squeezed.size.format()} px
                to fit this size (the layout's minimum is ${squeezed.minimum.format()} px).
                Shorten the copy or edit this size by hand.
            """.trimIndent()

        CheckOutcome(
            check = "text_squeezed",
            status = Status.WARNING,
            message = message,
            layerId = layerId,
            measured = "${squeezed.size.format()} px",
            limit = "${squeezed.minimum.format()} px"
        )
    }.orPass("text_squeezed", "No text was reduced below the layout's minimum.")
