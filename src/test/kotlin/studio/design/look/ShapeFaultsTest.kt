package io.github.clacy44.creative.studio.design.look

import io.github.clacy44.creative.pipeline.format.AspectClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** How a fault's sentence is filed under a class (ShapeFaults.kt), and what a fault at a banner keeps. */
class ShapeFaultsTest {
    @Test
    fun `a sentence of the picture rules at a banner is filed under that banner class`() {
        assertEquals(AspectClass.STRIP, shapeOfSentence("strip picture (Leaderboard 728x90): the product is cut off; make the window wider"))
        assertEquals(AspectClass.WIDE, shapeOfSentence("wide picture (Wide banner 1200x300): the product is cut off; make the window wider"))
        assertEquals(AspectClass.STRIP, faultsOf(listOf("strip picture (Mobile banner 320x50): the product is cut off")).single().shape)
    }

    @Test
    fun `a sentence of a shape of the plan is filed as it was, and any other sentence is filed under no shape`() {
        assertEquals(AspectClass.SQUARE, shapeOfSentence("square picture (Social square 1080x1080): the product is cut off"))
        assertEquals(AspectClass.TALL, shapeOfSentence("tall: the headline is small"))
        assertEquals(AspectClass.STRIP, shapeOfSentence("strip logo plate (Leaderboard 728x90): it covers 100% of the product"))
        assertEquals(AspectClass.STRIP, shapeOfSentence("strip text area: it sits on the picture"))
        assertNull(shapeOfSentence("stripe picture (x): y"))
        assertNull(shapeOfSentence("banners strip panel 1: a fade is not allowed on a banner"))
        assertNull(shapeOfSentence("name: has 2 characters; use 3 to 32"))
    }

    @Test
    fun `a fault at a banner keeps no shape of the plan, as a fault under no shape did`() {
        val banner = listOf(Fault(AspectClass.STRIP, "strip picture (Mobile banner 320x50): the product is cut off"))
        val square = listOf(Fault(AspectClass.SQUARE, "square picture (Social square 1080x1080): the product is cut off"))

        assertEquals(emptySet(), keptShapes(banner, compiled = true))
        assertTrue(AspectClass.SQUARE !in keptShapes(square, compiled = true))
        assertEquals(5 - 1, keptShapes(square, compiled = true).size)
        assertEquals(5, keptShapes(emptyList(), compiled = true).size)
    }
}
