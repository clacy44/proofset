package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.style.VAlign
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The gaps of the words share the height that is left over: the button's first, the subheadline's past its cap, the eyebrow's never. */
class WordsSpreadTest {
    private val slots = listOf("eyebrow", "headline", "subheadline", "cta")
    private val gaps = listOf(0.0, 10.0, 12.0, 20.0)

    @Test
    fun `the gap before the button takes the slack first, and the subheadline's gap only what is left past the cap`() {
        val small = spreadGaps(slots, gaps, slack = 60.0, cap = 30.0, ends = 1)

        assertEquals(12.0, small[2], 0.0, "the subheadline gap stays")
        assertEquals(40.0, small[3], 1e-9, "the button's gap grows to the room that is left at the end: 20 + a = 60 - a")

        val large = spreadGaps(slots, gaps, slack = 600.0, cap = 30.0, ends = 1)

        assertEquals(50.0, large[3], 0.0, "the button's gap grows by its cap")
        assertEquals(42.0, large[2], 0.0, "the subheadline's gap grows by its cap past the button's")
    }

    @Test
    fun `the gap before the headline never grows, and a gap does not grow past the room left at an end`() {
        val spread = spreadGaps(slots, gaps, slack = 600.0, cap = 600.0, ends = 2)

        assertEquals(gaps[0], spread[0], 0.0)
        assertEquals(gaps[1], spread[1], 0.0)

        // The gap g + a is the room (slack - a) / 2 that is left at each of the two ends.
        val level = spreadGaps(listOf("headline", "cta"), listOf(0.0, 20.0), slack = 100.0, cap = 600.0, ends = 2)

        assertEquals(20.0 + (50.0 - 20.0) / 1.5, level[1], 1e-9)
        assertEquals(level[1], (100.0 - (level[1] - 20.0)) / 2, 1e-9)
    }

    @Test
    fun `no slack, no cap and no headline leave the gaps as they are, and a stack with no button spreads the gap after the headline`() {
        assertEquals(gaps, spreadGaps(slots, gaps, slack = 0.0, cap = 30.0, ends = 2))
        assertEquals(gaps, spreadGaps(slots, gaps, slack = -5.0, cap = 30.0, ends = 2))
        assertEquals(gaps, spreadGaps(slots, gaps, slack = 100.0, cap = 0.0, ends = 2))
        assertEquals(listOf(0.0, 4.0), spreadGaps(listOf("subheadline", "cta"), listOf(0.0, 4.0), slack = 100.0, cap = 30.0, ends = 2))
        assertEquals(34.0, spreadGaps(listOf("headline", "subheadline"), listOf(0.0, 4.0), slack = 100.0, cap = 30.0, ends = 1)[1], 0.0)
    }

    private fun item(slot: String, gap: Double, size: Double) = FitItem(slot, gap, size, size) { ItemFit.Fits(100.0, size) }

    private val words = listOf(item("eyebrow", 0.0, 10.0), item("headline", 8.0, 40.0), item("subheadline", 8.0, 14.0), item("cta", 20.0, 20.0))

    private fun gapsOf(fit: StackFit.Fitted) = fit.items.zipWithNext { upper, lower -> lower.y - (upper.y + upper.height) }

    @Test
    fun `a spread cap of 0 places the stack as before, and a cap grows the gaps by what it reports without leaving the box`() {
        val before = assertIs<StackFit.Fitted>(fitStack(100.0, 400.0, words, emptyList(), VAlign.MIDDLE))
        val none = assertIs<StackFit.Fitted>(fitStack(100.0, 400.0, words, emptyList(), VAlign.MIDDLE, spreadCap = 0.0))

        assertEquals(before.items.map { it.y }, none.items.map { it.y })
        assertEquals(0.0, none.spread, 0.0)

        val spread = assertIs<StackFit.Fitted>(fitStack(100.0, 400.0, words, emptyList(), VAlign.MIDDLE, spreadCap = 30.0))

        assertTrue(spread.spread > 0.0, "the stack spreads")
        assertEquals(before.items.map { it.size }, spread.items.map { it.size })
        assertEquals(gapsOf(before)[0], gapsOf(spread)[0], 1e-9, "the eyebrow's gap stays")
        assertEquals(gapsOf(before).sum() + spread.spread, gapsOf(spread).sum(), 1e-9)
        assertTrue(spread.items.first().y >= -1e-9 && spread.items.last().let { it.y + it.height } <= 400.0 + 1e-9)
    }

    private val together = listOf(item("eyebrow", 0.0, 10.0), item("headline", 8.0, 40.0), item("subheadline", 8.0, 14.0))

    @Test
    fun `words whose button stands in the column's foot sit at their head, the room before the foot is at most two rows and the rest goes above the eyebrow`() {
        val cap = 30.0
        // The stack is 80 px tall in a box of 200: 120 px of room, two rows (60 px) before the foot and 60 px above the eyebrow.
        val roomy = assertIs<StackFit.Fitted>(fitStack(100.0, 200.0, together, emptyList(), VAlign.BOTTOM, spreadCap = cap, footed = true))

        assertEquals(60.0, roomy.items.first().y, 1e-9, "what is over two rows lies above the eyebrow")
        assertEquals(gapsOf(roomy), listOf(8.0, 8.0), "the gaps stay: the eyebrow, headline and subheadline are together")
        assertEquals(0.0, roomy.spread, 0.0)

        // 40 px of room: all of it lies before the foot, and the words stand against the head of the box.
        val near = assertIs<StackFit.Fitted>(fitStack(100.0, 120.0, together, emptyList(), VAlign.MIDDLE, spreadCap = cap, footed = true))

        assertEquals(0.0, near.items.first().y, 1e-9)

        // A stack that is not footed (its button is in it, or nothing lies below) keeps its alignment, and 0.0 changes nothing.
        val middle = assertIs<StackFit.Fitted>(fitStack(100.0, 200.0, together, emptyList(), VAlign.MIDDLE, spreadCap = cap, footed = false))
        val none = assertIs<StackFit.Fitted>(fitStack(100.0, 200.0, together, emptyList(), VAlign.BOTTOM, spreadCap = 0.0, footed = true))

        assertEquals(30.0, middle.spread, 1e-9, "a stack that is not footed spreads the gap after its headline, by the cap")
        assertEquals(45.0, middle.items.first().y, 1e-9, "and is centered with it")
        assertEquals(120.0, none.items.first().y, 1e-9, "no cap: placed at the foot as before")
    }

    @Test
    fun `a stack that the box fills has no room to spread`() {
        val tight = assertIs<StackFit.Fitted>(fitStack(100.0, 120.0, words, emptyList(), VAlign.MIDDLE, spreadCap = 30.0))

        assertEquals(0.0, tight.spread, 1e-9)
    }

    @Test
    fun `a skyscraper's column groups its words, with no gap past twice the stack's own largest, and stands the stack in the middle whatever its alignment`() {
        val own = assertIs<StackFit.Fitted>(fitStack(100.0, 400.0, words, emptyList(), VAlign.BOTTOM))
        val ownLargest = gapsOf(own).max()
        val grouped = assertIs<StackFit.Fitted>(fitStack(100.0, 400.0, words, emptyList(), VAlign.BOTTOM, spreadCap = -30.0))
        val spread = assertIs<StackFit.Fitted>(fitStack(100.0, 400.0, words, emptyList(), VAlign.BOTTOM, spreadCap = 30.0))
        val top = grouped.items.first().y
        val bottomRoom = 400.0 - grouped.items.last().let { it.y + it.height }

        assertTrue(gapsOf(grouped).all { it <= GROUPED_GAP_TIMES * ownLargest + 1e-9 }, "no gap past twice the largest of its own: ${gapsOf(grouped)} against $ownLargest")
        assertTrue(gapsOf(grouped).max() > ownLargest, "positive control: the room is still shared, within that bound")
        assertEquals(top, bottomRoom, 1e-6, "the words stand in the middle of the column")
        assertTrue(gapsOf(spread).max() > GROUPED_GAP_TIMES * ownLargest, "control: the cap of any other upright frame spreads past that bound")
        assertTrue(spread.items.last().let { it.y + it.height } > grouped.items.last().let { it.y + it.height }, "and fills the column down to its foot")
    }

    @Test
    fun `grouped gaps never narrow a gap of the stack's own, and give back the very list where nothing grew`() {
        val wide = listOf(0.0, 10.0, 70.0, 20.0)
        val grouped = groupedGaps(slots, wide, slack = 200.0, cap = 30.0, ends = 2)

        assertTrue(grouped[2] >= 70.0 && grouped[2] <= GROUPED_GAP_TIMES * 70.0, "a gap of its own is never narrowed, and grows to no more than twice the largest: ${grouped[2]}")
        assertTrue(grouped[3] <= GROUPED_GAP_TIMES * 70.0)
        assertTrue(groupedGaps(slots, gaps, slack = 0.0, cap = 30.0, ends = 2) === gaps)
    }

    /** A headline whose measure refuses the sizes between 29 and 40.5: the size where it takes one more line, as a turned block does, fits only from there up to 41. */
    private fun jumpingHeadline() = FitItem("headline", 8.0, 20.0, 44.0) { size ->
        if (size <= 29.0 || size in 40.5..41.0) ItemFit.Fits(100.0, size) else ItemFit.Misfit { MisfitDetail("a line more turned than level", size, 29.0) }
    }

    private fun sizeOfHeadline(spreadCap: Double, headline: FitItem, growHeadline: Boolean = true): Pair<Double, List<Double>> {
        val fit = assertIs<StackFit.Fitted>(fitStack(100.0, 400.0, listOf(item("eyebrow", 0.0, 10.0), headline, item("cta", 20.0, 20.0)), emptyList(), VAlign.TOP, growHeadline = growHeadline, spreadCap = spreadCap))

        assertTrue(fit.dropped.isEmpty() && fit.squeezed.isEmpty(), "nothing is left out or squeezed")

        return fit.items.first { it.slot == "headline" }.size to fit.items.filter { it.slot != "headline" }.map { it.size }
    }

    @Test
    fun `a skyscraper's column sets the headline at the larger size where it takes one more line, and no other column does`() {
        val (grouped, othersGrouped) = sizeOfHeadline(-30.0, jumpingHeadline())
        val (spread, othersSpread) = sizeOfHeadline(30.0, jumpingHeadline())
        val (plain, _) = sizeOfHeadline(0.0, jumpingHeadline())

        assertTrue(grouped in 40.5..41.0, "the grouped column finds the size past the sizes that do not fit: $grouped")
        assertTrue(spread <= 29.0 && plain <= 29.0, "a column that does not group keeps the size its bisection reaches: $spread and $plain")
        assertEquals(othersSpread, othersGrouped, "every other item keeps its size")
    }

    @Test
    fun `a headline that grows in a straight line is set at the same size grouped or not`() {
        val straight = FitItem("headline", 8.0, 20.0, 44.0) { size -> if (size <= 33.0) ItemFit.Fits(100.0, size) else ItemFit.Misfit { MisfitDetail("too tall", size, 33.0) } }

        assertEquals(sizeOfHeadline(30.0, straight).first, sizeOfHeadline(-30.0, straight).first, 1e-9)
    }
}
