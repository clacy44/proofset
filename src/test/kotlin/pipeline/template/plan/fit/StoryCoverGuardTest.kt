package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.template.plan.fill.WordsReading
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The law refuses a story whose logo, words or badge lie over the product of any picture of the campaign by more than the picture rules let a
 * picture be covered (5 percent), whatever the top story covers: the rule is absolute (story-logo.md). A story the studio's fill guard would turn away as a new
 * kind of fault is never the law's choice. The readings of the story's size count every layer, the badge included, for every picture of the campaign.
 */
class StoryCoverGuardTest {
    private val key = "story/en"

    private fun reading(covered: Double, coveredAll: Double = covered) = WordsReading(key, 100.0, 5.0, emptySet(), covered = covered, story = true, coveredAll = coveredAll)

    @Test
    fun `a story that covers more than the picture rules allow is refused, whatever the top story covers`() {
        val reason = coverLoss(listOf(reading(0.06)))

        assertNotNull(reason)
        assertTrue("6 percent" in reason, reason)
        assertNotNull(coverLoss(listOf(reading(0.07))), "0.07 is refused although the top story reads 0.10: the rule is stricter than the checkpoint's allowance, to the guard's terms")
    }

    @Test
    fun `a story that covers up to five percent is admitted, and the badge counts`() {
        assertNull(coverLoss(listOf(reading(0.05))))
        assertNull(coverLoss(emptyList()), "a size the candidate does not read is not charged")
        assertEquals(null, coverLoss(listOf(reading(0.0))))
        assertNotNull(coverLoss(listOf(reading(covered = 0.0, coveredAll = 0.08))), "a badge that lies over the product is counted: coveredAll decides")
    }
}
