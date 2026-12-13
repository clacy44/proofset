package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.HeroSubject
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.LayoutBuilder
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.heroCropAt
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The crop of the single photograph is decided in one place ([heroCrop]), which keeps off the badge the builder has
 * placed: the document, the seam's placement and the fit's [heroCropAt] never disagree on it.
 */
class HeroCropAgreesTest {
    private val format = builtInFormats().first { it.id == "social-square" }
    private val template = seamTemplate(sheetSeam(SeamKind.DIAGONAL))
    private val layout = template.layouts.getValue(AspectClass.SQUARE)
    private val spec = checkNotNull(layout.hero)

    /** A product of 0.2 by 0.5 of a square photograph, in its middle, and a badge to keep off. */
    private val content = migasol.content(migasol.products.first(), "en").copy(
        hero = "hero/located",
        heroSubject = HeroSubject(1000, 1000, 0.4, 0.25, 0.2, 0.5),
        badge = listOf("NEW")
    )

    private val pairs = listOf(0.2, 0.5, 0.8).flatMap { x ->
        listOf(0.2, 0.5, 0.8).flatMap { y -> listOf(1.0, 1.2).map { Crop(x, y, it) } }
    }

    private fun specWith(pair: Crop) = spec.copy(focusX = pair.focusX, focusY = pair.focusY, zoom = pair.zoom)

    private fun templateWith(pair: Crop) = template.copy(
        layouts = template.layouts + (AspectClass.SQUARE to layout.copy(hero = specWith(pair)))
    )

    private fun heroOf(layers: List<Layer>): Layer.Image = layers.filterIsInstance<Layer.Image>().first { it.slot == "hero" }

    @Test
    fun `the fit asks for the crop of the document, for any pair, the badge included`() {
        var moved = 0

        for (pair in pairs) {
            val retargeted = templateWith(pair)
            val built = buildDocument(retargeted, format, content, migasol.tokens, exampleFonts)
            val drawn = heroOf((built as BuildResult.Built).document.layers).crop
            val blind = LayoutBuilder(retargeted, format, content, migasol.tokens, exampleFonts).heroCrop(specWith(pair), layout)

            if (blind != drawn)
                moved++

            assertEquals(drawn, heroCropAt(template, format, content, migasol.tokens, exampleFonts, pair), "$pair")
        }

        assertTrue(moved > 0, "positive control: for some pair the badge changes the crop a builder with no copy placed gives")
    }

    @Test
    fun `inside one build the hero layer is drawn with the crop the builder answers once the copy is placed`() {
        for (pair in pairs) {
            val retargeted = templateWith(pair)
            val builder = LayoutBuilder(retargeted, format, content, migasol.tokens, exampleFonts)
            val built = builder.run() as BuildResult.Built
            val own = retargeted.layouts.getValue(AspectClass.SQUARE)
            val answered = builder.heroCrop(checkNotNull(own.hero), own)

            assertEquals(answered, heroOf(built.document.layers).crop, "$pair")
            assertNotNull(builder.layers.firstOrNull { it is Layer.Badge }, "$pair: the badge is placed")
        }
    }
}
