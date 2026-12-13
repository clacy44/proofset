package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.document.SqueezedSlot
import io.github.clacy44.creative.pipeline.document.style.VAlign
import io.github.clacy44.creative.pipeline.render.draw.LINE_INK_CLEAR_EM
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Absolute floors in pixels, applied after a template's own minimum is evaluated. */
internal val sizeFloors = mapOf(
    "eyebrow" to 9.0,
    "headline" to 14.0,
    "subheadline" to 10.0,
    "cta" to 10.0,
    "legal" to 8.0,
    "badge" to 10.0
)

private const val SCALE_STEP = 0.05

/** The headline of a directed template grows into the height left over until the interval it is sought in is under this many px. */
internal const val HEADLINE_GROW_STEP_PX = 0.5

/** The scale runs from 1.00 down to 0.00 in 20 steps; the 21st is the last whatever the sizes are. */
private const val MAX_SCALE_STEPS = 20

/** A squeeze takes at most this many half-pixel steps (5000 px), however large the size it starts from. */
private const val MAX_SQUEEZE_STEPS = 10_000
private const val HEIGHT_TOLERANCE = 0.01

/**
 * px: how far past its column a stack of a directed template may reach, in height, or a button in width, and still fit: the rounding of a measured line, which the drawing allows too (a text may be this much taller than its box).
 * It is the rounding of a pixel and no lower floor: a stack or a label under a lower size is never accepted for it.
 */
internal const val STACK_ROUNDING_PX = 0.5

/**
 * The reason a slot that the fit left out for room is given, as the review and the report print it after "The legal line was left out: ". It says what was tried in plain words and no measure of the column,
 * which a person cannot read and which is not the room a line was offered (the legal line may be given the free gap above it).
 */
internal const val NO_ROOM_REASON = "there is no room for it at this size"

/** What one item needs at one size: its width and height, or why it cannot be set in the column at that size. */
sealed interface ItemFit {
    /**
     * [inkAbove] and [inkBelow] say how far the drawn ink reaches above the item's top and below its bottom, in px;
     * negative when it stays inside.
     */
    class Fits(
        val width: Double,
        val height: Double,
        val inkAbove: Double = 0.0,
        val inkBelow: Double = 0.0,
        /** True where the last line of the item holds a word in a face of its own: its tail reaches past the line, so the item below stands [LINE_INK_CLEAR_EM] of the size clear of the ink. */
        val accentFaceLast: Boolean = false
    ) : ItemFit

    /**
     * Why an item does not fit; [describe] runs only when the answer is used, because the fit tries many sizes. The
     * numbers are in px along the axis that failed.
     */
    class Misfit(describe: () -> MisfitDetail) : ItemFit {
        private val detail by lazy(describe)
        val reason: String get() = detail.reason
        val needed: Double? get() = detail.needed
        val available: Double? get() = detail.available
    }
}

class MisfitDetail(
    val reason: String,
    val needed: Double? = null,
    val available: Double? = null
)

/**
 * One item of a stack: [measure] answers for a size in px. [maxSize] and [minSize] already include the floors. A
 * required item may be squeezed below its [minSize], down to [squeezeFloor], when it cannot be set at its minimum (the
 * default: no squeeze).
 */
class FitItem(
    val slot: String,
    val gapBefore: Double,
    val minSize: Double,
    val maxSize: Double,
    val squeezeFloor: Double = minSize,
    /**
     * True: the item is kept only while it costs the others little (see [YIELD_TOLERANCE]); a required legal line never
     * yields.
     */
    val yields: Boolean = false,
    /**
     * How far above its usual maximum this item may be set: [maxSize] is [walkBase] times [headroom], and 1.0 (every
     * item of a built-in family) means none. The walk of [StackColumn.shrinkTogether] starts at the headroom and steps
     * down by [SCALE_STEP] to 1.0, where it is the walk of an item with none, so that every size such an item could be
     * set at without the headroom is still tried, in the same order after the larger ones: what fitted before fits now
     * at a size at least as large.
     */
    val headroom: Double = 1.0,
    val measure: (size: Double) -> ItemFit
) {

    /**
     * The maximum the scale of 1.0 stands for: the size of the walk's step 1.0, below which the item is set as it
     * always was.
     */
    internal val walkBase: Double get() = maxSize / headroom

    internal fun isFinite() = gapBefore.isFinite() && minSize.isFinite() && maxSize.isFinite() && squeezeFloor.isFinite()

    /** The same item with a lower minimum: what a squeeze changes. */
    internal fun withMinimum(size: Double) = FitItem(
        slot = slot,
        gapBefore = gapBefore,
        minSize = size,
        maxSize = max(maxSize, size),
        squeezeFloor = squeezeFloor,
        yields = yields,
        headroom = headroom,
        measure = measure
    )
}

/** An item as placed: its [size], extent, and [y] from the top of the stack box. */
class PlacedItem(
    val slot: String,
    val size: Double,
    val width: Double,
    val height: Double,
    val y: Double,
    /** How far the drawn ink of the item reaches below its bottom, in px; negative when it stays inside ([ItemFit.Fits.inkBelow]). */
    val inkBelow: Double = 0.0
)

private const val SQUEEZE_STEP = 0.5

/** The rows of room that may lie between words at their head and the button in the column's foot; more goes above the eyebrow. */
private const val FOOT_ROOM_ROWS = 2

sealed interface StackFit {
    class Fitted(
        val items: List<PlacedItem>,
        val dropped: List<DroppedSlot>,
        val squeezed: List<SqueezedSlot> = emptyList(),
        /** The px that the spread added to the gaps ([spreadGaps]); 0 for a column that does not spread. */
        val spread: Double = 0.0
    ) : StackFit

    class Failed(
        val slot: String,
        val reason: String,
        val neededPx: Double?,
        val availablePx: Double?
    ) : StackFit
}

/**
 * How much smaller than they would be without it the other items of a stack may be set to keep an item that
 * [FitItem.yields]: a legal line on a small banner is not worth a headline 30 percent smaller, on a large one a few
 * percent is.
 */
internal const val YIELD_TOLERANCE = 0.15

/**
 * Fits the items of one column of [width] x [height] px. An item that [FitItem.yields] (and is not a required
 * legal line) is put in only when the others lose at most [YIELD_TOLERANCE] of their size and none of them is left out
 * for it; otherwise it is left out for room, and the others are fitted as if it were not there. A positive [clearance]
 * (px) widens a gap between two items whose ink would otherwise come closer than that; it never narrows one, and a
 * clearance of 0 leaves every gap as the layout gives it. With [growHeadline] (a directed template), a stack that fitted at the
 * scale's sizes gives its headline alone the height that is left over, up to its maximum and its line limit; the other items
 * keep the sizes the scale gave them. A nonzero [spreadCap] (px; negative in a skyscraper's column, which groups its words, [groupedGaps]) then shares the height that is still left between the gaps before the
 * button and before the subheadline, each growing by at most that ([spreadGaps]); 0.0 leaves every gap as it was. A spreading column whose
 * button is [footed] below it (not in its items) sets its words at the head instead, with at most two rows of room before the foot.
 */
fun fitStack(
    width: Double,
    height: Double,
    items: List<FitItem>,
    dropOrder: List<String>,
    valign: VAlign,
    legalRequired: Boolean = false,
    clearance: Double = 0.0,
    growHeadline: Boolean = false,
    spreadCap: Double = 0.0,
    footed: Boolean = false
): StackFit = StackColumn(width, height, dropOrder, valign, legalRequired, clearance, growHeadline, spreadCap, footed).fit(items)

private fun keepsTheOthers(
    with: StackFit.Fitted,
    without: StackFit.Fitted,
    soft: List<FitItem>,
    core: List<FitItem>
): Boolean {
    if (with.items.size != without.items.size + soft.size)
        return false

    if (with.dropped.map { it.slot } != without.dropped.map { it.slot })
        return false

    // An item's headroom is no loss to measure the soft item's cost against: the size it would have had without any is
    // what the others lose at most [YIELD_TOLERANCE] of.
    return without.items.all { base ->
        val usual = min(base.size, core.firstOrNull { it.slot == base.slot }?.walkBase ?: base.size)
        val kept = with.items.firstOrNull { it.slot == base.slot } ?: return@all false
        kept.size >= usual * (1 - YIELD_TOLERANCE) - 0.01
    }
}

/** The [items] of a stack with their minimums lowered, and the [attempt] that fits them. */
private data class Squeezed(
    val items: List<FitItem>,
    val attempt: Attempt
)

/** One try at a scale: [gaps] holds the gap before each item as placed, the first being unused. */
private class Attempt(
    val fitted: Boolean,
    val sizes: List<Double>,
    val fits: List<ItemFit>,
    val total: Double,
    val gaps: List<Double>
)

/** Px added so that rounding never leaves two inks a hair inside the spacing rule. */
private const val INK_MARGIN = 0.01

/** One column of [width] x [height] px and the rules every step of fitting a stack into it shares. */
private class StackColumn(
    val width: Double,
    val height: Double,
    val dropOrder: List<String>,
    val valign: VAlign,
    val legalRequired: Boolean,
    val clearance: Double,
    val growHeadline: Boolean,
    val spreadCap: Double,
    val footed: Boolean
) {

    /** How far past [height] a stack may reach and still fit: [STACK_ROUNDING_PX] in a directed template, which [growHeadline] stands for, else the exact fit the standard designs are pinned to. */
    private val tolerance: Double = if (growHeadline) STACK_ROUNDING_PX else HEIGHT_TOLERANCE

    /** The fit of [items] in this column: the soft items stay only while they cost the others little. */
    fun fit(items: List<FitItem>): StackFit {
        items.firstOrNull { !it.isFinite() }?.let {
            return StackFit.Failed(
                slot = it.slot,
                reason = "a size or a gap of the layout is not finite, so the text cannot be fitted",
                neededPx = null,
                availablePx = null
            )
        }

        val soft = items.filter { it.yields && !isRequiredLegal(it.slot) }

        if (soft.isEmpty())
            return fitAll(items)

        val core = items.filter { it !in soft }
        val without = fitAll(core)

        if (without !is StackFit.Fitted)
            return fitAll(items)

        val with = fitAll(items)

        if (with is StackFit.Fitted && keepsTheOthers(with, without, soft, core))
            return with

        val left = soft.map { DroppedSlot(it.slot, NO_ROOM_REASON, DropKind.NO_ROOM) }
        return StackFit.Fitted(without.items, without.dropped + left, without.squeezed)
    }

    /** Whether [slot] is the legal line and the brief marks it required, so that it is never dropped. */
    private fun isRequiredLegal(slot: String) = slot == "legal" && legalRequired

    /**
     * Fits the items of one column of [width] x [height] px. One scale shrinks every item together, from 1.00 in
     * steps of 0.05 until each is at its minimum, which keeps the hierarchy; when even that does not fit, the first
     * slot of [dropOrder] that is still in the stack is dropped and the fit starts again from full size.
     * [legalRequired] makes the legal line undroppable. When nothing is left to drop the result names the item that
     * falls shortest.
     */
    private fun fitAll(items: List<FitItem>): StackFit {
        var live = items
        val dropped = mutableListOf<DroppedSlot>()

        while (live.isNotEmpty()) {
            val walked = shrinkTogether(live)

            // Only a stack that fitted at the scale's sizes has height left over: a squeezed one has none.
            if (walked.fitted)
                return fitted(Squeezed(live, grown(live, walked)), items, dropped)

            val squeezedMisfits = squeezeMisfits(live, walked)

            if (squeezedMisfits.attempt.fitted)
                return fitted(squeezedMisfits, items, dropped)

            val victim = dropOrder.firstOrNull { slot -> live.any { it.slot == slot } && !isRequiredLegal(slot) }

            if (victim == null) {
                // Nothing optional is left to give up: the required items shrink below their minimums, the headline
                // first.
                val squeezed = squeezeForHeight(squeezedMisfits.items)

                if (squeezed.attempt.fitted)
                    return fitted(squeezed, items, dropped)

                return failure(squeezed.items, squeezed.attempt)
            }

            live = live.filter { it.slot != victim }
            dropped += DroppedSlot(victim, NO_ROOM_REASON, DropKind.NO_ROOM)
        }

        return StackFit.Fitted(items = emptyList(), dropped = dropped)
    }

    private fun fitted(squeeze: Squeezed, original: List<FitItem>, dropped: List<DroppedSlot>): StackFit.Fitted {
        val gaps = spreadOf(squeeze.items, squeeze.attempt)
        val placed = place(squeeze.items, squeeze.attempt, gaps)
        val squeezed = placed.mapNotNull { item ->
            val minimum = original.first { it.slot == item.slot }.minSize

            if (item.size < minimum - 0.01) SqueezedSlot(item.slot, item.size, minimum) else null
        }

        return StackFit.Fitted(placed, dropped, squeezed, gaps.sum() - squeeze.attempt.gaps.sum())
    }

    /**
     * An item that cannot be set in the column at its minimum (its label is too wide, its lines too many) and may be
     * squeezed gets the largest size, at most 0.5 px steps below its minimum, at which it can; giving up other slots
     * would not help it. Returns the items with their new minimums and the fit of them.
     */
    private fun squeezeMisfits(items: List<FitItem>, attempt: Attempt): Squeezed {
        val squeezable = items.indices.filter {
            attempt.fits[it] is ItemFit.Misfit && items[it].squeezeFloor < items[it].minSize
        }

        if (squeezable.isEmpty())
            return Squeezed(items, attempt)

        val lowered = items.mapIndexed { i, item ->
            if (i !in squeezable) item else item.withMinimum(largestSettable(item))
        }

        return Squeezed(lowered, shrinkTogether(lowered))
    }

    /** The largest size, in 0.5 px steps below its minimum, at which [item] can be set at all; at least its floor. */
    private fun largestSettable(item: FitItem): Double {
        var size = item.minSize - SQUEEZE_STEP
        var steps = 0

        while (size > item.squeezeFloor && item.measure(size) !is ItemFit.Fits && steps++ < MAX_SQUEEZE_STEPS)
            size -= SQUEEZE_STEP

        return max(size, item.squeezeFloor)
    }

    /**
     * Required items that are tall in total shrink below their minimums one step at a time: the headline first, then
     * the button. The walk stops at the first size that fits the column within [tolerance], as it always did; the rounding that [tolerance]
     * allows is for a measure that rounds and is no room to squeeze into, so one step further is tried for a size that fits exactly, and kept where it does, and else the first fit within the rounding stands.
     */
    private fun squeezeForHeight(items: List<FitItem>): Squeezed {
        var current = items
        var attempt = shrinkTogether(current)
        val order = current.indices
            .filter { current[it].squeezeFloor < current[it].minSize }
            .sortedBy { squeezePriority(current[it].slot) }

        var fittedAt: Int? = null

        for (index in order) {
            val floor = current[index].squeezeFloor
            var size = current[index].minSize
            var steps = 0

            while (!attempt.fitted && size > floor && steps++ < MAX_SQUEEZE_STEPS) {
                size = max(floor, size - SQUEEZE_STEP)
                current = current.mapIndexed { i, item -> if (i == index) item.withMinimum(size) else item }
                attempt = shrinkTogether(current)
            }

            if (attempt.fitted) {
                fittedAt = index
                break
            }
        }

        // The first fit within the rounding is not exact: one step further is tried, and kept only if it is.
        val at = fittedAt

        if (at != null && attempt.total > height + HEIGHT_TOLERANCE && current[at].minSize > current[at].squeezeFloor) {
            val lowered = current.mapIndexed { i, item -> if (i == at) item.withMinimum(max(item.squeezeFloor, item.minSize - SQUEEZE_STEP)) else item }
            val exact = shrinkTogether(lowered, HEIGHT_TOLERANCE)

            if (exact.fitted)
                return Squeezed(lowered, exact)
        }

        return Squeezed(current, attempt)
    }

    /**
     * The template's [gap], widened only when the inks of [upper] and [lower] would be closer than [clearance], and, below an item whose last line holds a word in a face of its own
     * ([ItemFit.Fits.accentFaceLast]), closer than [LINE_INK_CLEAR_EM] of the [upperSize] the item is set at.
     */
    private fun gapBetween(gap: Double, upper: ItemFit.Fits, lower: ItemFit.Fits, upperSize: Double): Double {
        if (clearance <= 0.0)
            return gap

        val wide = max(gap, clearance + upper.inkBelow + lower.inkAbove + INK_MARGIN)

        return if (upper.accentFaceLast) max(wide, upper.inkBelow + lower.inkAbove + LINE_INK_CLEAR_EM * upperSize) else wide
    }

    private fun shrinkTogether(items: List<FitItem>, allowed: Double = tolerance): Attempt {
        // The steps above 1.0, for items with headroom: from the largest headroom down by SCALE_STEP while above 1.0,
        // then the walk every item has had, 1.00 down to 0.00.
        val top = items.maxOf { it.headroom }
        val above = if (top <= 1.0 + 1e-9) 0 else ceil((top - 1.0) / SCALE_STEP - 1e-9).toInt()
        var step = 0

        while (true) {
            val scale = if (step < above) top - SCALE_STEP * step else max(0.0, 1.0 - SCALE_STEP * (step - above))
            val attempt = attemptAt(items, scale, allowed)

            if (attempt.fitted)
                return attempt

            val walkedOut = step - above >= MAX_SCALE_STEPS || items.all { it.walkBase * scale <= it.minSize }

            if (step >= above && walkedOut)
                return attempt

            step++
        }
    }

    /** One try of [items] at [scale]: every size, its fit, the gaps as placed and the total height. */
    private fun attemptAt(items: List<FitItem>, scale: Double, allowed: Double = tolerance): Attempt =
        attemptSized(items, items.map { max(it.minSize, min(it.maxSize, it.walkBase * scale)) }, allowed = allowed)

    /**
     * The [attempt] that fitted with the headline set as large as the height left over allows, when this column grows it: the
     * largest size, found in steps of [HEADLINE_GROW_STEP_PX], between the headline's size in [attempt] and its maximum at which
     * the stack still fits. The measure of the headline holds its line limit and its width, so it may take more lines. In a column that
     * groups its words ([grouped]) the sizes the bisection did not reach are then read from the largest down, since a headline that must
     * take the same lines turned as level ([tiltTry]) fits at the sizes where it has one more line and not at those below them, and so
     * the larger size beyond a size that does not fit is found; every other item keeps its size. The [attempt] itself comes back when
     * nothing grows, or when the grown size does not fit once it is tried.
     */
    private fun grown(items: List<FitItem>, attempt: Attempt): Attempt {
        val index = items.indexOfFirst { it.slot == "headline" }

        if (!growHeadline || index < 0)
            return attempt

        // A headline that grows is accepted only where it fits the column: the rounding that [tolerance] allows is for the measure of a line that rounds, and is not headroom to grow into.
        val sizedAt = { size: Double ->
            attemptSized(items, attempt.sizes.mapIndexed { i, was -> if (i == index) size else was }, attempt, HEIGHT_TOLERANCE)
        }
        var low = attempt.sizes[index]
        var high = items[index].maxSize

        while (high - low >= HEADLINE_GROW_STEP_PX) {
            val middle = (low + high) / 2

            if (sizedAt(middle).fitted)
                low = middle
            else
                high = middle
        }

        val bisected = sizedAt(low).takeIf { it.fitted } ?: attempt

        if (!grouped)
            return bisected

        var size = items[index].maxSize

        while (size >= low + HEADLINE_GROW_STEP_PX) {
            val larger = sizedAt(size)

            if (larger.fitted)
                return larger

            size -= HEADLINE_GROW_STEP_PX
        }

        return bisected
    }

    /**
     * One try of [items] at [sizes]: the fit of each, the gaps as placed and the total height. An item whose size is the
     * one [known] was made at keeps that fit instead of being measured again.
     */
    private fun attemptSized(items: List<FitItem>, sizes: List<Double>, known: Attempt? = null, allowed: Double = tolerance): Attempt {
        val fits = items.mapIndexed { i, item ->
            if (known != null && known.sizes[i] == sizes[i]) known.fits[i] else item.measure(sizes[i])
        }
        val allFit = fits.all { it is ItemFit.Fits }
        val gaps = items.mapIndexed { i, item ->
            if (i > 0 && allFit)
                gapBetween(item.gapBefore, fits[i - 1] as ItemFit.Fits, fits[i] as ItemFit.Fits, sizes[i - 1])
            else
                item.gapBefore
        }

        val total = if (allFit) {
            fits.mapIndexed { i, fit -> (fit as ItemFit.Fits).height + if (i > 0) gaps[i] else 0.0 }.sum()
        } else {
            Double.MAX_VALUE
        }

        return Attempt(
            fitted = total <= height + allowed,
            sizes = sizes,
            fits = fits,
            total = total,
            gaps = gaps
        )
    }

    /** The gaps of [attempt] after the spread has shared the height that is left over ([spreadGaps]); as they were with no [spreadCap]. */
    private fun spreadOf(items: List<FitItem>, attempt: Attempt): List<Double> = when {
        spreadCap == 0.0 || headed(items) -> attempt.gaps
        grouped -> groupedGaps(items.map { it.slot }, attempt.gaps, height - attempt.total, -spreadCap, 2)
        else -> spreadGaps(items.map { it.slot }, attempt.gaps, height - attempt.total, spreadCap, if (valign == VAlign.MIDDLE) 2 else 1)
    }

    /** True for a column that groups its words ([spreadCap] negative, [spreadCapOf]): its gaps stay within twice the stack's own largest, and the words stand in the middle of the column. */
    private val grouped: Boolean get() = spreadCap < 0.0

    /**
     * True when the words of a spreading column stand at their head ([spreadCap] > 0, a headline and no button in the stack, and the button
     * [footed] in the column's foot below it): the room between them is the gap before the button and the words stay together.
     */
    private fun headed(items: List<FitItem>): Boolean =
        spreadCap != 0.0 && footed && items.any { it.slot == "headline" } && items.none { it.slot == "cta" }

    private fun place(items: List<FitItem>, attempt: Attempt, gaps: List<Double>): List<PlacedItem> {
        // With no spread the gaps are the attempt's own, and its total is exact: adding and taking back their sum would move a centered column by a rounding.
        val total = if (gaps === attempt.gaps) attempt.total else attempt.total + gaps.sum() - attempt.gaps.sum()

        var y = when {
            // At the head, the room before the foot being at most two rows ([spreadCap] is one); what is over goes above the eyebrow.
            headed(items) -> max(0.0, height - total - FOOT_ROOM_ROWS * abs(spreadCap))
            grouped -> (height - total) / 2
            valign == VAlign.TOP -> 0.0
            valign == VAlign.MIDDLE -> (height - total) / 2
            else -> height - total
        }

        return items.mapIndexed { i, item ->
            val fit = attempt.fits[i] as ItemFit.Fits

            if (i > 0)
                y += gaps[i]

            val placed = PlacedItem(
                slot = item.slot,
                size = attempt.sizes[i],
                width = fit.width,
                height = fit.height,
                y = y,
                inkBelow = fit.inkBelow
            )
            placed.also { y += fit.height }
        }
    }

    private fun failure(items: List<FitItem>, attempt: Attempt): StackFit.Failed {
        val misfits = items.indices.mapNotNull { i -> (attempt.fits[i] as? ItemFit.Misfit)?.let { items[i] to it } }

        if (misfits.isNotEmpty()) {
            val (item, misfit) = misfits.maxBy { (_, candidate) ->
                (candidate.needed ?: 0.0) - (candidate.available ?: 0.0)
            }

            return StackFit.Failed(
                slot = item.slot,
                reason = misfit.reason,
                neededPx = misfit.needed,
                availablePx = misfit.available
            )
        }

        val tallest = items.indices.maxBy { (attempt.fits[it] as ItemFit.Fits).height }
        val slot = items[tallest].slot
        val needed = attempt.total
        val required = needed.roundToInt()
        val allowed = height.roundToInt()
        val reason = "the stack needs $required px of height at the smallest sizes; this column allows $allowed px"

        return StackFit.Failed(
            slot = slot,
            reason = reason,
            neededPx = needed,
            availablePx = height
        )
    }
}

private fun squeezePriority(slot: String) = when (slot) {
    "headline" -> 0
    "cta" -> 1
    else -> 2
}
