package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.style.VAlign
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class StackFitTest {
    /** An item whose height is [lineHeight] x size x [lines], at any size, in a column of any width. */
    private fun item(
        slot: String,
        min: Double,
        max: Double,
        lines: Int = 1,
        gap: Double = 0.0,
        lineHeight: Double = 1.0
    ) =
        FitItem(slot, gap, min, max) { size -> ItemFit.Fits(size * 5, size * lineHeight * lines) }

    private fun fitted(result: StackFit): StackFit.Fitted = assertIs<StackFit.Fitted>(result)

    @Test
    fun `items that fit at full size are placed at full size and nothing is dropped`() {
        val result = fitted(
            fitStack(
                300.0,
                200.0,
                listOf(item("headline", 20.0, 50.0), item("cta", 10.0, 20.0)),
                listOf("subheadline"),
                VAlign.TOP
            )
        )
        assertEquals(listOf(50.0, 20.0), result.items.map { it.size })
        assertTrue(result.dropped.isEmpty())
    }

    @Test
    fun `text shrinks together before anything is dropped`() {
        // Full size needs 100 + 40 = 140 px; the column has 100. One scale applies to every item, so the ratio of sizes
        // holds.
        val items = listOf(item("headline", 10.0, 100.0), item("subheadline", 5.0, 40.0, gap = 0.0))
        val result = fitted(fitStack(300.0, 100.0, items, listOf("subheadline"), VAlign.TOP))
        assertTrue(result.dropped.isEmpty(), "shrinking is enough, so nothing may be dropped")
        val (headline, sub) = result.items
        assertEquals(100.0 / 140.0, headline.size / 100.0, 0.05)
        assertEquals(headline.size / 100.0, sub.size / 40.0, 0.001)
        assertTrue(headline.height + sub.height <= 100.01)
    }

    @Test
    fun `an item already at its minimum stops shrinking while the others go on`() {
        val items = listOf(item("headline", 50.0, 100.0), item("subheadline", 10.0, 40.0))
        val result = fitted(fitStack(300.0, 66.0, items, emptyList(), VAlign.TOP))
        assertEquals(50.0, result.items[0].size, 0.0)
        assertEquals(16.0, result.items[1].size, 0.001)
        assertTrue(result.items.sumOf { it.height } <= 66.01)
    }

    @Test
    fun `when the minimums do not fit the drop order is followed one slot at a time, from full size`() {
        // Minimums: eyebrow 10 + headline 40 + subheadline 20 = 70 px, a column of 55 needs one drop; 45 needs two.
        val items = listOf(item("eyebrow", 10.0, 20.0), item("headline", 40.0, 80.0), item("subheadline", 20.0, 30.0))
        val order = listOf("subheadline", "eyebrow", "legal")
        val one = fitted(fitStack(300.0, 55.0, items, order, VAlign.TOP))
        assertEquals(listOf("subheadline"), one.dropped.map { it.slot })
        assertEquals(listOf("eyebrow", "headline"), one.items.map { it.slot })
        val two = fitted(fitStack(300.0, 45.0, items, order, VAlign.TOP))
        assertEquals(listOf("subheadline", "eyebrow"), two.dropped.map { it.slot })
        assertEquals(listOf("headline"), two.items.map { it.slot })
        assertEquals("not enough room at 300 x 45 px", two.dropped.first().reason)
        assertEquals(listOf(DropKind.NO_ROOM, DropKind.NO_ROOM), two.dropped.map { it.kind })
        // After a drop the rest is fitted again from full size, so the headline takes the largest step that fits 45 px.
        assertEquals(44.0, two.items.single().size, 0.001)
    }

    @Test
    fun `a required slot that does not fit fails, naming the item that falls shortest`() {
        val items = listOf(item("headline", 40.0, 80.0, lines = 3), item("cta", 10.0, 20.0))
        val result = assertIs<StackFit.Failed>(fitStack(300.0, 100.0, items, listOf("subheadline"), VAlign.TOP))
        assertEquals("headline", result.slot)
        assertEquals(130.0, result.neededPx!!, 0.001)
        assertEquals(100.0, result.availablePx!!, 0.001)
        assertTrue(result.reason.contains("130"))
    }

    @Test
    fun `an item that cannot be set at all fails with its own reason when it cannot be dropped`() {
        val wide = FitItem("headline", 0.0, 10.0, 40.0) { ItemFit.Misfit { MisfitDetail("a word of the headline is 400 px wide; this column is 300 px wide", 400.0, 300.0) } }
        val result = assertIs<StackFit.Failed>(fitStack(300.0, 500.0, listOf(wide, item("cta", 10.0, 20.0)), listOf("subheadline"), VAlign.TOP))
        assertEquals("headline", result.slot)
        assertEquals("a word of the headline is 400 px wide; this column is 300 px wide", result.reason)
        assertEquals(400.0, result.neededPx!!, 0.0)
    }

    @Test
    fun `an optional item that cannot be set is dropped rather than failing the stack`() {
        val wide = FitItem("eyebrow", 0.0, 10.0, 20.0) { ItemFit.Misfit { MisfitDetail("too wide", 400.0, 300.0) } }
        val result = fitted(
            fitStack(300.0, 200.0, listOf(wide, item("headline", 20.0, 40.0)), listOf("eyebrow"), VAlign.TOP)
        )
        assertEquals(listOf("eyebrow"), result.dropped.map { it.slot })
        assertEquals(listOf("headline"), result.items.map { it.slot })
    }

    @Test
    fun `a required legal line is never dropped and fails the stack instead`() {
        val items = listOf(item("legal", 30.0, 30.0, lines = 2))
        val order = listOf("legal")
        assertEquals(listOf("legal"), fitted(fitStack(300.0, 40.0, items, order, VAlign.TOP)).dropped.map { it.slot })
        val required = assertIs<StackFit.Failed>(fitStack(300.0, 40.0, items, order, VAlign.TOP, legalRequired = true))
        assertEquals("legal", required.slot)
    }

    @Test
    fun `an empty result is fine when every item was optional and dropped`() {
        val result = fitted(fitStack(300.0, 10.0, listOf(item("legal", 30.0, 30.0)), listOf("legal"), VAlign.BOTTOM))
        assertTrue(result.items.isEmpty())
        assertEquals(listOf("legal"), result.dropped.map { it.slot })
    }

    @Test
    fun `items are placed by valign, with the gap before every item but the first`() {
        val items = listOf(item("a", 10.0, 10.0), item("b", 10.0, 10.0, gap = 5.0))
        fun ys(valign: VAlign) = fitted(fitStack(300.0, 100.0, items, emptyList(), valign)).items.map { it.y }
        assertEquals(listOf(0.0, 15.0), ys(VAlign.TOP))
        assertEquals(listOf(37.5, 52.5), ys(VAlign.MIDDLE))
        assertEquals(listOf(75.0, 90.0), ys(VAlign.BOTTOM))
    }

    @Test
    fun `the gap of an item that was dropped from the front is not left behind`() {
        // Dropping the eyebrow makes the headline the first item, so its gapBefore no longer counts.
        val items = listOf(item("eyebrow", 40.0, 40.0), item("headline", 40.0, 40.0, gap = 30.0))
        val result = fitted(fitStack(300.0, 45.0, items, listOf("eyebrow"), VAlign.TOP))
        assertEquals(listOf("headline"), result.items.map { it.slot })
        assertEquals(0.0, result.items.single().y, 0.0)
    }

    /**
     * A button-like item: its width is `wide` px at `at` px and shrinks with the size, so it fits a column only below
     * some size.
     */
    private fun button(floor: Double) = FitItem("cta", 0.0, 10.0, 20.0, floor) { size ->
        val width = size * 12
        if (width <= 100.0) ItemFit.Fits(width, size) else ItemFit.Misfit { MisfitDetail("the button label needs ${width.toInt()} px", width, 100.0) }
    }

    @Test
    fun `a required item that does not fit at its minimum is squeezed below it, and the squeeze is reported`() {
        // At 10 px the label needs 120 px and the column 100: 8 px (96 px) is the largest size at 0.5 px steps that
        // fits.
        val result = fitted(
            fitStack(
                100.0,
                200.0,
                listOf(item("headline", 20.0, 40.0), button(floor = 8.0)),
                listOf("legal"),
                VAlign.TOP
            )
        )
        assertEquals(8.0, result.items.last().size, 0.01)
        assertEquals(listOf("cta"), result.squeezed.map { it.slot })
        assertEquals(10.0, result.squeezed.single().minimum, 0.0)
        assertTrue(result.dropped.isEmpty(), "nothing optional is given up for a width the button can be squeezed to")
    }

    @Test
    fun `a squeeze stops at the floor and the stack then fails naming the item`() {
        val failed = assertIs<StackFit.Failed>(fitStack(100.0, 200.0, listOf(button(floor = 9.0)), emptyList(), VAlign.TOP))
        assertEquals("cta", failed.slot)
    }

    @Test
    fun `with nothing left to drop the headline shrinks below its minimum before the stack fails`() {
        // The headline needs 30 px of height at its 30 px minimum and 15 px at its 15 px floor; the column has 20 px.
        val headline = FitItem("headline", 0.0, 30.0, 60.0, 15.0) { size -> ItemFit.Fits(size * 5, size) }
        val result = fitted(fitStack(300.0, 20.0, listOf(headline), emptyList(), VAlign.TOP))
        assertEquals(20.0, result.items.single().size, 0.51)
        assertEquals(listOf("headline"), result.squeezed.map { it.slot })
    }

    @Test
    fun `an item with no squeeze floor is never squeezed`() {
        val failed = assertIs<StackFit.Failed>(
            fitStack(300.0, 20.0, listOf(item("headline", 30.0, 60.0)), emptyList(), VAlign.TOP)
        )
        assertEquals("headline", failed.slot)
    }

    /** A one-line item that yields: [height] px tall at any size, after a gap of 4 px. */
    private fun legal(height: Double) = FitItem("legal", 4.0, 8.0, 8.0, 8.0, yields = true) { ItemFit.Fits(100.0, height) }

    @Test
    fun `an item that yields is kept when it costs the others nothing`() {
        val headline = item("headline", 10.0, 50.0)
        val result = fitted(fitStack(300.0, 200.0, listOf(headline, legal(10.0)), listOf("legal"), VAlign.TOP))
        assertEquals(listOf("headline", "legal"), result.items.map { it.slot })
        assertEquals(50.0, result.items.first().size)
        assertTrue(result.dropped.isEmpty())
    }

    @Test
    fun `an item that yields is kept when it costs the others a little`() {
        // Without it the headline is 100 px at full size; with the 4 + 4 px it is 90 px: a 10 percent cost, inside the
        // tolerance.
        val result = fitted(
            fitStack(300.0, 100.0, listOf(item("headline", 10.0, 100.0), legal(4.0)), listOf("legal"), VAlign.TOP)
        )
        assertEquals(listOf("headline", "legal"), result.items.map { it.slot })
        assertEquals(90.0, result.items.first().size, 0.01)
        assertTrue(result.dropped.isEmpty())
    }

    @Test
    fun `an item that yields is left out for room when it would cost the others more than the tolerance`() {
        // With the 4 + 30 px the headline would be set at 65 px instead of 100: a 35 percent cost.
        val result = fitted(
            fitStack(300.0, 100.0, listOf(item("headline", 10.0, 100.0), legal(30.0)), listOf("legal"), VAlign.TOP)
        )
        assertEquals(listOf("headline"), result.items.map { it.slot })
        assertEquals(100.0, result.items.single().size)
        assertEquals(listOf("legal"), result.dropped.map { it.slot })
        assertTrue(result.dropped.single().reason.startsWith("not enough room at"), result.dropped.single().reason)
    }

    @Test
    fun `a required legal line never yields`() {
        val result = fitted(
            fitStack(
                300.0,
                100.0,
                listOf(item("headline", 10.0, 100.0), legal(30.0)),
                listOf("legal"),
                VAlign.TOP,
                legalRequired = true
            )
        )
        assertEquals(listOf("headline", "legal"), result.items.map { it.slot })
        assertTrue(result.items.first().size < 70.0)
        assertTrue(result.dropped.isEmpty())
    }

    /**
     * An item of 10 px that does not shrink, whose ink reaches [above] px above its box and [below] px below it
     * (negative: stays inside).
     */
    private fun inked(slot: String, above: Double, below: Double, gap: Double = 0.0, height: Double = 10.0) =
        FitItem(slot, gap, 10.0, 10.0) { ItemFit.Fits(100.0, height, above, below) }

    @Test
    fun `a gap is widened so neighboring inks keep the clearance, and never narrowed`() {
        fun ys(clearance: Double, gap: Double = 2.0) =
            fitted(
                fitStack(
                    300.0,
                    100.0,
                    listOf(inked("a", above = 0.0, below = 4.0), inked("b", above = 3.0, below = 0.0, gap = gap)),
                    emptyList(),
                    VAlign.TOP,
                    clearance = clearance
                )
            ).items.map { it.y }
        // The first item ends at 10 px; the inks reach 4 px below it and 3 px above the second, so 2 px of clearance
        // needs 4 + 3 + 2 + 0.01 px between the boxes.
        val widened = ys(clearance = 2.0)
        assertEquals(0.0, widened[0], 0.0)
        assertEquals(19.01, widened[1], 1e-9)
        assertEquals(listOf(0.0, 12.0), ys(clearance = 0.0))
        assertEquals(listOf(0.0, 30.0), ys(clearance = 2.0, gap = 20.0))
        val inside = listOf(inked("a", above = 0.0, below = -3.0), inked("b", above = -3.0, below = 0.0, gap = 5.0))
        assertEquals(
            listOf(0.0, 15.0),
            fitted(fitStack(300.0, 100.0, inside, emptyList(), VAlign.TOP, clearance = 2.0)).items.map { it.y }
        )
    }

    @Test
    fun `a widened gap counts toward the column height`() {
        fun pair() = listOf(inked("a", above = 0.0, below = 4.0), inked("b", above = 3.0, below = 0.0, gap = 2.0))
        // The line boxes and the template gap need 22 px; with the widened gap 29.01 px are needed. A column of 25 px
        // holds the first and not the second.
        assertEquals(
            listOf("a", "b"),
            fitted(fitStack(300.0, 25.0, pair(), listOf("b"), VAlign.TOP)).items.map { it.slot }
        )
        val left = fitted(fitStack(300.0, 25.0, pair(), listOf("b"), VAlign.TOP, clearance = 2.0))
        assertEquals(listOf("a"), left.items.map { it.slot })
        assertEquals(listOf("b"), left.dropped.map { it.slot })
        assertEquals(
            listOf("a", "b"),
            fitted(fitStack(300.0, 30.0, pair(), listOf("b"), VAlign.TOP, clearance = 2.0)).items.map { it.slot }
        )
        // Items that can shrink do so until the widened gap fits too.
        val shrinking = listOf(
            FitItem("a", 0.0, 5.0, 20.0) { size -> ItemFit.Fits(100.0, size, 0.0, 4.0) },
            FitItem("b", 2.0, 5.0, 20.0) { size -> ItemFit.Fits(100.0, size, 3.0, 0.0) }
        )
        val shrunk = fitted(fitStack(300.0, 40.0, shrinking, emptyList(), VAlign.TOP, clearance = 2.0))
        val last = shrunk.items.last()
        assertTrue(last.y + last.height <= 40.01, "the stack ends at ${last.y + last.height} px")
        assertEquals(shrunk.items[0].height + 9.01, last.y, 1e-9)
        assertTrue(shrunk.items.first().size < 20.0, "the items had to shrink for the widened gap")
    }

    /**
     * Runs [fit] on a thread of its own; a fit that does not end within ten seconds is a failure, not a hang of the
     * whole run.
     */
    private fun endsWithin(fit: () -> StackFit): StackFit {
        var result: StackFit? = null
        val worker = thread(isDaemon = true) { result = fit() }
        worker.join(10_000)
        assertTrue(!worker.isAlive, "the fit did not end")
        return checkNotNull(result)
    }

    @Test
    fun `fitting ends, with a failure that names the slot, when a size is not finite or so large that taking steps from it changes nothing`() {
        val measure: (Double) -> ItemFit = { size -> ItemFit.Fits(size * 5, size) }
        for (size in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            val failed = assertIs<StackFit.Failed>(endsWithin { fitStack(300.0, 200.0, listOf(FitItem("headline", 0.0, 20.0, size, measure = measure)), emptyList(), VAlign.TOP) }, size.toString())
            assertEquals("headline", failed.slot)
            assertTrue("not finite" in failed.reason, failed.reason)
        }
        // A required item that cannot be set at any size above 100 px but has a minimum of 1e300: half a pixel off
        // 1e300 is 1e300 again.
        val misfit: (Double) -> ItemFit = { size -> if (size > 100.0) ItemFit.Misfit { MisfitDetail("too wide") } else ItemFit.Fits(size, size) }
        val huge = FitItem("cta", 0.0, 1e300, 1e300, 8.0, measure = misfit)
        assertIs<StackFit.Failed>(endsWithin { fitStack(300.0, 200.0, listOf(huge), emptyList(), VAlign.TOP) })
        val tall = FitItem("headline", 0.0, 1e300, 1e300, 8.0, measure = measure)
        assertIs<StackFit.Failed>(endsWithin { fitStack(300.0, 200.0, listOf(tall), emptyList(), VAlign.TOP) })
    }
}
