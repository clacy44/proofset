package io.github.clacy44.creative.studio.asset

import java.awt.Color
import kotlin.test.Test
import kotlin.test.assertEquals

class PlainBackdropTest {
    @Test
    fun `the plain backdrop is a square of the side the studio files, every pixel the given color`() {
        val image = plainBackdropImage(Color(0x12, 0x34, 0x56, 0x80))

        assertEquals(PLAIN_BACKDROP_SIDE, image.width)
        assertEquals(PLAIN_BACKDROP_SIDE, image.height)
        assertEquals(64, PLAIN_BACKDROP_SIDE)

        val colors = mutableSetOf<Int>()

        for (y in 0 until image.height)
            for (x in 0 until image.width)
                colors += image.getRGB(x, y) and 0xFFFFFF

        assertEquals(setOf(0x123456), colors)
    }
}
