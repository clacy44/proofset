package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import kotlin.math.max
import kotlin.math.min

/**
 * How far, as a share of the artboard's shorter side and never under one pixel, a plate may overhang the picture's window, or reach into
 * it, and still count as lying wholly off it or wholly on it. The builder places the logo's plate by pixels, so a plate that sits against
 * the window's edge, or is a hair over it from rounding, is not across it; a plate that is a visible part on and a part off is.
 */
internal const val PLATE_EDGE_TOLERANCE = 0.004

/** The slot of the layer behind a logo that cannot be read on its ground (LayoutLogo.kt). */
private const val PLATE_SLOT = "logo-plate"

/**
 * One size's logo plate that lies partly on the picture's window and partly off it: the [side] of the window's edge it lies across, and the
 * share of the plate that is [onShare] on the picture.
 */
internal class PlateMeasure(
    val shape: AspectClass,
    val where: String,
    val side: String,
    val onShare: Double
)

/**
 * The plate of [document]'s logo against [window]: null when the document has no visible plate or no picture window, or the plate lies wholly
 * on the window or wholly off it within [PLATE_EDGE_TOLERANCE]; else the edge it lies across. Only the window's box is read, as the plan
 * writes it: a seam that clips the photograph inside the box is the layout's own edge, not a window's.
 */
internal fun plateMeasure(document: CreativeDocument, window: HeroWindow?, shape: AspectClass, where: String): PlateMeasure? {
    val plate = document.layers.firstOrNull { it.visible && it.slot == PLATE_SLOT } ?: return null
    val seen = window?.view ?: return null
    val box = boxOf(plate)
    val tolerance = max(1.0, PLATE_EDGE_TOLERANCE * min(document.artboard.width, document.artboard.height))
    val across = min(box.x + box.width, seen.x + seen.width) - max(box.x, seen.x)
    val down = min(box.y + box.height, seen.y + seen.height) - max(box.y, seen.y)

    if (across <= tolerance || down <= tolerance)
        return null

    val side = when {
        box.x < seen.x - tolerance -> "left"
        box.x + box.width > seen.x + seen.width + tolerance -> "right"
        box.y < seen.y - tolerance -> "top"
        box.y + box.height > seen.y + seen.height + tolerance -> "bottom"
        else -> return null
    }

    return PlateMeasure(shape, where, side, across * down / (box.width * box.height))
}

/** The finding for [measure]: its sentence starts with the shape and "logo plate (", as a cover's does, so that the ladder reads it. */
internal fun plateFinding(measure: PlateMeasure): Finding = Finding(
    kind = Kind.PLATE,
    shape = measure.shape,
    label = null,
    sentence = "${measure.shape.word} logo plate (${measure.where}): it lies across the window's ${measure.side} edge, ${percent(measure.onShare)}% of it on the picture; move the logo so that its plate lies wholly on the picture or wholly off it"
)
