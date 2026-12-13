package io.github.clacy44.creative.studio.design.layout

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * What the two settings mean (LayoutPath.kt, LayoutCast.kt): the directed path with the model's cast is what a job does when
 * no setting names a path, the words plain and studio are the way back, and a word that is not understood is the way back too.
 */
class LayoutDefaultsTest {
    @Test
    fun `no word and a blank one are the directed path, in any case and with spaces`() {
        assertEquals(LayoutPath.DIRECTED, layoutPathOf(null))
        assertEquals(LayoutPath.DIRECTED, layoutPathOf(""))
        assertEquals(LayoutPath.DIRECTED, layoutPathOf("   "))
        assertEquals(LayoutPath.DIRECTED, layoutPathOf(" Directed "))
    }

    @Test
    fun `plain, mixed and a word that is not known keep what they meant`() {
        assertEquals(LayoutPath.PLAIN, layoutPathOf("plain"))
        assertEquals(LayoutPath.PLAIN, layoutPathOf("  PlAiN "))
        assertEquals(LayoutPath.MIXED, layoutPathOf("Mixed"))
        assertEquals(LayoutPath.PLAIN, layoutPathOf("directly"))
        assertEquals(LayoutPath.PLAIN, layoutPathOf("plan"))
    }

    @Test
    fun `no word and a blank one are the model's cast, in any case and with spaces`() {
        assertEquals(LayoutCast.MODEL, layoutCastOf(null))
        assertEquals(LayoutCast.MODEL, layoutCastOf(""))
        assertEquals(LayoutCast.MODEL, layoutCastOf("  "))
        assertEquals(LayoutCast.MODEL, layoutCastOf(" MODEL "))
    }

    @Test
    fun `studio and a word that is not known are the studio's own cast`() {
        assertEquals(LayoutCast.STUDIO, layoutCastOf("studio"))
        assertEquals(LayoutCast.STUDIO, layoutCastOf(" Studio "))
        assertEquals(LayoutCast.STUDIO, layoutCastOf("modelled"))
    }
}
