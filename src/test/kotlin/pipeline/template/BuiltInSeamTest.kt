package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.format.builtInFormats
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Where two shapes of a built-in design meet on an edge, the picture or the ground under them must not show through that
 * edge, at any size.
 */
class BuiltInSeamTest {
    private val brand = galleryBrands.first { it.id == "strideon" }
    private val content = brand.content(brand.productIds.first(), brand.locales.first())

    /** The seams of [id] that show what lies under them, one sentence each, and how many pixels the measure covered. */
    private fun seamFaults(id: String, pairs: List<Pair<String, String>>): Pair<List<String>, Int> {
        val template = builtInTemplates().first { it.id == id }
        val faults = mutableListOf<String>()
        var measured = 0

        for (format in builtInFormats())
            for ((first, second) in pairs)
                for ((label, tokens) in listOf("equal" to accentAsPrimary(brand.tokens), "own" to brand.tokens)) {
                    val leak = seamLeak(template, format, content, tokens, first, second) ?: continue
                    measured += leak.pixels

                    if (leak.pixels == 0 || leak.worst > SEAM_TOLERANCE)
                        faults += "$first | $second at ${format.id}, accent $label: ${leak.worst.toInt()} levels off"
                }

        return faults to measured
    }

    @Test
    fun `the picture does not show through the seams between the bands of the mid-band design, at every format`() {
        val (faults, measured) = seamFaults("mid-band", listOf("band-trim-back" to "band-trim", "band-trim" to "band", "band" to "foot"))

        assertTrue(measured > 10000, "positive control: $measured pixels measured")
        assertEquals(emptyList(), faults)
    }

    @Test
    fun `the ground does not show through the seam between the shelf and its lip in the bottom-shelf design, at every format`() {
        val (faults, measured) = seamFaults("bottom-shelf", listOf("shelf-face" to "shelf-lip"))

        assertTrue(measured > 10000, "positive control: $measured pixels measured")
        assertEquals(emptyList(), faults)
    }
}
