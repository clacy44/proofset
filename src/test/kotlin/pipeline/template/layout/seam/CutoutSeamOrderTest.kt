package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.CreativeContent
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

/**
 * Where the layers of a seam sit in a built document: over a single photograph right after it (the corner marks under them), and in a
 * cut-out between the Backdrop and the Product, so that the product stands over the bands, with the corner marks right after the
 * Product, where they have always been.
 */
class CutoutSeamOrderTest {
    private val seam = seamOf(
        SeamKind.DIAGONAL,
        lean = 24.0,
        depth = 0.12,
        riders = listOf(
            riderOf(1, RiderShape.BAND, RiderPlace.PHOTO).copy(color = "brand:ink"),
            riderOf(2, RiderShape.GHOST, RiderPlace.PHOTO, thickness = "0.02u").copy(color = "brand:ink", opacity = 0.6),
            riderOf(3, RiderShape.DOTS, RiderPlace.CORNER).copy(color = "brand:surface"),
            riderOf(4, RiderShape.OUTLINE, RiderPlace.ACROSS, thickness = "0.012u", at = 0.85, length = 0.25).copy(color = "brand:surface")
        )
    )

    /** The photograph is tinted: a line and a dot are drawn only where the ground under them is known. */
    private val template = tintedHero(seamTemplate(seam, circleButton = false), "brand:ink")
    private val cutout = splitExamples.first().content("en")
    private val single = migasol.content(migasol.products.first(), "en")

    private fun layersOf(content: CreativeContent, format: Format): List<Layer> =
        assertIs<BuildResult.Built>(buildDocument(template, format, content, migasol.tokens, exampleFonts), format.id).document.layers

    private fun List<Layer>.indexOfSlot(slot: String): Int = indexOfFirst { it.slot == slot }

    private val bands = Regex("rider-[124]-(band|ghost|outline)(-\\d+)?")
    private val marks = Regex("rider-3-dots-\\d+")

    @Test
    fun `in a cut-out the wedge and the bands lie between the Backdrop and the Product, and the corner marks right after the Product`() {
        var withMarks = 0

        for (format in builtInFormats()) {
            val layers = layersOf(cutout, format)
            val backdrop = layers.indexOfSlot("backdrop")
            val product = layers.indexOfSlot("product")
            val seamAt = layers.indices.filter { layers[it].slot.orEmpty().startsWith("seam-wedge-") || bands.matches(layers[it].slot.orEmpty()) }
            val markAt = layers.indices.filter { marks.matches(layers[it].slot.orEmpty()) }

            assertTrue(backdrop >= 0 && product == backdrop + 1 + seamAt.size, "${format.id}: the Product follows the seam's layers directly")
            assertTrue(seamAt.isNotEmpty() && seamAt.all { it in (backdrop + 1) until product }, "${format.id}: the seam's layers lie between the two: $seamAt")
            assertTrue(markAt.all { it > product }, "${format.id}: the corner marks lie over the Product: $markAt")

            if (markAt.isNotEmpty())
                withMarks++
        }

        assertTrue(withMarks > 0, "positive control: corner marks are drawn in some size")
    }

    @Test
    fun `over a single photograph the wedge and the bands lie right after the photograph, over the corner marks, as before`() {
        for (format in builtInFormats()) {
            val layers = layersOf(single, format)
            val hero = layers.indexOfSlot("hero")
            val seamAt = layers.indices.filter { layers[it].slot.orEmpty().startsWith("seam-wedge-") || bands.matches(layers[it].slot.orEmpty()) }
            val markAt = layers.indices.filter { marks.matches(layers[it].slot.orEmpty()) }

            assertEquals(-1, layers.indexOfSlot("product"), "${format.id}: a single photograph has no Product")
            assertTrue(seamAt.all { it > hero }, "${format.id}: the seam lies over the photograph")
            assertTrue(markAt.all { mark -> seamAt.all { mark < it } }, "${format.id}: the corner marks lie under the seam's layers, as they did")
        }
    }

    @Test
    fun `the outline lies beneath the product with the other layers of the seam, and does not move or shrink the product`() {
        val without = tintedHero(seamTemplate(seam.copy(riders = seam.riders.filter { it.kind != RiderShape.OUTLINE }), circleButton = false), "brand:ink")
        var drawn = 0

        for (format in builtInFormats()) {
            val layers = layersOf(cutout, format)
            val product = layers.first { it.slot == "product" }
            val outlineAt = layers.indexOfFirst { it.slot == "rider-4-outline" }
            val plain = assertIs<BuildResult.Built>(buildDocument(without, format, cutout, migasol.tokens, exampleFonts), format.id).document.layers.first { it.slot == "product" }

            if (outlineAt >= 0) {
                assertTrue(outlineAt < layers.indexOf(product), "${format.id}: the outline lies beneath the product")
                drawn++
            }

            assertEquals(listOf(plain.x, plain.y, plain.width, plain.height), listOf(product.x, product.y, product.width, product.height), "${format.id}: the outline is no obstacle to the product")
        }

        assertTrue(drawn > 0, "positive control: the outline is drawn in some size")
    }
}
