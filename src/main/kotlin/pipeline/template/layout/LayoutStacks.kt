package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.document.slotSentenceName
import io.github.clacy44.creative.pipeline.document.style.CtaIcon
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.LinkField
import io.github.clacy44.creative.pipeline.document.style.SolidFill
import io.github.clacy44.creative.pipeline.document.style.Stroke
import io.github.clacy44.creative.pipeline.document.style.TextFit
import io.github.clacy44.creative.pipeline.document.style.VAlign
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.ctaHugSize
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.text.measureText
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.ItemSpec
import io.github.clacy44.creative.pipeline.template.StackSpec
import io.github.clacy44.creative.pipeline.template.headlineAccent
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val MAX_TEXT = 500
private const val MAX_CTA = 40
private const val LOGO_GAP = 0.025

/** How far a required slot may be squeezed below its layout's minimum, as the last resort before the format fails. */
private const val CTA_SQUEEZE_FLOOR = 8.0 // px: the label of a button
private const val MIN_CTA_PADDING = 0.5 // of the label size, on each side of a button
private const val BANNER_HEADLINE_FLOOR = 10.0 // px: the headline of the wide and strip classes

/** The headline of a strip under [LOW_STRIP_HEIGHT] px tall, only when no placement fits at [BANNER_HEADLINE_FLOOR]. */
private const val LOW_STRIP_HEADLINE_FLOOR = 8.0

/** px: a strip shorter than this may set its headline down to [LOW_STRIP_HEADLINE_FLOOR] as a last resort. */
internal const val LOW_STRIP_HEIGHT = 60
private const val HEADLINE_SQUEEZE_SHARE = 0.6 // of the class minimum, for the headline elsewhere

private val layerNames = mapOf(
    "eyebrow" to "Eyebrow",
    "headline" to "Headline",
    "subheadline" to "Subheadline",
    "cta" to "CTA",
    "legal" to "Legal line"
)
private val links = mapOf(
    "eyebrow" to LinkField.EYEBROW, "headline" to LinkField.HEADLINE, "subheadline" to LinkField.SUBHEADLINE,
    "cta" to LinkField.CTA, "legal" to LinkField.LEGAL
)

/** One item with its content, its limits in px and its font: what the fit and the layer builder both need. */
private class Entry(
    val item: ItemSpec,
    val text: String,
    val font: FontRef,
    val minSize: Double,
    val maxSize: Double
)

private fun LayoutBuilder.contentFor(slot: String): String? {
    val raw = when (slot) {
        "eyebrow" -> content.eyebrow
        "headline" -> content.headline
        "subheadline" -> content.subheadline
        "cta" -> content.cta
        "legal" -> content.legal
        else -> null
    }?.trim()
    if (slot == "headline" && raw.isNullOrEmpty()) abort("headline", "the headline is empty")
    return raw?.takeIf { it.isNotEmpty() }
}

private fun LayoutBuilder.entryFor(item: ItemSpec, text: String): Entry {
    val limit = if (item.slot == "cta") MAX_CTA else MAX_TEXT
    if (text.length > limit) abort(
        item.slot,
        "${slotSentenceName(item.slot)} has ${text.length} characters; the limit is $limit",
        text.length.toDouble(),
        limit.toDouble()
    )
    val floor = sizeFloors[item.slot] ?: 8.0
    val min = max(floor, frame.length(item.style.minSize))
    val max = max(min, frame.length(item.style.maxSize))
    return Entry(item, if (item.slot == "cta") text.replace('\n', ' ') else text, fontRef(item.style.font, item.style.weight), min, max)
}

/**
 * A column that overlaps the logo sideways starts just under it, so the text never sits on the logo. On the third try
 * at a widened logo ([LayoutBuilder.besideWidenedLogo]) a column whose left edge is at or right of the logo's starts
 * beside it instead, when any width is left.
 */
private fun LayoutBuilder.belowLogo(box: Box): Box? {
    val logo = logoBox ?: return box
    val sideways = box.x < logo.x + logo.width && logo.x < box.x + box.width
    val bottom = logo.y + logo.height + LOGO_GAP * frame.u
    if (!sideways || box.y >= bottom || box.y + box.height <= logo.y) return box
    if (besideWidenedLogo && logo.x <= box.x) {
        val left = logo.x + logo.width + LOGO_GAP * frame.u
        val beside = Box(left, box.y, box.x + box.width - left, box.height)
        if (beside.width > 0.0) return beside
    }
    val trimmed = Box(box.x, bottom, box.width, box.y + box.height - bottom)
    return trimmed.takeIf { it.height > 0.0 }
}

/**
 * The truth about content that the class has no place for. A slot the layout class has no item for (the strip class
 * carries only the headline and the button) is never offered to the fit, so nothing else would say it is missing: an
 * optional one is recorded as left out, like a slot dropped for room; a legal line the content marks required, or a
 * button label, fails the format.
 */
internal fun LayoutBuilder.accountForSlotsWithoutPlace(layout: ClassLayout) {
    val placed = layout.stacks.flatMap { stack -> stack.items.map { it.slot } }.toSet()
    if (layout.badge == null && content.badge.any { it.isNotBlank() }) dropped += DroppedSlot(
        "badge",
        "this layout has no place for the badge",
        DropKind.NOT_IN_LAYOUT
    )
    for (slot in listOf("eyebrow", "subheadline", "cta", "legal")) {
        if (slot in placed || contentFor(slot) == null) continue
        when (slot) {
            "legal" if content.legalRequired -> abort("legal", "the layout has no place for the legal line, which the brief marks required")
            "cta" -> abort("cta", "the layout has no place for the button label")
            else -> dropped += DroppedSlot(
                slot,
                "this layout has no place for ${slotSentenceName(slot)}",
                DropKind.NOT_IN_LAYOUT
            )
        }
    }
}

/**
 * The width the button of [stack] takes at its largest size, when its column is as wide as it can be: what a strip's
 * headline must leave of the button's column, which holds the button against its right edge. Null when the stack holds
 * no button or the content has no label.
 */
internal fun LayoutBuilder.buttonWidthOf(stack: StackSpec): Double? {
    val item = stack.items.firstOrNull { it.slot == "cta" } ?: return null
    val text = contentFor("cta") ?: return null
    val entry = entryFor(item, text)
    return ctaHugSize(ctaFor(entry, stack, entry.maxSize, frame.width), renderContext).first
}

/**
 * The layers of one text column: fitted together, placed by the stack's alignment, and recorded for the badge check.
 */
internal fun LayoutBuilder.stackLayers(stack: StackSpec, layout: ClassLayout): List<Layer> {
    val entries = stack.items.mapNotNull { item -> contentFor(item.slot)?.let { entryFor(item, it) } }
    if (entries.isEmpty()) return emptyList()
    val base = intersect(frame.box(stack.box), frame.safe) ?: return outsideSafeArea(stack, entries, layout)
    val box = belowLogo(base) ?: return outsideSafeArea(stack, entries, layout)
    val fit = fitStack(
        box.width,
        box.height,
        entries.map { fitItem(it, stack, box) },
        layout.dropOrder,
        stack.valign,
        content.legalRequired,
        CLEARANCE * frame.u
    )
    if (fit is StackFailed) abort(fit.slot, fit.reason, fit.neededPx, fit.availablePx)
    fit as StackFitted
    dropped += fit.dropped
    squeezed += fit.squeezed
    return fit.items.map { placed ->
        val entry = entries.first { it.item.slot == placed.slot }
        val y = box.y + placed.y
        if (placed.slot == "cta") ctaLayer(entry, stack, box, y, placed) else textLayer(entry, stack, box, y, placed)
    }
}

/**
 * A column with no room inside the safe area (the story's bottom band, say) leaves out the slots the drop order allows
 * and fails the format for any that it does not.
 */
private fun LayoutBuilder.outsideSafeArea(stack: StackSpec, entries: List<Entry>, layout: ClassLayout): List<Layer> {
    for (entry in entries) {
        val slot = entry.item.slot
        val droppable = slot in layout.dropOrder && !(slot == "legal" && content.legalRequired)
        if (!droppable) abort(
            slot,
            "the \"${stack.id}\" column lies outside the safe area and ${slotSentenceName(slot)} cannot be left out"
        )
        dropped += DroppedSlot(slot, "the column lies outside the safe area", DropKind.NO_ROOM)
    }
    return emptyList()
}

/**
 * The smallest size a required slot may be squeezed to: the button label 8 px, the headline 10 px on a banner (8 px on
 * a strip under [LOW_STRIP_HEIGHT] px tall once [LayoutBuilder.lowStripFloor] is set), else 0.6 of its minimum.
 */
private fun LayoutBuilder.squeezeFloorOf(entry: Entry): Double = when (entry.item.slot) {
    "cta" -> min(entry.minSize, CTA_SQUEEZE_FLOOR)
    "headline" -> when (aspectClassOf(format.width, format.height)) {
        AspectClass.WIDE, AspectClass.STRIP -> min(entry.minSize, bannerHeadlineFloor())
        else -> entry.minSize * HEADLINE_SQUEEZE_SHARE
    }
    else -> entry.minSize
}

/**
 * The headline floor of a wide or strip format: 10 px, or 8 px on a strip class format under [LOW_STRIP_HEIGHT] px tall
 * when [LayoutBuilder.lowStripFloor] is set.
 */
private fun LayoutBuilder.bannerHeadlineFloor(): Double =
    if (lowStripFloor && format.height < LOW_STRIP_HEIGHT && aspectClassOf(format.width, format.height) == AspectClass.STRIP) {
        LOW_STRIP_HEADLINE_FLOOR
    } else {
        BANNER_HEADLINE_FLOOR
    }

private fun LayoutBuilder.fitItem(entry: Entry, stack: StackSpec, box: Box): FitItem {
    val slot = entry.item.slot
    val gap = frame.length(entry.item.gapBefore)
    val squeezeFloor = squeezeFloorOf(entry)
    if (slot == "cta") {
        val circle = isCircle(entry)
        // A circle is as wide as it is high, so what it needs is one diameter and what the column allows is its shorter
        // side.
        val room = if (circle) min(box.width, box.height) else box.width
        return FitItem(slot, gap, entry.minSize, entry.maxSize, squeezeFloor, entry.item.yields) { size ->
            val (hugW, hugH) = ctaHugSize(ctaFor(entry, stack, size, room), renderContext)
            val w = if (circle) max(hugW, hugH) else hugW
            val h = if (circle) w else hugH
            if (w <= room + 0.01) {
                ItemFits(w, h)
            } else {
                ItemMisfit { Misfit("the button label needs ${w.roundToInt()} px at ${size.roundToInt()} px; this column allows ${room.roundToInt()} px", w, room) }
            }
        }
    }
    val style = entry.item.style
    return FitItem(slot, gap, entry.minSize, entry.maxSize, squeezeFloor, entry.item.yields, style.headroom) { size ->
        // A squeezed headline that is already at its floor may take more lines than the template allows: the height
        // decides then.
        val lines = if (squeezeFloor < entry.minSize && size <= squeezeFloor + 0.01) null else style.maxLines
        val extent = measureText(
            entry.text,
            entry.font,
            size,
            box.width,
            renderContext,
            style.lineHeight,
            style.letterSpacing,
            lines,
            style.transform
        )
        if (extent != null) {
            inkFits(entry, stack, box.width, size, extent.width, extent.height, max(style.maxLines, extent.lines))
        } else {
            ItemMisfit { whyNotText(entry, size, box.width) }
        }
    }
}

/**
 * The extent of a text at [size] with how far its ink reaches above its box and below it, measured as the spacing check
 * measures it (the same layer, the same [measureLayer]); a ring over a capital or the tail of a descender reaches past
 * the line box.
 */
private fun LayoutBuilder.inkFits(
    entry: Entry,
    stack: StackSpec,
    width: Double,
    size: Double,
    extentWidth: Double,
    extentHeight: Double,
    lines: Int
): ItemFits {
    val ink = measureLayer(textLayerAt(entry, stack, 0.0, 0.0, width, extentHeight, size, lines), renderContext).bounds
    return ItemFits(extentWidth, extentHeight, -ink.y, ink.y + ink.height - extentHeight)
}

private fun LayoutBuilder.whyNotText(entry: Entry, size: Double, width: Double): Misfit {
    val style = entry.item.style
    val name = slotSentenceName(entry.item.slot)
    val loose = measureText(
        entry.text,
        entry.font,
        size,
        width,
        renderContext,
        style.lineHeight,
        style.letterSpacing,
        null,
        style.transform
    )
    if (loose != null) {
        return Misfit(
            "$name needs ${loose.lines} lines at the ${size.roundToInt()} px minimum; this column allows ${style.maxLines}",
            loose.lines * size * style.lineHeight, style.maxLines * size * style.lineHeight
        )
    }
    val widest = entry.text.split(Regex("\\s+")).maxOf { word ->
        measureText(
            word,
            entry.font,
            size,
            100_000.0,
            renderContext,
            style.lineHeight,
            style.letterSpacing,
            null,
            style.transform
        )?.width ?: 0.0
    }
    return Misfit("a word of $name is ${widest.roundToInt()} px wide at ${size.roundToInt()} px; this column is ${width.roundToInt()} px wide", widest, width)
}

private fun extentX(align: HAlign, box: Box, width: Double): Double = when (align) {
    HAlign.LEFT -> box.x
    HAlign.CENTER -> box.x + (box.width - width) / 2
    HAlign.RIGHT -> box.x + box.width - width
}

private fun LayoutBuilder.textLayer(
    entry: Entry,
    stack: StackSpec,
    box: Box,
    y: Double,
    placed: PlacedItem
): TextLayer {
    val style = entry.item.style
    copyBoxes += Box(extentX(stack.align, box, placed.width), y, placed.width, placed.height)
    // A squeezed text may run to more lines than the template's own limit; the layer says so, or the renderer would cut
    // it again.
    val lines = if (placed.size < entry.minSize - 0.01) {
        max(
            style.maxLines,
            measureText(
                entry.text,
                entry.font,
                placed.size,
                box.width,
                renderContext,
                style.lineHeight,
                style.letterSpacing,
                null,
                style.transform
            )?.lines ?: 0
        )
    } else {
        style.maxLines
    }
    return textLayerAt(entry, stack, box.x, y, box.width, placed.height, placed.size, lines)
        .copy(fit = TextFit(min(entry.minSize, placed.size), placed.size, lines))
}

/** The text layer of [entry] set at [size] in the column [width] px wide at ([x], [y]), with room for [lines] lines. */
private fun LayoutBuilder.textLayerAt(
    entry: Entry,
    stack: StackSpec,
    x: Double,
    y: Double,
    width: Double,
    height: Double,
    size: Double,
    lines: Int
): TextLayer {
    val slot = entry.item.slot
    val style = entry.item.style
    return TextLayer(
        id = slot, name = layerNames.getValue(slot), slot = slot, link = links.getValue(slot),
        x = x, y = y, width = width, height = height,
        text = entry.text, font = entry.font, fontSize = size,
        fit = TextFit(size, size, lines),
        lineHeight = style.lineHeight,
        letterSpacing = style.letterSpacing,
        align = stack.align,
        verticalAlign = VAlign.TOP,
        color = style.color,
        transform = style.transform,
        accent = style.accent?.let { headlineAccent(it, style.color, size, entry.font.weight, tokens) }
    )
}

/**
 * The button at [size] for a column [width] px wide: as the template draws it when it fits, otherwise without its icon,
 * then with its padding cut to 60 percent, so a long label (Spanish) still gets a button. The padding on each side does
 * not go below half the label's size (or what the template draws, if that is less) on the way: the label shrinks first.
 * Only a label already squeezed to its floor gets its padding cut to 30 percent as the very last step, so that the
 * longest copy still gets a button.
 */
private fun LayoutBuilder.ctaFor(entry: Entry, stack: StackSpec, size: Double, width: Double): CtaLayer {
    val circle = isCircle(entry)
    // What a button needs of the room [width] is its width, and for a circle its diameter: the larger of the two sides
    // it hugs.
    fun needed(layer: CtaLayer) = ctaHugSize(layer, renderContext).let { (w, h) -> if (circle) max(w, h) else w }
    val full = ctaPrototype(entry, stack, size)
    if (needed(full) <= width + 0.01) return full
    val bare = full.copy(icon = CtaIcon.NONE)
    if (needed(bare) <= width + 0.01) return bare
    val tight = bare.copy(paddingX = max(bare.paddingX * 0.6, min(bare.paddingX, MIN_CTA_PADDING * size)))
    if (needed(tight) <= width + 0.01) return tight
    return if (size <= squeezeFloorOf(entry) + 0.01) bare.copy(paddingX = bare.paddingX * 0.3) else tight
}

/** Whether the button of [entry] is a circle: as wide as it is high (the plan's circle button, PlanCompiler.kt). */
private fun isCircle(entry: Entry): Boolean = entry.item.cta?.radius == "circle"

/**
 * A button at [size]: the padding follows the label's size, so a button that shrinks keeps its shape.
 * Position and width are placeholders; [ctaHugSize] answers for the label.
 */
private fun LayoutBuilder.ctaPrototype(
    entry: Entry,
    stack: StackSpec,
    size: Double,
    x: Double = 0.0,
    y: Double = 0.0
): CtaLayer {
    val spec = entry.item.cta ?: abort("cta", "the template gives the button no style")
    val style = entry.item.style
    val scale = size / entry.maxSize
    val circle = spec.radius == "circle"
    // A circle has the same air on every side of its label, so that it is not wider than it needs to be.
    val padY = frame.length(spec.padY) * scale
    val padX = if (circle) padY else frame.length(spec.padX) * scale
    return CtaLayer(
        id = "cta",
        name = layerNames.getValue("cta"),
        slot = "cta",
        link = LinkField.CTA,
        x = x,
        y = y,
        width = 1.0,
        height = 1.0,
        text = entry.text,
        font = entry.font,
        fontSize = size,
        textColor = spec.textColor,
        fill = SolidFill(spec.fill),
        stroke = spec.stroke?.let { Stroke(it.color, frame.length(it.width)) },
        cornerRadius = if (spec.radius == "pill" || circle) 0.0 else frame.length(spec.radius), paddingX = padX, paddingY = padY,
        icon = spec.icon, letterSpacing = style.letterSpacing, transform = style.transform, hug = true, anchor = stack.align
    )
}

private fun LayoutBuilder.ctaLayer(entry: Entry, stack: StackSpec, box: Box, y: Double, placed: PlacedItem): CtaLayer {
    val x = extentX(stack.align, box, placed.width)
    val circle = isCircle(entry)
    val proto = ctaFor(entry, stack, placed.size, if (circle) min(box.width, box.height) else box.width).copy(x = x, y = y)
    val radius = if (entry.item.cta?.radius == "pill" || circle) placed.height / 2 else proto.cornerRadius
    copyBoxes += Box(x, y, placed.width, placed.height)
    // A circle does not hug its label: it keeps the diameter it was fitted to, and the label sits in its middle.
    return proto.copy(width = placed.width, height = placed.height, cornerRadius = radius, hug = proto.hug && !circle)
}
