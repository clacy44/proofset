package io.github.clacy44.creative.studio.design.layout

import kotlin.test.Test
import kotlin.test.assertEquals

class EmptyGroundTest {
    @Test
    fun `a tile with no cover is empty whole`() {
        val found = largestEmptyRectangle(100.0, 50.0, emptyList())

        assertEquals(5000.0, found.area)
    }

    @Test
    fun `a column under a logo that holds nothing else is the largest rectangle`() {
        val logo = GroundBox(0.0, 0.0, 40.0, 10.0)
        val words = GroundBox(40.0, 0.0, 60.0, 50.0)

        val found = largestEmptyRectangle(100.0, 50.0, listOf(logo, words))

        assertEquals(GroundBox(0.0, 10.0, 40.0, 40.0), found)
    }

    @Test
    fun `a cover that only touches a rectangle's edge does not meet it`() {
        val found = largestEmptyRectangle(100.0, 50.0, listOf(GroundBox(50.0, 0.0, 50.0, 50.0)))

        assertEquals(GroundBox(0.0, 0.0, 50.0, 50.0), found)
    }

    @Test
    fun `two covers that overlap are counted once in the covered area`() {
        val covered = coveredArea(100.0, 100.0, listOf(GroundBox(0.0, 0.0, 50.0, 50.0), GroundBox(25.0, 25.0, 50.0, 50.0)))

        assertEquals(4375.0, covered)
    }

    @Test
    fun `the empty rectangle may lie across several cells that the covers cut`() {
        val dots = listOf(GroundBox(10.0, 10.0, 5.0, 5.0), GroundBox(80.0, 40.0, 5.0, 5.0))

        val found = largestEmptyRectangle(100.0, 50.0, dots)

        assertEquals(GroundBox(15.0, 0.0, 85.0, 40.0), found)
    }
}
