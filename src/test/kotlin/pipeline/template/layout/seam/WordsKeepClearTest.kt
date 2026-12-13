package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** What a corner mark keeps clear of, as set: the laid lines of each text, and the whole box of a button, a logo and a badge. */
class WordsKeepClearTest {
    private val format = builtInFormats().first { it.id == "social-square" }
    private val document = assertIs<BuildResult.Built>(
        buildDocument(seamTemplate(seamOf(SeamKind.DIAGONAL, lean = 24.0), circleButton = false), format, migasol.content(migasol.products.first(), "en"), migasol.tokens, exampleFonts)
    ).document
    private val context = RenderContext(tokens = migasol.tokens, fonts = exampleFonts, images = { null }, locale = Locale.ENGLISH)

    @Test
    fun `a text gives its lines, which are narrower than its column, a button gives its box, and an invisible layer gives nothing`() {
        val headline = document.layers.filterIsInstance<Layer.Text>().first { it.slot == "headline" }
        val cta = document.layers.filterIsInstance<Layer.Cta>().first()
        val lines = keepClearBoxes(listOf(headline), context)

        assertTrue(lines.isNotEmpty() && lines.all { it.width <= headline.width + 1e-6 }, "a box for each laid line: $lines")
        assertTrue(lines.any { it.width < headline.width - 1.0 }, "a line is set narrower than the column, which the layer's box keeps clear too wide")
        assertEquals(listOf(layerBox(cta)), keepClearBoxes(listOf(cta), context))
        assertEquals(emptyList(), keepClearBoxes(listOf(headline.copy(visible = false), cta.copy(visible = false)), context))
    }
}
