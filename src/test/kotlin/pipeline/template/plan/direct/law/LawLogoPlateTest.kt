package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.PICTURE_WINDOW_SLOTS
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.LOGO_BARE_NOTE
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.overlaps
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A logo that lies over the photograph cannot be read in either of its colors, and nothing in the builder measures a photograph:
 * in a directed plan a logo whose box overlaps the picture window as drawn takes its plate, at every size of the four
 * references, with the photograph at the top and at the bottom. A logo that stands wholly on a flat color it can be read on (the seam's wedge
 * hides the photograph under it) is drawn bare there, and the origin says that the plan's plate was left out.
 */
class LawLogoPlateTest {
    private val brand = exampleBrands.first()
    private val content = brand.content(brand.products.first(), "en")
    private val formats = builtInFormats()

    private val templates: Map<String, Template> = referenceDirections.flatMap { reference ->
        listOf(false, true).map { bottom -> "${reference.file} bottom=$bottom" to referenceTemplate(reference, bottom) }
    }.toMap()

    private fun built(template: Template, format: Format): CreativeDocument =
        (buildDocument(template, format, content, brand.tokens, exampleFonts) as BuildResult.Built).document

    private fun CreativeDocument.logo(): Layer.Logo? = layers.filterIsInstance<Layer.Logo>().firstOrNull()

    private fun CreativeDocument.windows(): List<Layer.Image> =
        layers.filterIsInstance<Layer.Image>().filter { it.visible && it.slot in PICTURE_WINDOW_SLOTS }

    private fun CreativeDocument.logoOverPicture(): Boolean {
        val logo = logo() ?: return false

        return windows().any { layerBox(logo).overlaps(layerBox(it)) }
    }

    private fun CreativeDocument.plated(): Boolean = layers.any { it.slot == "logo-plate" }

    @Test
    fun `a logo over the picture window takes a plate directly under it, over the picture, that holds the logo`() {
        var over = 0
        var bare = 0

        for ((name, template) in templates)
            for (format in formats) {
                val document = built(template, format)

                if (!document.logoOverPicture())
                    continue

                over++

                if (document.origin?.logoNote == LOGO_BARE_NOTE) {
                    bare++
                    assertFalse(document.plated(), "$name ${format.id}: a logo drawn bare over the window has no plate")

                    continue
                }

                val logo = checkNotNull(document.logo())
                val at = document.layers.indexOf(logo)
                val plate = layerBox(document.layers[at - 1])
                val picture = document.layers.indexOf(document.windows().first())

                val holds =
                    plate.x <= logo.x &&
                    plate.y <= logo.y &&
                    plate.x + plate.width >= logo.x + logo.width &&
                    plate.y + plate.height >= logo.y + logo.height

                assertEquals("logo-plate", document.layers[at - 1].slot, "$name ${format.id}: the plate is the layer right under the logo")
                assertTrue(picture < at - 1, "$name ${format.id}: the plate is drawn over the picture")
                assertTrue(holds, "$name ${format.id}: the plate holds the logo")
            }

        assertTrue(over > 20, "positive control: the logo lies over the picture in many cells ($over)")
        assertTrue(bare in 1 until over, "positive control: some logo over the window is drawn bare on a flat color, and not all ($bare of $over)")
    }

    @Test
    fun `the same plans not directed put no plate under a logo over the photograph, which is what the rule adds`() {
        val unplated = templates.values.flatMap { template -> formats.map { built(template.copy(directed = false), it) } }
            .filter { it.logoOverPicture() && !it.plated() }

        assertTrue(unplated.isNotEmpty(), "positive control: without the rule a logo over the photograph goes without a plate")
    }

    @Test
    fun `a logo clear of the picture window is plated as it was, by the old rule alone`() {
        var clear = 0

        for ((name, template) in templates)
            for (format in formats) {
                val document = built(template, format)

                if (document.logo() == null || document.logoOverPicture())
                    continue

                clear++
                assertEquals(built(template.copy(directed = false), format).plated(), document.plated(), "$name ${format.id}")
            }

        assertTrue(clear > 20, "positive control: some logos lie clear of the picture ($clear)")
    }
}
