package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.template.plan.fill.WordsReading
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Decided on 2026-12-12: in a story at the foot the product comes before the optional lines at the longest copy the interface allows, which may leave
 * out the subheadline, then the eyebrow, in that order, and never the headline, the button or the legal line. [footLimitLoss] is the guard of the stage
 * that refuses such a foot, so that the story stays at the top; the references never reach a required line, so the guard is tested directly.
 */
class FootLimitGuardTest {
    private val key = "story/en" + LIMIT_SUFFIX

    private fun reading(vararg out: String, name: String = key) = WordsReading(name, 90.0, 5.0, out.map { "left out $it" }.toSet(), story = true)

    private val top = listOf(reading("badge"))

    @Test
    fun `the limit copy may leave out the subheadline, then the eyebrow, and the foot is kept`() {
        assertNull(footLimitLoss(top, listOf(reading("badge"))), "nothing more is left out")
        assertNull(footLimitLoss(top, listOf(reading("badge", "subheadline"))), "the subheadline goes first")
        assertNull(footLimitLoss(top, listOf(reading("badge", "subheadline", "eyebrow"))), "then the eyebrow")
    }

    @Test
    fun `a foot whose limit copy loses the eyebrow with the subheadline kept, or a required line, is refused`() {
        assertNotNull(footLimitLoss(top, listOf(reading("badge", "eyebrow"))), "the eyebrow goes only after the subheadline")

        for (slot in listOf("headline", "cta", "legal")) {
            val reason = footLimitLoss(top, listOf(reading("badge", "subheadline", "eyebrow", slot)))

            assertNotNull(reason, "the $slot is never left out")
            assertTrue(slot in reason, reason)
        }
    }

    @Test
    fun `a required line the top story already lacks is not charged to the foot, and a size that is not built is refused`() {
        assertNull(footLimitLoss(listOf(reading("badge", "legal")), listOf(reading("badge", "legal"))))
        assertEquals("$key is not built", footLimitLoss(top, listOf(reading("badge", name = "story/es-MX" + LIMIT_SUFFIX))))
    }

    @Test
    fun `a story that does not build at the longest copy, a badge or a rider newly left out, or a line newly squeezed, is a loss, and only the optional lines are allowed`() {
        val clean = listOf(reading())
        val failed = listOf(WordsReading(key, 0.0, 0.0, setOf("does not build"), story = true))
        val squeezed = listOf(WordsReading(key, 90.0, 5.0, setOf("squeezed headline"), story = true))

        assertNotNull(footLimitLoss(clean, failed), "a build that fails is a loss")
        assertTrue("does not build" in footLimitLoss(clean, failed).orEmpty())
        assertNotNull(footLimitLoss(clean, listOf(reading("badge"))), "a badge newly left out is a loss")
        assertNotNull(footLimitLoss(clean, listOf(reading("rider-1"))), "a rider newly left out is a loss")
        assertNotNull(footLimitLoss(clean, squeezed), "a headline newly squeezed is a loss")
        assertNull(footLimitLoss(failed, failed), "a failure the top has too is not charged to the candidate")
        assertNull(footLimitLoss(clean, listOf(reading("subheadline", "eyebrow"))), "control: the optional lines are allowed")
    }
}
