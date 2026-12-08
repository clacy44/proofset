package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.render.Box
import kotlin.test.Test
import kotlin.test.assertEquals

/** Where a box lands when it is moved into the safe area (C.3). */
class LayoutBoxesTest {
    @Test
    fun `a box as wide as the area is kept at the area's left edge and is not cut, even when rounding puts the right bound below it`() {
        // 64.8 + 950.4 - 950.4 is 64.79999999999995, a hair below 64.8.
        val moved = moveInside(Box(0.0, 0.0, 1080.0, 10.0), Box(64.8, 0.0, 950.4, 100.0))
        assertEquals(64.8, moved.x)
        assertEquals(950.4, moved.width)
        assertEquals(0.0, moved.y)
        assertEquals(10.0, moved.height)
    }

    @Test
    fun `a box as high as the area is kept at the area's top edge on the other axis too`() {
        val moved = moveInside(Box(5.0, 0.0, 10.0, 1920.0), Box(0.0, 115.2, 100.0, 1689.6))
        assertEquals(115.2, moved.y)
        assertEquals(1689.6, moved.height)
        assertEquals(5.0, moved.x)
    }

    @Test
    fun `a box that lies outside the area is moved in, and one that lies inside is left where it is`() {
        val area = Box(10.0, 20.0, 100.0, 100.0)
        assertEquals(Box(60.0, 70.0, 50.0, 50.0), moveInside(Box(500.0, 500.0, 50.0, 50.0), area))
        assertEquals(Box(10.0, 20.0, 50.0, 50.0), moveInside(Box(-30.0, -30.0, 50.0, 50.0), area))
        assertEquals(Box(30.0, 40.0, 50.0, 50.0), moveInside(Box(30.0, 40.0, 50.0, 50.0), area))
    }

    @Test
    fun `a box larger than the area is cut to it, and with an aspect it is shrunk back to that shape`() {
        val area = Box(0.0, 0.0, 100.0, 50.0)
        assertEquals(Box(0.0, 0.0, 100.0, 50.0), moveInside(Box(-20.0, 10.0, 300.0, 80.0), area))
        val logo = moveInside(Box(0.0, 0.0, 400.0, 100.0), area, aspect = 4.0)
        assertEquals(4.0, logo.width / logo.height)
        assertEquals(100.0, logo.width)
    }
}
