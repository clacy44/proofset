package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import io.github.clacy44.creative.pipeline.template.splitExamples
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** A wash belongs to its swath, not to the swath's strokes: a size that leaves every stroke out still draws the wash, where the class has one. */
class WashWithoutStrokeTest {
    private val contents = listOf(migasol.content(migasol.products.first(), "en"), splitExamples.first().content("en"))

    private fun template(length: Double, at: Double): Template {
        val swath = riderOf(1, RiderShape.SWATH, RiderPlace.CORNER, length = length).copy(at = at)

        return tintedHero(seamTemplate(seamOf(SeamKind.DIAGONAL, lean = 24.0, depth = 0.12, riders = listOf(swath)), circleButton = false), "brand:primary")
    }

    private fun built(template: Template, content: CreativeContent, format: Format): CreativeDocument =
        assertIs<BuildResult.Built>(buildDocument(template, format, content, migasol.tokens, exampleFonts), format.id).document

    private fun slots(document: CreativeDocument, prefix: String): List<Layer> = document.layers.filter { it.slot.orEmpty().startsWith(prefix) }

    @Test
    fun `a size that leaves every stroke of the swath out still draws its wash`() {
        var strokeless = 0

        for (content in contents)
            for (length in listOf(0.2, 1.0))
                for (at in listOf(0.0, 0.3, 0.6, 0.9))
                    for (format in builtInFormats().filter { washBandCount(aspectClassOf(it)) > 0 }) {
                        val document = built(template(length, at), content, format)

                        if (slots(document, "rider-1-swath-").isNotEmpty())
                            continue

                        strokeless++
                        assertTrue(slots(document, "wash-").isNotEmpty() || document.origin?.washNote != null, "${format.id}: no stroke, and the wash is neither drawn nor told")
                        assertEquals(null, document.origin?.washNote, "${format.id}: the wash is not refused for want of a stroke")
                    }

        assertTrue(strokeless > 0, "positive control: some size with a wash leaves every stroke out")
    }
}
