package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.ImageTone
import io.github.clacy44.creative.pipeline.document.style.ToneMode
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.product.ProductCut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Where the engine puts the tone of a template's picture: on the photograph, never on the product cut out of it. */
class ToneEngineTest {
    private val cut = ProductCut("cutout/hot-cake-mix", 1254, 1254, 430, 363, 392, 707)
    private val format = builtInFormats().single { it.id == "social-square" }

    private fun template(tone: PictureTone): Template {
        val plan = basePlan.withShape(AspectClass.SQUARE) { it.copy(picture = checkNotNull(it.picture).copy(tone = tone)) }
        return assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "made-tone")).value
    }

    private fun build(template: Template, content: CreativeContent): CreativeDocument =
        buildDocument(template, format, content, migasol.tokens, exampleFonts).let { assertIs<BuildResult.Built>(it).document }

    private fun CreativeDocument.picture(id: String): Layer.Image = layers.filterIsInstance<Layer.Image>().single { it.id == id }

    private val content = migasol.content(migasol.products[0], "en")

    @Test
    fun `the backdrop takes the template's tone and the product beside it keeps its colors`() {
        val document = build(
            template(PictureTone.MONO),
            content.copy(product = cut, backdrop = "backdrop/hot-cake-mix")
        )
        assertEquals(ImageTone(ToneMode.MONO), document.picture("backdrop").tone)
        assertEquals(ImageTone(), document.picture("product").tone)
    }

    @Test
    fun `a tinted tone reaches the backdrop with the brand's own color for the tint, and the product still has none`() {
        val document = build(
            template(PictureTone.TINTED),
            content.copy(product = cut, backdrop = "backdrop/hot-cake-mix")
        )
        assertEquals(ToneMode.TINTED, document.picture("backdrop").tone.mode)
        assertEquals(ImageTone(), document.picture("product").tone)
    }

    @Test
    fun `a hero picture takes the template's tone, and a template without one leaves the picture in color`() {
        assertEquals(
        ImageTone(ToneMode.MONO),
        build(template(PictureTone.MONO), content).picture("hero").tone
    )
        assertEquals(ImageTone(), build(template(PictureTone.NONE), content).picture("hero").tone)
    }
}
