package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.LogoLayer
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Built
import io.github.clacy44.creative.pipeline.template.buildDocument
import io.github.clacy44.creative.pipeline.template.builtInTemplates
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The sentences of the overlap rules. */
class OverlapRulesTest {
    @Test
    fun `a gap is written with a decimal point whatever the language of the machine is`() {
        val brand = exampleBrands.first()
        val format = builtInFormats().first { it.id == "social-square" }
        val built = assertIs<Built>(
            buildDocument(
                builtInTemplates().first(),
                format,
                brand.content(brand.products.first(), "en"),
                brand.tokens,
                exampleFonts
            )
        )
        val headline = built.document.layers.filterIsInstance<TextLayer>().first { it.slot == "headline" }
        // The logo moved onto the headline: the two overlap.
        val moved = built.document.copy(layers = built.document.layers.map { if (it is LogoLayer) it.copy(x = headline.x, y = headline.y) else it })
        val saved = Locale.getDefault()
        try {
            for (locale in listOf(Locale.US, Locale.GERMANY, Locale.FRANCE, Locale.forLanguageTag("ar-EG"))) {
                Locale.setDefault(locale)
                val found = overlapProblems(moved, brand.context("en"), format)
                assertTrue(found.isNotEmpty(), locale.toString())
                for (sentence in found) assertTrue(
                    Regex("[a-z]+ and [a-z]+ are -?[0-9]+\\.[0-9] px apart").matches(sentence),
                    "$locale: $sentence"
                )
            }
        } finally {
            Locale.setDefault(saved)
        }
        Locale.setDefault(Locale.GERMANY)
        try {
            assertEquals(
                overlapProblems(moved, brand.context("en"), format),
                overlapProblems(moved, brand.context("en"), format)
            )
        } finally {
            Locale.setDefault(saved)
        }
    }
}
