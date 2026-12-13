package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.slotSentenceName
import io.github.clacy44.creative.pipeline.document.style.CtaIcon
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.LinkField
import io.github.clacy44.creative.pipeline.document.style.Stroke
import io.github.clacy44.creative.pipeline.document.style.TextAccent
import io.github.clacy44.creative.pipeline.document.style.TextFit
import io.github.clacy44.creative.pipeline.document.style.VAlign
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.ctaHugSize
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.text.accentFaceDropped
import io.github.clacy44.creative.pipeline.render.text.applyTransform
import io.github.clacy44.creative.pipeline.render.text.measureText
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.ItemSpec
import io.github.clacy44.creative.pipeline.template.StackSpec
import io.github.clacy44.creative.pipeline.template.headlineAccent
import io.github.clacy44.creative.pipeline.template.layout.seam.DISC_MIN_SHARE
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val MAX_TEXT = 500
private const val MAX_CTA = 40
internal const val LOGO_GAP = 0.025

/** A frame under this many px high is a small one: it draws no eyebrow ([EYEBROW_SMALL_REASON]) and keeps [LOGO_WORDS_GAP_FLOOR_PX] between a logo and what stands beside or under it. */
internal const val SMALL_FRAME_HEIGHT = 100.0

/** What the origin says of an eyebrow that a small frame leaves out; the proof counts the sizes that have it ([PlanProof]). */
internal const val EYEBROW_SMALL_REASON = "a frame under 100 px high draws no eyebrow: the headline takes its room"

/** How many times the foot of a column is refitted for the ink of its last line ([footed]). */
private const val FOOT_FIT_TRIES = 3

/**
 * The least gap, in px, between a logo's plate and the words beside or under it in a directed design: the share of the short side ([LOGO_GAP]) is 2 px at a
 * strip 90 px high, which left the words against the plate. The words keep it where [BuildOptions.plateGap] is set; the plate otherwise yields to the words (LayoutLogo.kt).
 */
internal const val LOGO_WORDS_GAP_FLOOR_PX = 6.0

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
    "eyebrow" to LinkField.EYEBROW,
    "headline" to LinkField.HEADLINE,
    "subheadline" to LinkField.SUBHEADLINE,
    "cta" to LinkField.CTA,
    "legal" to LinkField.LEGAL
)

private val whitespace = Regex("\\s+")

/** One item with its content, its limits in px and its font: what the fit and the layer builder both need. */
internal class Entry(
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

    if (slot == "headline" && raw.isNullOrEmpty())
        abort("headline", "the headline is empty")

    return raw?.takeIf { it.isNotEmpty() }
}

private fun LayoutBuilder.entryFor(item: ItemSpec, text: String): Entry {
    val limit = if (item.slot == "cta") MAX_CTA else MAX_TEXT

    if (text.length > limit)
        abort(
            slot = item.slot,
            reason = "${slotSentenceName(item.slot)} has ${text.length} characters; the limit is $limit",
            needed = text.length.toDouble(),
            available = limit.toDouble()
        )

    val floor = sizeFloors[item.slot] ?: 8.0
    val min = max(floor, frame.length(item.style.minSize))
    val max = max(min, frame.length(item.style.maxSize))
    val label = if (item.slot == "cta") text.replace('\n', ' ') else text

    return Entry(
        item = item,
        text = label,
        font = fontRef(item.style.font, item.style.weight),
        minSize = min,
        maxSize = max
    )
}

/**
 * A column that overlaps the logo sideways starts just under it, so the text never sits on the logo. On the third try
 * at a widened logo ([LayoutBuilder.besideWidenedLogo]) a column whose left edge is at or right of the logo's starts
 * beside it instead, when any width is left. In a strip that gives way ([StripYield]) the column stands beside the logo where any width is
 * left there ([besideLogoOrNull]) and else clear of it, as under it; so it does in the try of a strip whose copy did not fit under the logo ([LayoutBuilder.besideStrip]).
 */
internal fun LayoutBuilder.belowLogo(box: Box, stack: StackSpec? = null): Box? {
    val own = logoBox ?: return box
    // The try beside the logo moves the words' column and not the button's, which keeps the room it had.
    val besideWords = besideStrip && (stack == null || stack.items.any { it.slot == "headline" })

    if (options.stripYield !== NO_YIELD || besideWords)
        return belowLogoOfStrip(box, own)

    if (wideWordsBesideLogo())
        return clearOfWideLogo(box, own)

    return belowLogoUnder(box, own)
}

/** The column [box] with the logo [own] kept clear of by going under it, as every build but the strip that gives way and the wide banner of a directed plan does. */
internal fun LayoutBuilder.belowLogoUnder(box: Box, own: Box): Box? {
    // A directed design's plate is part of what the words keep their usual gap from: the logo is taken with the plate's reach round it.
    val logo = if (logoPlated) platedBox(own, options.leastGap) else own
    val sideways = box.x < logo.x + logo.width && logo.x < box.x + box.width
    val gap = if (logoPlated) max(LOGO_GAP * frame.u, LOGO_WORDS_GAP_FLOOR_PX) else logoGap()
    val bottom = logo.y + logo.height + gap

    if (!sideways || box.y >= bottom || box.y + box.height <= logo.y)
        return box

    if (besideWidenedLogo && logo.x <= box.x) {
        val left = logo.x + logo.width + gap
        val beside = Box(
            x = left,
            y = box.y,
            width = box.x + box.width - left,
            height = box.height
        )

        if (beside.width > 0.0)
            return beside
    }

    return columnClearOfLogo(box, logo, gap)
}

/**
 * The gap a logo keeps from the words and the button beside or under it: the share of the short side ([LOGO_GAP]), and in a small frame of a directed design ([SMALL_FRAME_HEIGHT]), where that share is 1 to 2 px, at least
 * [LOGO_WORDS_GAP_FLOOR_PX], so that a button stands as far from a logo as the words do.
 */
private fun LayoutBuilder.logoGap(): Double =
    if (template.directed && options.smallGap && frame.height < SMALL_FRAME_HEIGHT) max(LOGO_GAP * frame.u, LOGO_WORDS_GAP_FLOOR_PX) else LOGO_GAP * frame.u

/** [logo] with the reach of its plate added on every side: the whole padding the design wants, or only the least padding a plate keeps ([leastPlateReach], [leastPlatePadY]) where [least] is set. */
internal fun platedBox(logo: Box, least: Boolean = false): Box {
    val padX = if (least) leastPlateReach(logo) else plateReach(logo)
    val padY = if (least) leastPlatePadY(logo) else platePadY(logo)

    return Box(
        x = logo.x - padX,
        y = logo.y - padY,
        width = logo.width + 2 * padX,
        height = logo.height + 2 * padY
    )
}

/** [belowLogo] in a strip that gives way, as it was: the plate's reach is added beside the logo ([besideLogoOrNull]). */
private fun LayoutBuilder.belowLogoOfStrip(box: Box, logo: Box): Box? {
    val sideways = box.x < logo.x + logo.width && logo.x < box.x + box.width
    val bottom = logo.y + logo.height + logoGap()

    if (!sideways || box.y >= bottom || box.y + box.height <= logo.y)
        return box

    return besideLogoOrNull(box, logo) ?: columnClearOfLogo(box, logo, logoGap())
}

/**
 * The part of [box], a column of a strip that gives way, that lies beside the logo and its plate, with the strip's usual gap between them: the strip's parts stand side by
 * side and the words never sit under the plate. The column keeps the side of the logo it is on: to its right when the logo is at its left, to its left when the logo is at
 * its right. Null when no width is left.
 */
internal fun LayoutBuilder.besideLogoOrNull(box: Box, logo: Box): Box? {
    val reach = (if (options.leastGap) leastPlateReach(logo) else plateReach(logo)) + if (logoPlated) max(LOGO_GAP * frame.u, LOGO_WORDS_GAP_FLOOR_PX) else logoGap()

    val beside = if (logo.x + logo.width / 2 <= box.x + box.width / 2) {
        val left = logo.x + logo.width + reach

        box.copy(x = left, width = box.x + box.width - left)
    } else {
        box.copy(width = logo.x - reach - box.x)
    }

    return beside.takeIf { it.width > 0.0 }
}

/**
 * The truth about content that the class has no place for. A slot the layout class has no item for (the strip class
 * carries only the headline and the button) is never offered to the fit, so nothing else would say it is missing: an
 * optional one is recorded as left out, like a slot dropped for room; a legal line the content marks required, or a
 * button label, fails the format.
 */
internal fun LayoutBuilder.accountForSlotsWithoutPlace(layout: ClassLayout) {
    val placed = layout.stacks.flatMap { stack -> stack.items.map { it.slot } }.toSet()

    if (layout.badge == null && content.badge.any { it.isNotBlank() })
        dropped += DroppedSlot("badge", "this layout has no place for the badge", DropKind.NOT_IN_LAYOUT)

    for (slot in listOf("eyebrow", "subheadline", "cta", "legal")) {
        if (slot in placed || contentFor(slot) == null)
            continue

        when (slot) {
            "legal" if content.legalRequired -> abort(
                "legal",
                "the layout has no place for the legal line, which the brief marks required"
            )
            "cta" -> abort("cta", "the layout has no place for the button label")
            else -> {
                val reason = "this layout has no place for ${slotSentenceName(slot)}"
                dropped += DroppedSlot(slot, reason, DropKind.NOT_IN_LAYOUT)
            }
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
    val button = ctaFor(
        entry = entry,
        stack = stack,
        size = entry.maxSize,
        width = frame.width,
        disc = isCircle(entry)
    )

    return ctaHugSize(button, renderContext).width
}

/**
 * The layers of one text column: fitted together, placed by the stack's alignment, and recorded for the badge check.
 */
internal fun LayoutBuilder.stackLayers(stack: StackSpec, layout: ClassLayout): List<Layer> {
    val smallFrame = template.directed && frame.height < SMALL_FRAME_HEIGHT

    if (smallFrame && contentFor("eyebrow") != null && stack.items.any { it.slot == "eyebrow" })
        dropped += DroppedSlot("eyebrow", EYEBROW_SMALL_REASON, DropKind.NO_ROOM)

    val entries = stack.items.filter { !(smallFrame && it.slot == "eyebrow") }.mapNotNull { item -> contentFor(item.slot)?.let { entryFor(item, it) } }

    if (entries.isEmpty())
        return emptyList()

    val base = intersect(frame.box(stack.box), frame.safe)?.let { awayFromSeam(it) } ?: return outsideSafeArea(stack, entries, layout)
    val below = belowLogo(base, stack) ?: return outsideSafeArea(stack, entries, layout)
    var box = columnFoot(stack, below, layout)

    // What the strip's fit records as it goes (the slots it leaves out for one line) is recorded again by each fit of the column, so a fit that is not kept takes back what it recorded and one that is kept replaces what the one before recorded.
    val recorded = dropped.size
    var (kept, fit) = stripFirstFit(stack, entries, box, layout)
    legalRoomed(stack, kept, fit, box, layout)?.let { (taller, roomed) ->
        box = taller
        fit = roomed
    }

    // The last line's ink keeps the foot's air: a script's descenders reach below the line's box, so a column that ends at the safe area's foot is fitted again, shorter, until the ink of its last line is inside it. The words of
    // a column move up by some share of what the column is shortened by (all of it for words that stand at the foot, half of it for words that stand in the middle), so the share is measured at each fit and the next cut
    // is the deficit over it, and the deficit is measured again against the foot the column first reached. A fit is kept only where it leaves out and squeezes nothing the first did not (and no slot further than the first
    // squeezed it) and keeps every slot the first kept: the ink of a line is not worth a slot. A fit that is not kept takes back all it wrote to the builder.
    if (template.directed && options.inkAtFoot) {
        val safeBottom = frame.safe.y + frame.safe.height
        val atFoot = abs(box.y + box.height - safeBottom) <= FOOT_REACH_PX
        var rises = 1.0

        for (attempt in 0 until FOOT_FIT_TRIES) {
            val now = fit as? StackFit.Fitted ?: break
            val deficit = if (atFoot) footDeficit(now, box, safeBottom, reached = true) else 0.0

            if (deficit <= FOOT_INK_EPSILON_PX)
                break

            val shorter = box.copy(height = box.height - deficit / rises)

            if (shorter.height <= 0.0)
                break

            val before = dropped.subList(recorded, dropped.size).toList()
            val written = FitState(platesOff, stripNote, droppedAccentFace)
            dropped.subList(recorded, dropped.size).clear()
            val (refitKept, refit) = stripFirstFit(stack, entries, shorter, layout)

            if (!footRefitKept(now, kept.map { it.item.slot }, refit, refitKept.map { it.item.slot })) {
                dropped.subList(recorded, dropped.size).clear()
                dropped += before
                takeBack(written)

                break
            }

            refit as StackFit.Fitted
            rises = ((inkFoot(now, box) - inkFoot(refit, shorter)) / (box.height - shorter.height)).coerceIn(FOOT_RISE_MIN, 1.0)
            box = shorter
            kept = refitKept
            fit = refit
        }
    }

    val label = stripLabelFloor(stack, layout)

    while (label != null && fit is StackFit.Fitted && headlineBelow(fit, label)) {
        val victim = stripYield.firstOrNull { slot -> kept.any { it.item.slot == slot } } ?: break
        kept = kept.filter { it.item.slot != victim }
        dropped += DroppedSlot(victim, "the headline would be set smaller than the button's label", DropKind.NO_ROOM)
        fit = fitEntries(stack, kept, box, layout, spreads = true)
    }

    if (fit is StackFit.Failed)
        abort(
            slot = fit.slot,
            reason = fit.reason,
            needed = fit.neededPx,
            available = fit.availablePx
        )

    fit as StackFit.Fitted
    dropped += fit.dropped
    squeezed += fit.squeezed
    wordsSpread += fit.spread

    val first = fit.items.firstOrNull()
    val firstGap = first?.let { placed -> stack.items.firstOrNull { it.slot == placed.slot }?.let { frame.length(it.gapBefore) } } ?: 0.0
    val shift = if (first != null) followShift(stack, layout, box.y + first.y, firstGap) else 0.0

    fit.items.lastOrNull()?.let { last -> noteWordsEnd(footStack(stack, below, layout)?.first, box.y + last.y + last.height) }

    return fit.items.map { placed ->
        val entry = kept.first { it.item.slot == placed.slot }
        val y = box.y + placed.y + shift

        if (placed.slot == "cta") ctaLayer(entry, stack, box, y, placed) else textLayer(entry, stack, box, y, placed)
    }
}

/** px: the step by which a legal line's column takes height from the gap above it, tried until the line fits at its floor. */
private const val LEGAL_ROOM_STEP = 0.5

/**
 * The box and the fit of a legal line that stands alone in a column of a directed template too low for it at its floor, where [fit] left it out for height: the column takes the missing height from the free gap above it, toward the last
 * piece of words over it in the same columns, by the least that holds the line, and as far as that gap still keeps the gap the legal line keeps under its button elsewhere (the larger of [FOLLOW_GAP] of the short side and [FOLLOW_GAP_FLOOR_PX], as
 * [followShift] keeps it). The column's foot does not move, so the line never passes the safe area's foot, and nothing already placed moves, shrinks or is left out for it. Null where the build asks for none ([BuildOptions.legalRoom]),
 * the column holds more than the legal line, the line was not left out for height, or the gap cannot give the height: the line is then left out as it was.
 */
private fun LayoutBuilder.legalRoomed(stack: StackSpec, kept: List<Entry>, fit: StackFit, box: Box, layout: ClassLayout): Pair<Box, StackFit>? {
    if (!options.legalRoom || !template.directed || kept.singleOrNull()?.item?.slot != "legal" || fit !is StackFit.Fitted || fit.items.isNotEmpty())
        return null

    val above = layers
        .filter { it.visible && (it is Layer.Text || it is Layer.Cta) && it.y + it.height <= box.y + 0.5 && it.x < box.x + box.width && box.x < it.x + it.width }
        .maxOfOrNull { it.y + it.height } ?: return null
    val free = box.y - above - max(FOLLOW_GAP * frame.u, FOLLOW_GAP_FLOOR_PX)
    var given = LEGAL_ROOM_STEP

    while (given <= free + 1e-9) {
        val taller = box.copy(y = box.y - given, height = box.height + given)
        val tried = fitEntries(stack, kept, taller, layout, spreads = true)

        if (tried is StackFit.Fitted && tried.items.isNotEmpty())
            return taller to tried

        given += LEGAL_ROOM_STEP
    }

    return null
}

/**
 * How far the ink of the last item of [fit], placed in [box], reaches below [safeBottom], the foot of the safe area: 0 or less where it stays inside, and 0 for a column that does not reach the foot (only the frame's foot is
 * kept; the stack's own spacing is not touched). The ink is the glyphs' ([PlacedItem.inkBelow]), not the line's box.
 */
internal fun footDeficit(fit: StackFit.Fitted, box: Box, safeBottom: Double, reached: Boolean = false): Double {
    val last = fit.items.lastOrNull() ?: return 0.0

    if (!reached && abs(box.y + box.height - safeBottom) > FOOT_REACH_PX)
        return 0.0

    return box.y + last.y + last.height + last.inkBelow - safeBottom
}

/** px: how near the foot of the safe area a column's bottom is for the column to be at the frame's foot. */
private const val FOOT_REACH_PX = 1.0

/** px: the ink of the last line may stand this far below the safe foot (rounding of a measured line) before the column is fitted again. */
private const val FOOT_INK_EPSILON_PX = 0.01

/** The least share of the px a column is shortened by that the ink of its last line is taken to rise: a cut is at most this share's inverse of the deficit it makes up. */
private const val FOOT_RISE_MIN = 0.25

/** What a fit of a column writes to the builder besides the slots it leaves out: the plates, the strip's note and the accent's face. */
private class FitState(val platesOff: Boolean, val stripNote: String?, val droppedAccentFace: Boolean)

/** Gives the builder back what it held in [state], when a fit that wrote to it is not kept. */
private fun LayoutBuilder.takeBack(state: FitState) {
    platesOff = state.platesOff
    stripNote = state.stripNote
    droppedAccentFace = state.droppedAccentFace
}

/** Where the ink of the last item of [fit], placed in [box], ends: the glyphs', not the line's box. */
private fun inkFoot(fit: StackFit.Fitted, box: Box): Double =
    fit.items.lastOrNull()?.let { box.y + it.y + it.height + it.inkBelow } ?: box.y

/**
 * Whether [refit], the fit of a column shortened for the ink of its last line, is kept over the [first] fit: it fits, keeps every slot the first kept ([refitSlots] are [firstSlots]), leaves out no slot the first did not, and
 * squeezes no slot the first did not nor any slot the first squeezed further than the first did.
 */
internal fun footRefitKept(first: StackFit.Fitted, firstSlots: List<String>, refit: StackFit, refitSlots: List<String>): Boolean {
    if (refit !is StackFit.Fitted || refitSlots != firstSlots)
        return false

    val leavesOutNoMore = refit.dropped.all { lost -> first.dropped.any { it.slot == lost.slot } }
    val squeezesNoMore = refit.squeezed.all { tight -> first.squeezed.any { it.slot == tight.slot && tight.size >= it.size - SIZE_TOLERANCE } }

    return leavesOutNoMore && squeezesNoMore
}

/**
 * The fit of [entries] in [box] with the kept entries. In the strip of a directed template the headline is set on one line where it
 * fits at [STRIP_ONE_LINE] of the strip's height or more, first with every slot, then without the eyebrow, then without the subheadline
 * too ([stripLeaveOut], each recorded as left out with [ONE_LINE_REASON]); else on at most two lines; else as the template has it in the
 * set's case (leaving out what the fit leaves out, squeezing nothing); and last in the family's own type ([FamilyType]) exactly as before
 * the strip took the set's case, recorded with [STRIP_FAMILY_NOTE], so that the longest copy the interface allows still builds. A try whose
 * headline would be under the button's label is not taken. Every other column is fitted as the template has it. A strip that gives way
 * ranks what is left out before size: it walks the leave-out levels in order (every slot, without the eyebrow, without the subheadline too)
 * and takes, at the first level where anything fits, the larger headline of its one-line and two-line tries (a tie goes to one line); a
 * try that leaves out a slot never beats one that keeps it.
 */
private fun LayoutBuilder.stripFirstFit(stack: StackSpec, entries: List<Entry>, box: Box, layout: ClassLayout): Pair<List<Entry>, StackFit> {
    val strip = aspectClassOf(format.width, format.height) == AspectClass.STRIP

    if (!strip || stack.items.none { it.slot == "headline" })
        return entries to fitEntries(stack, entries, box, layout, spreads = true)

    val label = stripLabelFloor(stack, layout)
    val yielded = options.stripYield.headlineFloor
    val least = yielded ?: (STRIP_ONE_LINE * frame.height)
    val oneLine = entries.map { if (it.item.slot == "headline") it.keptTo(1, least, yielded != null) else it }
    val twoLines = entries.map { if (it.item.slot == "headline") it.keptTo(2, yielded, yielded != null) else it }
    val leaves = stripLeaveOut.runningFold(emptyList<String>()) { left, slot -> left + slot }

    // The one-line tries are a directed plan's; every strip falls back to the family's type when the set's does not fit.
    val tries = if (!template.directed || !options.oneLineStrips) {
        emptyList()
    } else {
        val ones = leaves.map { left -> oneLine.filter { it.item.slot !in left } }.distinctBy { list -> list.map { it.item.slot } }

        // A strip that gives way and takes two lines may also leave out what a one-line try leaves out, so that the set's case has room.
        val twos = if (options.stripYield === NO_YIELD) {
            listOf(twoLines)
        } else if (options.stripYield.twoLines) {
            leaves.map { left -> twoLines.filter { it.item.slot !in left } }.distinctBy { list -> list.map { it.item.slot } }
        } else {
            emptyList()
        }

        // A strip that gives way tries one level at a time, its one-line try and then its two-line try: what is left out ranks before size.
        if (options.stripYield === NO_YIELD) ones + twos else ones.flatMapIndexed { index, one -> listOfNotNull(one, twos.getOrNull(index)) }
    }

    val family = familyEntries(entries)
    val plain = plainEntries(entries)
    // A strip that gives way keeps the set's case on one or two lines: neither the template's own three lines nor its plain capitals are tried then.
    val everything = if (options.stripYield === NO_YIELD) tries + listOf(entries) + listOfNotNull(plain) else tries

    var best: Triple<List<Entry>, StackFit.Fitted, Double>? = null
    var hopeless = false

    for (tried in everything) {
        // A word of the headline wider than the column at the smallest size fits no try that sets the same words with the same face: only the plain capitals, with the second face taken out, may.
        if (hopeless && tried !== plain)
            continue

        // A strip that gives way has a fit at a level where something is kept that the next level leaves out: the tries that remain rank behind it.
        if (options.stripYield !== NO_YIELD && best != null && tried.size < best.first.size)
            break

        // The set's case without its type contrast (a second face, a script word, a plate) is tried with the plates off.
        platesOff = tried === plain
        val fit = fitEntries(stack, tried, box, layout, spreads = true)

        if (fit is StackFit.Failed && fit.slot == "headline" && fit.reason.startsWith(WORD_TOO_WIDE))
            hopeless = true

        val fitsAsIs = tried !== entries && fit is StackFit.Fitted && fit.dropped.isEmpty() && fit.squeezed.isEmpty()
        val asTemplate = (tried === entries || tried === plain) && fit is StackFit.Fitted && fit.squeezed.isEmpty() && (family == null || fit.dropped.none { it.slot == "headline" })

        if (fit !is StackFit.Fitted || !(fitsAsIs || asTemplate)) {
            traceTry(tried, entries, plain, box, fit, "refused")
            continue
        }

        // A headline is never set under the button's label ([stripLabelFloor]): a try that sets it so is not taken.
        if (label != null && headlineBelow(fit, label)) {
            traceTry(tried, entries, plain, box, fit, "refused: the headline would be under the button's label of $label px")
            continue
        }

        traceTry(tried, entries, plain, box, fit, "taken")

        // A strip that gives way takes, of the tries in the set's case that fit at the first level where any does, the one whose headline is larger (a tie goes to the earlier, the one-line try).
        if (options.stripYield !== NO_YIELD) {
            val size = fit.items.firstOrNull { it.slot == "headline" }?.size ?: 0.0

            if (size > (best?.third ?: -1.0) + SIZE_TOLERANCE)
                best = Triple(tried, fit, size)

            if (!options.largerOfLines)
                break

            // A headline already at the largest size its entry allows cannot be beaten by a later try (a tie goes to the earlier): the rest are not fitted.
            val largest = tried.firstOrNull { it.item.slot == "headline" }?.maxSize

            if (largest != null && size >= largest - SIZE_TOLERANCE)
                break

            continue
        }

        val gone = entries.map { it.item.slot }.filter { slot -> tried.none { it.item.slot == slot } }
        dropped += gone.map { DroppedSlot(it, ONE_LINE_REASON, DropKind.NO_ROOM) }

        if (tried === plain) {
            stripNote = STRIP_PLAIN_NOTE

            // The second face or script word of the accent is dropped for good here: the origin reports it, as it does for a face the font cannot set.
            if (entries.first { it.item.slot == "headline" }.item.style.accent?.font != null)
                droppedAccentFace = true
        }

        return tried to fit
    }

    platesOff = false

    best?.let { (tried, fit, _) ->
        dropped += entries.map { it.item.slot }.filter { slot -> tried.none { it.item.slot == slot } }.map { DroppedSlot(it, ONE_LINE_REASON, DropKind.NO_ROOM) }

        return tried to fit
    }

    if (family == null)
        return entries to fitEntries(stack, entries, box, layout, spreads = true)

    stripNote = STRIP_FAMILY_NOTE

    return family to fitEntries(stack, family, box, layout, spreads = true)
}

/** Writes one try of a strip's headline to [BuildOptions.stripTrace] when a test asks for it. */
private fun LayoutBuilder.traceTry(tried: List<Entry>, entries: List<Entry>, plain: List<Entry>?, box: Box, fit: StackFit, verdict: String) {
    val trace = options.stripTrace ?: return
    val headline = tried.firstOrNull { it.item.slot == "headline" }

    val name = when {
        tried === plain -> "plain capitals"
        tried === entries -> "as the template has it"
        else -> "one try"
    }

    val result = when (fit) {
        is StackFit.Fitted -> "fits, headline ${fit.items.firstOrNull { it.slot == "headline" }?.size?.let { "%.1f".format(it) }} px, left out ${fit.dropped.map { it.slot }}, squeezed ${fit.squeezed.map { it.slot }}"
        is StackFit.Failed -> "fails at ${fit.slot}: ${fit.reason}, needs ${fit.neededPx?.toInt()} of ${fit.availablePx?.toInt()} px"
    }

    trace += "$name (slots ${tried.map { it.item.slot }}, headline up to ${headline?.item?.style?.maxLines} lines, from ${headline?.minSize?.let { "%.1f".format(it) }} px): the words are given ${box.width.toInt()} px; $result; $verdict"
}

/**
 * The [entries] with the headline's type contrast taken out: no second face and no script word for its accent word (and, with the plates off, no
 * plate); null when the headline has no accent, or none that a second face or a plate would set apart.
 */
private fun LayoutBuilder.plainEntries(entries: List<Entry>): List<Entry>? {
    val headline = entries.firstOrNull { it.item.slot == "headline" } ?: return null
    val accent = headline.item.style.accent ?: return null

    if (accent.font == null && !template.directed)
        return null

    val plainStyle = headline.item.style.copy(accent = accent.copy(font = null))
    val plain = Entry(headline.item.copy(style = plainStyle), headline.text, headline.font, headline.minSize, headline.maxSize)

    return entries.map { if (it === headline) plain else it }
}

/** The [entries] with the headline in the family's own type ([FamilyType]); null when the headline carries none. */
private fun LayoutBuilder.familyEntries(entries: List<Entry>): List<Entry>? {
    val headline = entries.firstOrNull { it.item.slot == "headline" }?.takeIf { it.item.familyType != null } ?: return null
    val type = checkNotNull(headline.item.familyType)
    val own = entryFor(headline.item.copy(gapBefore = type.gapBefore, style = type.style, familyType = null), headline.text)

    return entries.map { if (it === headline) own else it }
}

/** This entry with its text kept to at most [lines] lines and, when [least] is given, no smaller than that many px. */
private fun Entry.keptTo(lines: Int, least: Double?, down: Boolean = false): Entry {
    val floor = if (least == null) minSize else if (down) least else max(minSize, least)

    return Entry(item.keptToLines(lines), text, font, floor, max(floor, maxSize))
}

/** The slots a strip leaves out, in this order, before its headline is set under the size of the button's label. */
private val stripYield = listOf("subheadline", "eyebrow")

/**
 * The smallest size the button's label may be set at in a strip of a directed plan whose headline stands in [stack] and whose
 * button has a column of its own: the label's minimum. A headline is never set smaller than the label (the label goes to its
 * minimum first, in [fitItem], then [stripYield] go), so that it is the first thing read. Null where no such button is.
 */
private fun LayoutBuilder.stripLabelFloor(stack: StackSpec, layout: ClassLayout): Double? {
    if (!template.directed || aspectClassOf(format.width, format.height) != AspectClass.STRIP)
        return null

    if (stack.items.none { it.slot == "headline" })
        return null

    val button = layout.stacks.filter { it !== stack }.flatMap { it.items }.firstOrNull { it.slot == "cta" } ?: return null
    val label = contentFor("cta") ?: return null

    return entryFor(button, label).minSize
}

/** Whether the headline of [fit] is set under [label], the size of the button's label. */
private fun headlineBelow(fit: StackFit.Fitted, label: Double): Boolean =
    fit.items.firstOrNull { it.slot == "headline" }?.let { it.size < label - SIZE_TOLERANCE } ?: false

private const val SIZE_TOLERANCE = 0.01

/**
 * The fit of the items [stack] holds content for, set in [box] as [stackLayers] sets them; null when it has none. Nothing is
 * recorded: the stack above asks it where the drawn column below it begins ([columnFoot]).
 */
internal fun LayoutBuilder.fitColumn(stack: StackSpec, box: Box, layout: ClassLayout): StackFit? {
    val entries = stack.items.mapNotNull { item -> contentFor(item.slot)?.let { entryFor(item, it) } }

    return if (entries.isEmpty()) null else fitEntries(stack, entries, box, layout, spreads = false)
}

/**
 * The fit of [entries] in [box]; the headline of a directed template grows into the height its column leaves over, and when [spreads]
 * the gaps of its words in an upright frame then share what is still left ([spreadCapOf]).
 */
private fun LayoutBuilder.fitEntries(stack: StackSpec, entries: List<Entry>, box: Box, layout: ClassLayout, spreads: Boolean): StackFit {
    options.counts?.let { it.fits++ }

    return fitStack(
        width = box.width,
        height = box.height,
        items = entries.map { fitItem(it, stack, box) },
        dropOrder = layout.dropOrder,
        valign = stack.valign,
        legalRequired = content.legalRequired,
        clearance = CLEARANCE * frame.u,
        growHeadline = template.directed,
        spreadCap = if (spreads) spreadCapOf(stack) else 0.0,
        footed = spreads && footStack(stack, box, layout) != null
    )
}

/**
 * A column with no room inside the safe area (the story's bottom band, say) leaves out the slots the drop order allows
 * and fails the format for any that it does not.
 */
private fun LayoutBuilder.outsideSafeArea(stack: StackSpec, entries: List<Entry>, layout: ClassLayout): List<Layer> {
    for (entry in entries) {
        val slot = entry.item.slot
        val droppable = slot in layout.dropOrder && !(slot == "legal" && content.legalRequired)

        if (!droppable)
            abort(slot, "the \"${stack.id}\" column lies outside the safe area and ${slotSentenceName(slot)} cannot be left out")

        dropped += DroppedSlot(slot, "the column lies outside the safe area", DropKind.NO_ROOM)
    }

    return emptyList()
}

/**
 * The smallest size a required slot may be squeezed to: the button label 8 px, the headline 10 px on a banner (8 px on
 * a strip under [LOW_STRIP_HEIGHT] px tall once [LayoutBuilder.lowStripFloor] is set), else 0.6 of its minimum.
 */
internal fun LayoutBuilder.squeezeFloorOf(entry: Entry): Double = when (entry.item.slot) {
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
private fun LayoutBuilder.bannerHeadlineFloor(): Double {
    val lowStrip = format.height < LOW_STRIP_HEIGHT && aspectClassOf(format.width, format.height) == AspectClass.STRIP

    return if (lowStripFloor && lowStrip) LOW_STRIP_HEADLINE_FLOOR else BANNER_HEADLINE_FLOOR
}

/**
 * The largest size the label of [entry] may be set at: its own maximum, and in a strip of a directed plan, whose button has a
 * column of its own, no more than the headline was set at (the label goes down to its minimum before the headline is set
 * under it), but never under its minimum.
 */
private fun LayoutBuilder.labelCeiling(entry: Entry): Double {
    val headline = headlineSize
    val strip = aspectClassOf(format.width, format.height) == AspectClass.STRIP

    if (!template.directed || !strip || headline == null)
        return entry.maxSize

    return max(entry.minSize, min(entry.maxSize, headline))
}

/** The most lines [entry] may take at [size]: the template's own, or none at the squeeze floor, where the height decides. */
internal fun LayoutBuilder.maxLinesAt(entry: Entry, size: Double): Int? {
    val squeezeFloor = squeezeFloorOf(entry)

    return if (squeezeFloor < entry.minSize && size <= squeezeFloor + 0.01) null else entry.item.style.maxLines
}

/**
 * The gap before [entry]: the layout's own, except that the legal line of a directed design, set under the button of its stack, keeps at least
 * [FOLLOW_GAP_FLOOR_PX] under it, however small the frame's short side makes the layout's own gap (2 px at a banner 100 px high).
 */
private fun LayoutBuilder.gapBefore(entry: Entry, stack: StackSpec): Double {
    val own = frame.length(entry.item.gapBefore)

    if (!template.directed || entry.item.slot != "legal")
        return own

    val slots = stack.items.map { it.slot }
    val button = slots.indexOf("cta")

    return if (button in 0 until slots.indexOf("legal")) max(own, legalFloor()) else own
}

private fun LayoutBuilder.fitItem(entry: Entry, stack: StackSpec, box: Box): FitItem {
    val slot = entry.item.slot
    val gap = gapBefore(entry, stack)
    val squeezeFloor = squeezeFloorOf(entry)

    if (slot == "cta") {
        val circle = drawsDisc(entry, min(box.width, box.height))
        // A circle is as wide as it is high, so what it needs is one diameter and what the column allows is its shorter
        // side.
        val room = if (circle) min(box.width, box.height) else box.width
        val smallest = if (circle && template.directed) DISC_MIN_SHARE * frame.u else 0.0

        // A label that is wider than its column by no more than the rounding of a measured width is the column's width: the button of a directed template fits it, as the stack does its height.
        val roundingOf = if (template.directed) STACK_ROUNDING_PX else 0.01

        return FitItem(
            slot = slot,
            gapBefore = gap,
            minSize = entry.minSize,
            maxSize = labelCeiling(entry),
            squeezeFloor = squeezeFloor,
            yields = entry.item.yields
        ) { size ->
            val button = ctaFor(
                entry = entry,
                stack = stack,
                size = size,
                width = room,
                disc = circle
            )
            val (hugW, hugH) = ctaHugSize(button, renderContext)
            val w = if (circle) maxOf(hugW, hugH, smallest) else hugW
            val h = if (circle) w else hugH

            if (w <= room + roundingOf)
                ItemFit.Fits(w, h)
            else
                ItemFit.Misfit {
                    val needed = w.roundToInt()
                    val tried = size.roundToInt()
                    val allowed = room.roundToInt()
                    val reason = "the button label needs $needed px at $tried px; this column allows $allowed px"
                    MisfitDetail(reason, w, room)
                }
        }
    }

    val style = entry.item.style

    return FitItem(
        slot = slot,
        gapBefore = gap,
        minSize = entry.minSize,
        maxSize = entry.maxSize,
        squeezeFloor = squeezeFloor,
        yields = entry.item.yields,
        headroom = style.headroom
    ) { size ->
        // A squeezed headline that is already at its floor may take more lines than the template allows: the height
        // decides then.
        val lines = maxLinesAt(entry, size)

        if (asksTilt(entry))
            return@FitItem tiltedHeadlineFit(entry, stack, box, size, lines)

        val extent = measureText(
            text = entry.text,
            fontRef = entry.font,
            size = size,
            width = box.width,
            renderContext = renderContext,
            lineHeight = style.lineHeight,
            letterSpacing = style.letterSpacing,
            maxLines = lines,
            transform = style.transform,
            accent = accentOf(entry, size),
            align = stack.align
        )

        if (extent != null)
            inkFits(
                entry = entry,
                stack = stack,
                width = box.width,
                size = size,
                extentWidth = extent.width,
                extentHeight = extent.height,
                lines = max(style.maxLines, extent.lines)
            )
        else
            ItemFit.Misfit { whyNotText(entry, size, box.width) }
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
): ItemFit.Fits {
    val layer = textLayerAt(
        entry = entry,
        stack = stack,
        x = 0.0,
        y = 0.0,
        width = width,
        height = extentHeight,
        size = size,
        lines = lines
    )
    val measured = measureLayer(layer, renderContext)
    val ink = measured.bounds

    return ItemFit.Fits(
        width = extentWidth,
        height = extentHeight,
        inkAbove = -ink.y,
        inkBelow = ink.y + ink.height - extentHeight,
        accentFaceLast = measured.text?.accentFaceLast == true
    )
}

/** How the reason of a misfit begins when a word of the text is wider than the column at the smallest size, so that no try with those words fits. */
private const val WORD_TOO_WIDE = "a word of "

internal fun LayoutBuilder.whyNotText(entry: Entry, size: Double, width: Double): MisfitDetail {
    val style = entry.item.style
    val name = slotSentenceName(entry.item.slot)
    val loose = measureText(
        text = entry.text,
        fontRef = entry.font,
        size = size,
        width = width,
        renderContext = renderContext,
        lineHeight = style.lineHeight,
        letterSpacing = style.letterSpacing,
        maxLines = null,
        transform = style.transform,
        accent = accentOf(entry, size)
    )

    if (loose != null) {
        val minimum = size.roundToInt()

        return MisfitDetail(
            "$name needs ${loose.lines} lines at the $minimum px minimum; this column allows ${style.maxLines}",
            loose.lines * size * style.lineHeight,
            style.maxLines * size * style.lineHeight
        )
    }

    val widest = entry.text.split(whitespace).maxOf { word ->
        measureText(
            text = word,
            fontRef = entry.font,
            size = size,
            width = 100_000.0,
            renderContext = renderContext,
            lineHeight = style.lineHeight,
            letterSpacing = style.letterSpacing,
            maxLines = null,
            transform = style.transform
        )?.width ?: 0.0
    }
    val wide = widest.roundToInt()
    val at = size.roundToInt()
    val column = width.roundToInt()

    return MisfitDetail("$WORD_TOO_WIDE$name is $wide px wide at $at px; this column is $column px wide", widest, width)
}

internal fun extentX(align: HAlign, box: Box, width: Double): Double = when (align) {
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
): Layer.Text {
    val style = entry.item.style

    // A squeezed text may run to more lines than the template's own limit; the layer says so, or the renderer would cut
    // it again.
    val lines = if (placed.size < entry.minSize - 0.01) {
        val loose = measureText(
            text = entry.text,
            fontRef = entry.font,
            size = placed.size,
            width = box.width,
            renderContext = renderContext,
            lineHeight = style.lineHeight,
            letterSpacing = style.letterSpacing,
            maxLines = null,
            transform = style.transform,
            accent = accentOf(entry, placed.size)
        )
        max(style.maxLines, loose?.lines ?: 0)
    } else {
        style.maxLines
    }

    if (asksTilt(entry))
        return tiltedHeadlineLayer(entry, stack, box, y, placed)

    val layer = textLayerAt(
        entry = entry,
        stack = stack,
        x = box.x,
        y = y,
        width = box.width,
        height = placed.height,
        size = placed.size,
        lines = lines
    )

    if (entry.item.slot == "headline")
        headlineSize = placed.size

    // The headline of a directed plan that was not squeezed is set in the narrowest box that keeps its lines (HeadlineBalance.kt), and its subheadline in a
    // narrower box where that keeps it from ending on a single word (SubheadlineBalance.kt).
    val balances = template.directed && entry.item.slot == "headline" && placed.size >= entry.minSize - 0.01
    val balancesSub = template.directed && options.polishWords && entry.item.slot == "subheadline" && placed.size >= entry.minSize - 0.01

    val balanced = when {
        balances -> balancedHeadline(layer, box, stack.align)
        balancesSub -> balancedSubheadline(layer, box, stack.align)
        else -> layer
    }

    copyBoxes += if (balanced === layer) {
        Box(
            x = extentX(stack.align, box, placed.width),
            y = y,
            width = placed.width,
            height = placed.height
        )
    } else {
        Box(
            x = balanced.x,
            y = y,
            width = balanced.width,
            height = placed.height
        )
    }

    // The face a word accent asked for is dropped for good here, in the layer that is written: this is what the origin
    // reports, once per build.
    wantedAccent(entry, placed.size)?.let { if (faceLost(entry, it)) droppedAccentFace = true }

    val kept = if (entry.item.slot == "headline") accentKeptOnOneLine(balanced) else balanced

    return kept.copy(fit = TextFit(min(entry.minSize, placed.size), placed.size, lines))
}

/**
 * The accent [entry]'s headline asks for at [size], with the color that stands out ([headlineAccent]): null when there is
 * none to draw.
 */
internal fun LayoutBuilder.wantedAccent(entry: Entry, size: Double): TextAccent? {
    val style = entry.item.style

    return style.accent?.let {
        headlineAccent(
            spec = it,
            words = style.color,
            sizePx = size,
            weight = entry.font.weight,
            tokens = tokens,
            plates = template.directed && !platesOff
        )
    }
}

/**
 * Whether the face of the word [accent] sets apart cannot set it: the second face is not registered or has no glyph for
 * the word, as the drawer finds it (accentFaceDropped).
 */
internal fun LayoutBuilder.faceLost(entry: Entry, accent: TextAccent): Boolean {
    val text = applyTransform(entry.text, entry.item.style.transform, renderContext.locale)

    return accentFaceDropped(text, accent, renderContext)
}

/**
 * The accent [entry]'s headline is written with at [size], and so measured with: the one [wantedAccent] names, in the
 * headline's own face where its second face cannot set the word. The fit, the line count and the layer all take it from
 * here, so that a line is measured as it is drawn.
 */
internal fun LayoutBuilder.accentOf(entry: Entry, size: Double): TextAccent? {
    val accent = wantedAccent(entry, size) ?: return null

    return if (faceLost(entry, accent)) accent.copy(font = null) else accent
}

/** The text layer of [entry] set at [size] in the column [width] px wide at ([x], [y]), with room for [lines] lines. */
internal fun LayoutBuilder.textLayerAt(
    entry: Entry,
    stack: StackSpec,
    x: Double,
    y: Double,
    width: Double,
    height: Double,
    size: Double,
    lines: Int
): Layer.Text {
    val slot = entry.item.slot
    val style = entry.item.style

    return Layer.Text(
        id = slot,
        name = layerNames.getValue(slot),
        slot = slot,
        link = links.getValue(slot),
        x = x,
        y = y,
        width = width,
        height = height,
        text = entry.text,
        font = entry.font,
        fontSize = size,
        fit = TextFit(size, size, lines),
        lineHeight = style.lineHeight,
        letterSpacing = style.letterSpacing,
        align = stack.align,
        verticalAlign = VAlign.TOP,
        color = style.color,
        transform = style.transform,
        accent = accentOf(entry, size)
    )
}

/**
 * The button at [size] for a column [width] px wide: as the template draws it when it fits, otherwise without its icon,
 * then with its padding cut to 60 percent, so a long label (Spanish) still gets a button. The padding on each side does
 * not go below half the label's size (or what the template draws, if that is less) on the way: the label shrinks first.
 * Only a label already squeezed to its floor gets its padding cut to 30 percent as the very last step, so that the
 * longest copy still gets a button.
 */
private fun LayoutBuilder.ctaFor(entry: Entry, stack: StackSpec, size: Double, width: Double, disc: Boolean): Layer.Cta {
    // What a button needs of the room [width] is its width, and for a disc its diameter: the larger of the two sides it
    // hugs.
    fun needed(layer: Layer.Cta) = ctaHugSize(layer, renderContext).let { (w, h) -> if (disc) max(w, h) else w }

    val full = ctaPrototype(entry, stack, size, disc)

    if (needed(full) <= width + 0.01)
        return full

    val bare = full.copy(icon = CtaIcon.NONE)

    if (needed(bare) <= width + 0.01)
        return bare

    val tight = bare.copy(paddingX = max(bare.paddingX * 0.6, min(bare.paddingX, MIN_CTA_PADDING * size)))

    if (needed(tight) <= width + 0.01)
        return tight

    return if (size <= squeezeFloorOf(entry) + 0.01) bare.copy(paddingX = bare.paddingX * 0.3) else tight
}

/** Whether the button of [entry] is a circle: as wide as it is high (the plan's circle button, PlanCompiler.kt). */
private fun isCircle(entry: Entry): Boolean = entry.item.cta?.radius == "circle"

/**
 * Whether the circle button of [entry] is drawn as a disc in a column that allows a diameter of [room] px: always, except in
 * the template of a directed plan, where a disc with less room than [DISC_MIN_SHARE] of the short side is drawn as a pill.
 */
private fun LayoutBuilder.drawsDisc(entry: Entry, room: Double): Boolean =
    isCircle(entry) && (!template.directed || room >= DISC_MIN_SHARE * frame.u)

/**
 * A button at [size]: the padding follows the label's size, so a button that shrinks keeps its shape.
 * Position and width are placeholders; [ctaHugSize] answers for the label.
 */
private fun LayoutBuilder.ctaPrototype(
    entry: Entry,
    stack: StackSpec,
    size: Double,
    disc: Boolean,
    x: Double = 0.0,
    y: Double = 0.0
): Layer.Cta {
    val spec = entry.item.cta ?: abort("cta", "the template gives the button no style")
    val style = entry.item.style
    val scale = size / entry.maxSize

    // A disc has the same air on every side of its label, so that it is not wider than it needs to be.
    val padY = frame.length(spec.padY) * scale
    val padX = if (disc) padY else frame.length(spec.padX) * scale

    return Layer.Cta(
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
        fill = Fill.Solid(spec.fill),
        stroke = spec.stroke?.let { Stroke(it.color, frame.length(it.width)) },
        cornerRadius = if (spec.radius == "pill" || isCircle(entry)) 0.0 else frame.length(spec.radius),
        paddingX = padX,
        paddingY = padY,
        icon = if (options.stripYield.noArrow) CtaIcon.NONE else spec.icon,
        letterSpacing = style.letterSpacing,
        transform = style.transform,
        hug = true,
        anchor = stack.align
    )
}

private fun LayoutBuilder.ctaLayer(entry: Entry, stack: StackSpec, box: Box, y: Double, placed: PlacedItem): Layer.Cta {
    val x = extentX(stack.align, box, placed.width)
    val disc = drawsDisc(entry, min(box.width, box.height))
    val room = if (disc) min(box.width, box.height) else box.width
    val sized = ctaFor(
        entry = entry,
        stack = stack,
        size = placed.size,
        width = room,
        disc = disc
    )
    val proto = sized.copy(x = x, y = y)
    val radius = if (entry.item.cta?.radius == "pill" || isCircle(entry)) placed.height / 2 else proto.cornerRadius
    copyBoxes += Box(
        x = x,
        y = y,
        width = placed.width,
        height = placed.height
    )

    // A disc does not hug its label: it keeps the diameter it was fitted to, and the label sits in its middle.
    return proto.copy(width = placed.width, height = placed.height, cornerRadius = radius, hug = proto.hug && !disc)
}
