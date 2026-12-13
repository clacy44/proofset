package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.check.of
import io.github.clacy44.creative.pipeline.check.review
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The wash keeps the contrast the text check asks, by the check's own measure: a wash is drawn at its full mix or left out with a
 * note, exactly as the check finds no fault the wash makes. Half of that mix is never drawn here: on a white ground the swath's black
 * at half the mix is under the contrast a wash needs to be seen, so a wash that would break the words is left out, not thinned. The
 * ground is white and the swath black, so that the wash is a gray, and the words are a gray whose contrast against the ground is
 * swept from comfortable to just enough.
 */
class WashContrastTest {
    private val brand = migasol
    private val format = builtInFormats().first { it.id == "social-square" }
    private val content = brand.content(brand.products.first(), "en")

    private fun grayTemplate(gray: Int): Template {
        val swath = riderOf(1, RiderShape.SWATH, RiderPlace.ACROSS).copy(color = "#000000")
        val base = seamTemplate(seamOf(SeamKind.STRAIGHT, riders = listOf(swath)), circleButton = false)
        val hex = "#%02x%02x%02x".format(gray, gray, gray)

        return base.copy(
            layouts = base.layouts.mapValues { (_, layout) ->
                layout.copy(
                    background = "#ffffff",
                    stacks = layout.stacks.map { stack ->
                        stack.copy(items = stack.items.map { item -> item.copy(style = item.style.copy(color = hex, accent = null)) })
                    }
                )
            }
        )
    }

    private fun built(gray: Int): CreativeDocument =
        assertIs<BuildResult.Built>(buildDocument(grayTemplate(gray), format, content, brand.tokens, exampleFonts)).document

    private fun washes(document: CreativeDocument): List<Layer> = document.layers.filter { it.slot.orEmpty().startsWith("wash-") }

    private fun findings(document: CreativeDocument): Set<String> =
        review(document, brand.context("en"), brand.kit).of("text_contrast").filter { it.status == Status.WARNING }.map { it.layerId.orEmpty() }.toSet()

    @Test
    fun `a wash is drawn at its mix or left out with a note, never thinned, and the check finds no fault that it makes`() {
        val levels = (60..230 step 5).associateWith { built(it) }
        val outcome = levels.mapValues { (_, document) -> washes(document).map { it.opacity }.distinct() }

        assertTrue(outcome.values.any { it == listOf(WASH_MIX) }, "positive control: some words keep the full wash $outcome")
        assertTrue(outcome.values.none { it == listOf(WASH_MIX / 2) }, "no words take a wash under the floor $outcome")
        assertTrue(outcome.values.any { it.isEmpty() }, "positive control: some words leave the wash out $outcome")

        for ((gray, document) in levels) {
            val bare = document.copy(layers = document.layers.filter { it !in washes(document) })

            assertEquals(emptySet(), findings(document) - findings(bare), "gray $gray: the wash makes a fault the check finds")

            if (washes(document).isEmpty())
                assertNotNull(document.origin?.washNote, "gray $gray: a wash left out says so")
            else
                assertNull(document.origin?.washNote, "gray $gray: a wash that is drawn has no note")
        }
    }

    @Test
    fun `the full mix is refused only where the check would find a fault in it`() {
        val levels = (60..230 step 5).associateWith { built(it) }
        val kept = levels.values.first { washes(it).isNotEmpty() }
        val refused = levels.filter { (_, document) -> washes(document).isEmpty() }

        assertTrue(refused.isNotEmpty(), "positive control: some words leave the wash out")

        for ((gray, document) in refused) {
            val background = document.layers.indexOfFirst { it.slot == "background" }
            val full = document.copy(layers = document.layers.toMutableList().apply { addAll(background + 1, washes(kept)) })

            assertTrue((findings(full) - findings(document)).isNotEmpty(), "gray $gray: the check would find a fault at the full mix")
        }
    }
}
