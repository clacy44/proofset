package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.VAlign
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.migasol
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * A column that does not spread is placed by its attempt's own total: the quarter disc's half page, whose words are centered in their column, puts the subheadline
 * at 484.9885 and the button at 512.5315 (to the thousandth, 484.989 and 512.532), as it did before the spread added a sum to the total and took it back, which moved
 * them a rounding below that tie.
 */
class CenteredColumnExactTest {
    @Test
    fun `the centered words of the quarter disc's half page stand where the exact arithmetic puts them`() {
        val format = builtInFormats().first { it.id == "half-page" }
        val built = assertIs<BuildResult.Built>(
            buildDocument(builtInTemplate("quarter-disc")!!, format, migasol.content(migasol.products.first(), "en"), migasol.tokens, exampleFonts)
        )
        val at = built.document.layers.filter { it is Layer.Text || it is Layer.Cta }.associate { it.slot to it.y }

        assertEquals("484.989", "%.3f".format(Locale.ROOT, at.getValue("subheadline")))
        assertEquals("512.532", "%.3f".format(Locale.ROOT, at.getValue("cta")))
    }

    private fun item(slot: String, gap: Double, size: Double) = FitItem(slot, gap, size, size) { ItemFit.Fits(100.0, size) }

    /**
     * A centered column whose spread enters its loop and adds nothing (the button's gap already stands at half the slack or more) is placed exactly as the same column with no spread
     * is: the spread hands back a fresh list with the same values, and the placement must not take its sum back from the total, which moves the column by a rounding.
     */
    @Test
    fun `a centered column whose spread adds nothing is placed exactly as one that does not spread`() {
        var cases = 0

        for (step in 1..400) {
            val shift = step * 0.0137
            val words = listOf(item("eyebrow", 0.0, 10.1 + shift), item("headline", 8.7 + shift, 40.3 + shift), item("subheadline", 8.3, 14.7 + shift), item("cta", 30.1 + shift, 20.9))
            val total = words.sumOf { it.walkBase } + words.drop(1).sumOf { it.gapBefore }
            val none = assertIs<StackFit.Fitted>(fitStack(100.0, total + 20.0, words, emptyList(), VAlign.MIDDLE, spreadCap = 0.0))
            val spread = assertIs<StackFit.Fitted>(fitStack(100.0, total + 20.0, words, emptyList(), VAlign.MIDDLE, spreadCap = 50.0))
            cases++

            assertEquals(0.0, spread.spread, 0.0, "positive control: the spread adds nothing in case $step")
            assertEquals(none.items.map { it.y }, spread.items.map { it.y }, "case $step is placed as it is with no spread")
        }

        assertTrue(cases == 400)
    }

    /** The spread gives back the very list it was handed when it adds nothing, whatever loop it ran. */
    @Test
    fun `the spread returns its own gaps when the button's gap leaves it nothing to add`() {
        val gaps = listOf(0.0, 8.0, 8.0, 30.0)
        val slots = listOf("eyebrow", "headline", "subheadline", "cta")

        assertSame(gaps, spreadGaps(slots, gaps, slack = 20.0, cap = 50.0, ends = 2))
        assertNotEquals(gaps, spreadGaps(slots, gaps, slack = 200.0, cap = 50.0, ends = 2), "control: with room it grows")
    }
}
