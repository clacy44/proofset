package io.github.clacy44.creative.pipeline.template.plan.fit

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The measure that decides whether the sentence about the words standing in the middle of their rows is told ([middleHolds]): the ground above them and under them differ by one row or less. */
class MiddleHoldsTest {
    @Test
    fun `gaps that differ by a row or less hold`() {
        assertTrue(gapsHold(88.9 to 80.9, 600.0), "the gaps measured at 120 by 600")
        assertTrue(gapsHold(50.0 to 100.0, 600.0), "a row's difference is the limit")
        assertTrue(gapsHold(0.0 to 0.0, 600.0), "words that fill their room leave no ground to share")
    }

    @Test
    fun `gaps that differ by more than a row do not hold, so the sentence is not told`() {
        assertFalse(gapsHold(116.0 to 16.0, 600.0), "the ground above the words is seven times the ground under them")
        assertFalse(gapsHold(50.0 to 100.5, 600.0), "just over a row")
        assertFalse(gapsHold(null, 600.0), "a size with no window or no words does not hold")
    }
}
