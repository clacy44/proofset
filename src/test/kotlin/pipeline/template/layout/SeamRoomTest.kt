package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.layout.seam.EdgeSide
import kotlin.test.Test
import kotlin.test.assertEquals

/** A column of words is cut back from the seam's edge to the room the product is given, and only where it lies on the ground side of it. */
class SeamRoomTest {
    private val window = Box(0.0, 0.0, 1000.0, 700.0)

    @Test
    fun `a column under the window begins the room below its bottom edge, keeping its foot`() {
        val column = Box(50.0, 716.0, 900.0, 400.0)

        assertEquals(Box(50.0, 780.0, 900.0, 336.0), awayFrom(column, window, listOf(EdgeSide.BOTTOM), 80.0))
        assertEquals(column, awayFrom(column, window, listOf(EdgeSide.BOTTOM), 0.0), "positive control: with no room the column is as it was")
    }

    @Test
    fun `a column beside a right edge, over a top edge and before a left edge is cut the same way`() {
        assertEquals(Box(610.0, 100.0, 430.0, 800.0), awayFrom(Box(560.0, 100.0, 480.0, 800.0), Box(0.0, 0.0, 540.0, 1080.0), listOf(EdgeSide.RIGHT), 70.0))
        assertEquals(Box(50.0, 0.0, 900.0, 270.0), awayFrom(Box(50.0, 0.0, 900.0, 290.0), Box(0.0, 300.0, 1000.0, 700.0), listOf(EdgeSide.TOP), 30.0))
        assertEquals(Box(0.0, 0.0, 440.0, 800.0), awayFrom(Box(0.0, 0.0, 480.0, 800.0), Box(500.0, 0.0, 500.0, 800.0), listOf(EdgeSide.LEFT), 60.0))
    }

    @Test
    fun `a column that straddles the edge, lies far from it, or would keep under half its extent is not touched`() {
        val disc = Box(400.0, 650.0, 200.0, 120.0)
        val far = Box(50.0, 900.0, 900.0, 100.0)
        val thin = Box(50.0, 716.0, 900.0, 100.0)

        assertEquals(disc, awayFrom(disc, window, listOf(EdgeSide.BOTTOM), 80.0), "the seam's disc stands on the edge")
        assertEquals(far, awayFrom(far, window, listOf(EdgeSide.BOTTOM), 80.0), "a column already further than the room")
        assertEquals(thin, awayFrom(thin, window, listOf(EdgeSide.BOTTOM), 80.0), "a cut that leaves under half the column's height")
        assertEquals(Box(1100.0, 716.0, 100.0, 300.0), awayFrom(Box(1100.0, 716.0, 100.0, 300.0), window, listOf(EdgeSide.RIGHT), 80.0), "a column that shares no extent with the edge")
    }
}
