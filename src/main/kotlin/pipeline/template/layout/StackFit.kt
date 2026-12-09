package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.document.SqueezedSlot
import io.github.clacy44.creative.pipeline.document.style.VAlign
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Absolute floors in pixels, applied after a template's own minimum is evaluated (C.5). */
internal val sizeFloors = mapOf(
    "eyebrow" to 9.0,
    "headline" to 14.0,
    "subheadline" to 10.0,
    "cta" to 10.0,
    "legal" to 8.0,
    "badge" to 10.0
)

private const val SCALE_STEP = 0.05

/** The scale runs from 1.00 down to 0.00 in 20 steps; the 21st is the last whatever the sizes are. */
private const val MAX_SCALE_STEPS = 20

/** A squeeze takes at most this many half-pixel steps (5000 px), however large the size it starts from. */
private const val MAX_SQUEEZE_STEPS = 10_000
private const val HEIGHT_TOLERANCE = 0.01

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
        val inkBelow: Double = 0.0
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
    val y: Double
)

private const val SQUEEZE_STEP = 0.5

sealed interface StackFit {
    class Fitted(
        val items: List<PlacedItem>,
        val dropped: List<DroppedSlot>,
        val squeezed: List<SqueezedSlot> = emptyList()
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
 * Fits the items of one column of [width] x [height] px (C.5). An item that [FitItem.yields] (and is not a required
 * legal line) is put in only when the others lose at most [YIELD_TOLERANCE] of their size and none of them is left out
 * for it; otherwise it is left out for room, and the others are fitted as if it were not there. A positive [clearance]
 * (px) widens a gap between two items whose ink would otherwise come closer than that; it never narrows one, and a
 * clearance of 0 leaves every gap as the layout gives it.
 */
fun fitStack(
    width: Double,
    height: Double,
    items: List<FitItem>,
    dropOrder: List<String>,
    valign: VAlign,
    legalRequired: Boolean = false,
    clearance: Double = 0.0
): StackFit = StackColumn(width, height, dropOrder, valign, legalRequired, clearance).fit(items)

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
    val clearance: Double
) {

    private val noRoom: String get() = "not enough room at ${width.roundToInt()} x ${height.roundToInt()} px"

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

        val left = soft.map { DroppedSlot(it.slot, noRoom, DropKind.NO_ROOM) }
        return StackFit.Fitted(without.items, without.dropped + left, without.squeezed)
    }

    /** Whether [slot] is the legal line and the brief marks it required, so that it is never dropped. */
    private fun isRequiredLegal(slot: String) = slot == "legal" && legalRequired

    /**
     * Fits the items of one column of [width] x [height] px (C.5). One scale shrinks every item together, from 1.00 in
     * steps of 0.05 until each is at its minimum, which keeps the hierarchy; when even that does not fit, the first
     * slot of [dropOrder] that is still in the stack is dropped and the fit starts again from full size.
     * [legalRequired] makes the legal line undroppable. When nothing is left to drop the result names the item that
     * falls shortest.
     */
    private fun fitAll(items: List<FitItem>): StackFit {
        var live = items
        val dropped = mutableListOf<DroppedSlot>()

        while (live.isNotEmpty()) {
            var attempt = shrinkTogether(live)
            var placedItems = live

            if (!attempt.fitted) {
                val squeezed = squeezeMisfits(live, attempt)
                placedItems = squeezed.items
                attempt = squeezed.attempt
            }

            if (attempt.fitted)
                return fitted(Squeezed(placedItems, attempt), items, dropped)

            val victim = dropOrder.firstOrNull { slot -> live.any { it.slot == slot } && !isRequiredLegal(slot) }

            if (victim == null) {
                // Nothing optional is left to give up: the required items shrink below their minimums, the headline
                // first.
                val squeezed = squeezeForHeight(placedItems)

                if (squeezed.attempt.fitted)
                    return fitted(squeezed, items, dropped)

                return failure(squeezed.items, squeezed.attempt)
            }

            live = live.filter { it.slot != victim }
            dropped += DroppedSlot(victim, noRoom, DropKind.NO_ROOM)
        }

        return StackFit.Fitted(items = emptyList(), dropped = dropped)
    }

    private fun fitted(squeeze: Squeezed, original: List<FitItem>, dropped: List<DroppedSlot>): StackFit.Fitted {
        val placed = place(squeeze.items, squeeze.attempt)
        val squeezed = placed.mapNotNull { item ->
            val minimum = original.first { it.slot == item.slot }.minSize

            if (item.size < minimum - 0.01) SqueezedSlot(item.slot, item.size, minimum) else null
        }

        return StackFit.Fitted(placed, dropped, squeezed)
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
     * the button.
     */
    private fun squeezeForHeight(items: List<FitItem>): Squeezed {
        var current = items
        var attempt = shrinkTogether(current)
        val order = current.indices
            .filter { current[it].squeezeFloor < current[it].minSize }
            .sortedBy { squeezePriority(current[it].slot) }

        for (index in order) {
            val floor = current[index].squeezeFloor
            var size = current[index].minSize
            var steps = 0

            while (!attempt.fitted && size > floor && steps++ < MAX_SQUEEZE_STEPS) {
                size = max(floor, size - SQUEEZE_STEP)
                current = current.mapIndexed { i, item -> if (i == index) item.withMinimum(size) else item }
                attempt = shrinkTogether(current)
            }

            if (attempt.fitted)
                break
        }

        return Squeezed(current, attempt)
    }

    /** The template's [gap], widened only when the inks of [upper] and [lower] would be closer than [clearance]. */
    private fun gapBetween(gap: Double, upper: ItemFit.Fits, lower: ItemFit.Fits): Double =
        if (clearance <= 0.0) gap else max(gap, clearance + upper.inkBelow + lower.inkAbove + INK_MARGIN)

    private fun shrinkTogether(items: List<FitItem>): Attempt {
        // The steps above 1.0, for items with headroom: from the largest headroom down by SCALE_STEP while above 1.0,
        // then the walk every item has had, 1.00 down to 0.00.
        val top = items.maxOf { it.headroom }
        val above = if (top <= 1.0 + 1e-9) 0 else ceil((top - 1.0) / SCALE_STEP - 1e-9).toInt()
        var step = 0

        while (true) {
            val scale = if (step < above) top - SCALE_STEP * step else max(0.0, 1.0 - SCALE_STEP * (step - above))
            val attempt = attemptAt(items, scale)

            if (attempt.fitted)
                return attempt

            val walkedOut = step - above >= MAX_SCALE_STEPS || items.all { it.walkBase * scale <= it.minSize }

            if (step >= above && walkedOut)
                return attempt

            step++
        }
    }

    /** One try of [items] at [scale]: every size, its fit, the gaps as placed and the total height. */
    private fun attemptAt(items: List<FitItem>, scale: Double): Attempt {
        val sizes = items.map { max(it.minSize, min(it.maxSize, it.walkBase * scale)) }
        val fits = items.mapIndexed { i, item -> item.measure(sizes[i]) }
        val allFit = fits.all { it is ItemFit.Fits }
        val gaps = items.mapIndexed { i, item ->
            if (i > 0 && allFit)
                gapBetween(item.gapBefore, fits[i - 1] as ItemFit.Fits, fits[i] as ItemFit.Fits)
            else
                item.gapBefore
        }

        val total = if (allFit) {
            fits.mapIndexed { i, fit -> (fit as ItemFit.Fits).height + if (i > 0) gaps[i] else 0.0 }.sum()
        } else {
            Double.MAX_VALUE
        }

        return Attempt(
            fitted = total <= height + HEIGHT_TOLERANCE,
            sizes = sizes,
            fits = fits,
            total = total,
            gaps = gaps
        )
    }

    private fun place(items: List<FitItem>, attempt: Attempt): List<PlacedItem> {
        var y = when (valign) {
            VAlign.TOP -> 0.0
            VAlign.MIDDLE -> (height - attempt.total) / 2
            VAlign.BOTTOM -> height - attempt.total
        }

        return items.mapIndexed { i, item ->
            val fit = attempt.fits[i] as ItemFit.Fits

            if (i > 0)
                y += attempt.gaps[i]

            val placed = PlacedItem(
                slot = item.slot,
                size = attempt.sizes[i],
                width = fit.width,
                height = fit.height,
                y = y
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
