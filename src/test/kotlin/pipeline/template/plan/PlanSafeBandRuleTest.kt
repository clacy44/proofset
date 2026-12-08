package io.github.clacy44.creative.pipeline.template.plan

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** The rule that keeps the legal area and a button's own area out of the rows the vertical story covers, taken from the preset sizes. */
class PlanSafeBandRuleTest {
    private fun bandSentences(shape: AspectClass, change: (ShapeLayout) -> ShapeLayout) =
        checkPlan(basePlan.withShape(shape, change)).filter { "which the apps cover" in it }

    @Test
    fun `the band is read off the preset sizes that have a safe area of their own, and only the tall shape has one`() {
        val story = builtInFormats().single { it.safeArea != null }
        assertEquals("story", story.id)
        val band = assertNotNull(unsafeBand(AspectClass.TALL))
        assertEquals("Vertical story", band.formatName)
        assertEquals(2, band.coveredAtTop)
        assertEquals(2, band.coveredAtBottom)
        assertEquals(3, band.firstFree)
        assertEquals(8, band.lastFree)
        for (shape in listOf(AspectClass.SKYSCRAPER, AspectClass.PORTRAIT, AspectClass.SQUARE, AspectClass.LANDSCAPE)) assertNull(unsafeBand(shape), shape.name)
    }

    @Test
    fun `a legal area in the rows the story covers at the bottom is refused with the rows that are free`() {
        assertEquals(
            listOf(
                "tall legal area: it lies in rows 10 to 11, which the apps cover on the Vertical story, so nothing there can be drawn; " +
                    "rows 3 to 8 are free, so keep it in them",
            ),
            bandSentences(AspectClass.TALL) { it.copy(legal = LegalBlock(Area(1, 10, 10, 2))) },
        )
    }

    @Test
    fun `a button area of its own in the rows the story covers at the top is refused, and so is one row of it`() {
        // The picture sits at rows 0 to 2 of the example plan's tall shape, so the button area is the one thing wrong here; the text keeps its place.
        assertEquals(
            listOf(
                "tall button area: it lies in row 1, which the apps cover on the Vertical story, so nothing there can be drawn; rows 3 to 8 are free, so keep it in them",
            ),
            bandSentences(AspectClass.TALL) { it.copy(button = it.button.copy(area = Area(1, 1, 6, 1))) },
        )
    }

    @Test
    fun `an area that reaches into a free row is left to the proof, and the other shapes have no band`() {
        assertEquals(emptyList(), bandSentences(AspectClass.TALL) { it.copy(legal = LegalBlock(Area(1, 9, 10, 2))) })
        assertEquals(emptyList(), bandSentences(AspectClass.TALL) { it.copy(legal = LegalBlock(Area(1, 8, 10, 1))) })
        assertEquals(emptyList(), bandSentences(AspectClass.SQUARE) { it.copy(legal = LegalBlock(Area(1, 11, 10, 1))) })
    }

    @Test
    fun `the standing instructions tell the model the rows`() {
        val text = planSystemPrompt()
        kotlin.test.assertTrue("8. The tall shape includes the Vertical story, whose top 2 rows and bottom 2 rows the apps cover." in text)
        kotlin.test.assertTrue("keep them in rows 3 to 8." in text)
    }
}
