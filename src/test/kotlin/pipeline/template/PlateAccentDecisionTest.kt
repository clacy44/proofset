package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.AccentPlate
import io.github.clacy44.creative.pipeline.document.style.AccentTarget
import io.github.clacy44.creative.pipeline.render.color.colorDifference
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Where the brand's accent cannot be read as letters, a directed headline keeps it as a plate; where it can, or the plate would not show, it does not. */
class PlateAccentDecisionTest {
    private val tokens = galleryBrands.first { it.id == "strideon" }.tokens
    private val colors = listOf("brand:accent", "brand:secondary")

    private fun spec(on: String) = AccentSpec(AccentLine.LAST, colors, on, AccentTarget.LAST_WORD)

    @Test
    fun `lime on a light ground is kept as a plate of lime with the on-color as its letters`() {
        val accent = assertNotNull(headlineAccent(spec("brand:surface"), "brand:ink", 40.0, 700, tokens, plates = true))

        assertEquals("brand:onAccent", accent.color)
        assertEquals(AccentPlate("brand:accent"), accent.plate)
        assertTrue(colorDifference(resolveColor("brand:accent", tokens), resolveColor("brand:surface", tokens)) >= 20.0)
    }

    @Test
    fun `words on the accent ground get no plate, because the plate would be the color of the ground, and take the secondary color as before`() {
        val accent = assertNotNull(headlineAccent(spec("brand:accent"), "brand:onAccent", 40.0, 700, tokens, plates = true))

        assertNull(accent.plate)
        assertEquals("brand:secondary", accent.color)
    }

    @Test
    fun `with no plates asked for, the first color that stands out is taken as it always was`() {
        val accent = assertNotNull(headlineAccent(spec("brand:surface"), "brand:ink", 40.0, 700, tokens))

        assertNull(accent.plate)
        assertEquals("brand:secondary", accent.color)
    }

    @Test
    fun `an accent that stands out on its ground stays letters`() {
        val accent = assertNotNull(headlineAccent(spec("brand:ink"), "brand:surface", 40.0, 700, tokens, plates = true))

        assertNull(accent.plate)
        assertEquals("brand:accent", accent.color)
    }
}
