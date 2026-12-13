package io.github.clacy44.creative.pipeline.render.color

import kotlin.test.Test
import kotlin.test.assertEquals

class ContrastWordsTest {
    @Test
    fun `a value under a floor that rounds to the floor is written with one more place, rounded down`() {
        assertEquals("2.99", missedRatio(2.9964, 3.0, 1))
        assertEquals("1.998", missedRatio(1.9984, 2.0, 2))
        assertEquals("2.96", missedRatio(2.96, 3.0, 1))
    }

    @Test
    fun `a value over a ceiling that rounds to the ceiling is written with one more place, rounded up`() {
        assertEquals("1.61", missedRatio(1.6004, 1.6, 1))
        assertEquals("0.401", missedRatio(0.4004, 0.4, 2))
    }

    @Test
    fun `a value that does not collide with its limit keeps the precision of the sentence`() {
        assertEquals("2.6", missedRatio(2.5987, 3.0, 1))
        assertEquals("1.00", missedRatio(1.0, 3.0, 2))
        assertEquals("1.7", missedRatio(1.7041, 1.6, 1))
    }

    @Test
    fun `a value that is the limit is written as it rounds, and the limit keeps its precision`() {
        assertEquals("3.0", missedRatio(3.0, 3.0, 1))
        assertEquals("3.0", limitRatio(3.0, 1))
        assertEquals("3.00", limitRatio(3.0, 2))
        assertEquals("4.5", limitRatio(4.5, 1))
    }
}
