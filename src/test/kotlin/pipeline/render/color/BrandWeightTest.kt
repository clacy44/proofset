package io.github.clacy44.creative.pipeline.render.color

import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.render.migasolTokens
import io.github.clacy44.creative.pipeline.render.testFonts
import io.github.clacy44.creative.pipeline.render.text.BRAND_FAMILY
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.render.text.nearestWeight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The weight a layout writes for a brand's typography: the shift, the clamp and the snap to the family's own weights.
 */
class BrandWeightTest {
    private fun tokens(display: FontRef, text: FontRef) =
        BrandTokens(
            migasolTokens.colors,
            display,
            text,
            migasolTokens.logos,
            migasolTokens.logoAspects,
            migasolTokens.revision
        )

    private val reference = tokens(FontRef("Outfit", 800), FontRef("Outfit", 500))

    @Test
    fun `the reference pairing is the one the templates are drawn against`() {
        assertEquals(800, REFERENCE_DISPLAY_WEIGHT)
        assertEquals(500, REFERENCE_TEXT_WEIGHT)
        assertEquals(REFERENCE_DISPLAY_WEIGHT, migasolTokens.display.weight)
        assertEquals(REFERENCE_TEXT_WEIGHT, migasolTokens.text.weight)
    }

    @Test
    fun `a shifted weight is the template's weight plus the shift, kept within 100 and 900`() {
        assertEquals(
        700,
        shiftedWeight(800, -100)
    )
        assertEquals(900, shiftedWeight(800, 100))
        assertEquals(900, shiftedWeight(900, 400))
        assertEquals(900, shiftedWeight(600, 500))
        assertEquals(100, shiftedWeight(300, -400))
        assertEquals(100, shiftedWeight(100, -50))
        assertEquals(650, shiftedWeight(650, 0))
    }

    @Test
    fun `the nearest weight wins and a tie goes to the heavier one`() {
        assertEquals(500, nearestWeight(listOf(500, 700, 800), 400))
        assertEquals(700, nearestWeight(listOf(500, 700, 800), 600))
        assertEquals(800, nearestWeight(listOf(500, 700, 800), 900))
        assertEquals(500, nearestWeight(listOf(500, 700, 800), 100))
        assertEquals(700, nearestWeight(listOf(700, 500), 600))
        assertNull(nearestWeight(emptyList(), 400))
    }

    @Test
    fun `a family is drawn in the nearest weight it has, an unknown family in Inter's, an empty registry keeps the weight`() {
        assertEquals(
        500,
        testFonts.snapWeight("Outfit", 400)
    ) // Outfit has 500, 700 and 800
        assertEquals(700, testFonts.snapWeight("Outfit", 600))
        assertEquals(800, testFonts.snapWeight("Outfit", 900))
        assertEquals(800, testFonts.snapWeight("outfit", 800)) // the family is found whatever its case
        assertEquals(700, testFonts.snapWeight("Playfair Display", 600)) // 400, 700 and 900: 600 is nearer 700
        assertEquals(900, testFonts.snapWeight("Playfair Display", 800)) // a tie between 700 and 900
        // Inter has every hundred; 650 ties and goes heavier
        assertEquals(700, testFonts.snapWeight("No Such Family", 650))
        assertEquals(650, FontRegistry().snapWeight("Outfit", 650))
    }

    @Test
    fun `snapping agrees with what resolve draws`() {
        for (family in testFonts.families())
            for (wanted in 100..900 step 50) {
                val snapped = testFonts.snapWeight(family.family, wanted)
                assertEquals(
                    testFonts.resolve(FontRef(family.family, snapped), migasolTokens).font.fontName,
                    testFonts.resolve(FontRef(family.family, wanted), migasolTokens).font.fontName,
                    "${family.family} $wanted"
                )
            }
    }

    @Test
    fun `a brand at the reference weights is written with the weight its family draws, never one the family lacks`() {
        // Outfit has 500, 700 and 800: what the template names is snapped to them, a tie going to the heavier one.
        val expected = mapOf(
            100 to 500,
            400 to 500,
            500 to 500,
            600 to 700,
            650 to 700,
            700 to 700,
            750 to 800,
            800 to 800,
            900 to 800
        )

        for ((weight, drawn) in expected) {
            assertEquals(drawn, brandedWeight("brand:display", weight, reference, testFonts), "display $weight")
            assertEquals(drawn, brandedWeight("brand:text", weight, reference, testFonts), "text $weight")
        }
    }

    @Test
    fun `a heavier display face moves every display layer up and a lighter text face moves every text layer down, one step for one step`() {
        val brand = tokens(FontRef("Inter", 900), FontRef("Inter", 400))
        assertEquals(900, brandedWeight("brand:display", 800, brand, testFonts))
        assertEquals(700, brandedWeight("brand:display", 600, brand, testFonts))
        // eyebrow, button, legal one step lighter ...
        assertEquals(500, brandedWeight("brand:text", 600, brand, testFonts))
        assertEquals(400, brandedWeight("brand:text", 500, brand, testFonts)) // ... than the body, the hierarchy kept
        assertEquals(600, brandedWeight("brand:text", 700, brand, testFonts))
    }

    @Test
    fun `the shifted weight is clamped at both ends and then snapped to the family`() {
        val heavy = tokens(FontRef("Inter", 900), FontRef("Inter", 900))
        assertEquals(900, brandedWeight("brand:display", 900, heavy, testFonts)) // 1000 is clamped to 900
        assertEquals(900, brandedWeight("brand:text", 800, heavy, testFonts)) // 1200 is clamped to 900
        val light = tokens(FontRef("Inter", 100), FontRef("Inter", 100))
        // -300 is clamped to 100, Inter's lightest is 400
        assertEquals(400, brandedWeight("brand:display", 400, light, testFonts))
        // -100 is clamped to 100, then snapped up to 400
        assertEquals(400, brandedWeight("brand:text", 300, light, testFonts))
    }

    @Test
    fun `a family that lacks the shifted weight is drawn in the nearest one it has`() {
        // Outfit has 500, 700 and 800 only: a body at text 400 asks for 400 and is drawn in 500; a display at 600 asks
        // for 600 and is drawn in 700.
        val brand = tokens(FontRef("Outfit", 600), FontRef("Outfit", 400))
        assertEquals(500, brandedWeight("brand:text", 500, brand, testFonts))
        assertEquals(500, brandedWeight("brand:text", 600, brand, testFonts)) // asks 500
        assertEquals(700, brandedWeight("brand:display", 800, brand, testFonts)) // asks 600: a tie, the heavier
        assertEquals(500, brandedWeight("brand:display", 700, brand, testFonts)) // asks 500
    }

    @Test
    fun `each face is shifted by its own weight and snapped within its own family`() {
        val brand = tokens(FontRef("Playfair Display", 900), FontRef("Inter", 400))
        assertEquals(900, brandedWeight("brand:display", 800, brand, testFonts))
        assertEquals(400, brandedWeight("brand:text", 500, brand, testFonts))
        val oswald = tokens(FontRef("Oswald", 500), FontRef("Inter", 400))
        assertEquals(500, brandedWeight("brand:display", 800, oswald, testFonts)) // 800 - 300 = 500, Oswald has it
        assertEquals(500, brandedWeight("brand:display", 600, oswald, testFonts)) // 300, nearest in Oswald is 500
    }

    @Test
    fun `a brand without typography is drawn in its one weight everywhere, and a concrete family is not touched`() {
        // The kit's own font file is registered as family "brand" with the one weight it has (600).
        val own = FontRegistry().also { it.register(BRAND_FAMILY, 600, false, testFonts.resolve(FontRef("Inter", 600), migasolTokens).font, "brand") }
        val derived = tokens(FontRef(BRAND_FAMILY, 600), FontRef(BRAND_FAMILY, 600))

        for (weight in listOf(100, 400, 500, 600, 800, 900)) {
            assertEquals(600, brandedWeight("brand:display", weight, derived, own), "display $weight")
            assertEquals(600, brandedWeight("brand:text", weight, derived, own), "text $weight")
        }

        val heavy = tokens(FontRef("Inter", 900), FontRef("Inter", 900))
        assertEquals(700, brandedWeight("Oswald", 700, heavy, testFonts))
        assertEquals(650, brandedWeight("Some Family", 650, heavy, testFonts))
    }
}
