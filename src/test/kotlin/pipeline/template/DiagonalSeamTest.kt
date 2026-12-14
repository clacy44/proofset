package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.format.builtInFormats
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The Diagonal design's color panel and accent stripe meet on one slanted edge, and the photograph under them must not show
 * through that edge at any size.
 */
class DiagonalSeamTest {
    private val brand = galleryBrands.first { it.id == "strideon" }
    private val content = brand.content(brand.productIds.first(), brand.locales.first())
    private val diagonal = builtInTemplates().first { it.id == "diagonal" }

    @Test
    fun `the picture does not show through where the stripe meets the panel at 1080 by 1080`() {
        val square = builtInFormats().first { it.id == "social-square" }

        for ((label, tokens) in listOf("the accent equal to the primary" to accentAsPrimary(brand.tokens), "the brand's own accent" to brand.tokens)) {
            val leak = assertNotNull(seamLeak(diagonal, square, content, tokens, "panel", "stripe"))

            assertTrue(leak.pixels > 1000, "positive control, $label: ${leak.pixels} pixels lie inside the panel and the stripe")
            assertTrue(leak.lightest >= 250, "positive control, $label: the picture is white beside the stripe, its lightest pixel has green ${leak.lightest}")
            assertTrue(leak.worst <= SEAM_TOLERANCE, "$label: a pixel inside the panel and the stripe is ${leak.worst} levels from any blend of the two")
        }
    }

    @Test
    fun `the picture does not show through the seam in any layout of the design, at every format`() {
        val faults = mutableListOf<String>()
        var measured = 0

        for (format in builtInFormats())
            for ((label, tokens) in listOf("equal" to accentAsPrimary(brand.tokens), "own" to brand.tokens)) {
                val leak = assertNotNull(seamLeak(diagonal, format, content, tokens, "panel", "stripe"))
                measured += leak.pixels

                if (leak.pixels == 0 || leak.worst > SEAM_TOLERANCE)
                    faults += "${format.id} (${format.width} x ${format.height}), accent $label: ${leak.pixels} pixels, ${leak.worst} levels off"
            }

        assertTrue(measured > 10000, "positive control: $measured pixels measured")
        assertEquals(emptyList(), faults)
    }
}
