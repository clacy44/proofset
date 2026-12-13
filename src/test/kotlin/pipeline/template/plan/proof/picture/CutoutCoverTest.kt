package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.seam.riderOf
import io.github.clacy44.creative.pipeline.template.layout.seam.seamOf
import io.github.clacy44.creative.pipeline.template.layout.seam.seamTemplate
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import io.github.clacy44.creative.pipeline.template.splitExamples
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * What the picture rules take as covering the product: in a cut-out only the layers above the Product layer (the seam's band lies
 * beneath it, and the product stands over it); over a single photograph, which has no Product layer, the same band is a layer over the
 * picture and counts.
 */
class CutoutCoverTest {
    private val format = builtInFormats().first { it.id == "social-square" }
    private val template = seamTemplate(
        seamOf(SeamKind.DIAGONAL, lean = 24.0, depth = 0.12, riders = listOf(riderOf(1, RiderShape.BAND, RiderPlace.PHOTO, thickness = "0.24u"))),
        circleButton = false
    )

    private fun windowOf(content: CreativeContent): Pair<HeroWindow, CreativeDocument> {
        val document = assertIs<BuildResult.Built>(buildDocument(template, format, content, migasol.tokens, exampleFonts)).document

        return checkNotNull(heroWindowOf(document, AspectClass.SQUARE, "square")) to document
    }

    private fun isBand(layer: Layer): Boolean = layer.slot.orEmpty().startsWith("rider-1-band")

    @Test
    fun `a band beneath the product covers nothing in a cut-out and the same band covers over a single photograph`() {
        val (cut, cutDocument) = windowOf(splitExamples.first().content("en"))
        val (single, singleDocument) = windowOf(migasol.content(migasol.products.first(), "en"))

        assertTrue(cutDocument.layers.any { isBand(it) }, "control: the cut-out is drawn with the band")
        assertTrue(singleDocument.layers.any { isBand(it) }, "control: the single photograph is drawn with the band")
        assertTrue(cut.over.none { isBand(it) }, "the band lies beneath the Product and covers nothing: ${cut.over.map { it.slot }}")
        assertTrue(cut.product != null, "the cut-out's window knows its product")
        assertTrue(single.over.any { isBand(it) }, "positive control: over a single photograph the band covers: ${single.over.map { it.slot }}")
    }
}
