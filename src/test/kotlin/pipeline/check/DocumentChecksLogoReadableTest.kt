package io.github.clacy44.creative.pipeline.check

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.GradientStop
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.doc
import io.github.clacy44.creative.pipeline.render.imageLayer
import io.github.clacy44.creative.pipeline.render.migasolContext
import io.github.clacy44.creative.pipeline.render.migasolKit
import io.github.clacy44.creative.pipeline.render.shapeLayer
import io.github.clacy44.creative.pipeline.render.solid
import io.github.clacy44.creative.pipeline.template.GalleryBrand
import io.github.clacy44.creative.pipeline.template.galleryBrands
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val coffee: GalleryBrand by lazy { galleryBrands.single { it.id == "ember-hill-coffee" } }

private const val PRIMARY_PANEL = "#3B2417"
private const val SURFACE_PANEL = "#F4EBDD"

private fun logo() = Layer.Logo(id = "logo", name = "Logo", x = 40.0, y = 40.0, width = 160.0, height = 40.0)

private fun backdrop(color: String) = shapeLayer(
    "background",
    ShapeKind.RECT,
    0.0,
    0.0,
    480.0,
    320.0,
    fill = solid(color)
)

private fun on(vararg layers: Layer): CreativeDocument =
    doc(480, 320, *layers).let { it.copy(artboard = it.artboard.copy(safeArea = Insets(0.0, 0.0, 0.0, 0.0))) }

private fun readable(document: CreativeDocument, renderContext: RenderContext = coffee.context("en")): List<CheckOutcome> =
    review(document, renderContext, coffee.kit).of("logo_readable")

/**
 * The check that warns when a logo cannot be read on the flat color under it (DocumentChecks.kt, next to the minimum
 * size).
 */
class DocumentChecksLogoReadableTest {
    @Test
    fun `a wordmark on a panel of its own color warns with a plain sentence, the layer, and what was measured`() {
        val warning = readable(on(backdrop(PRIMARY_PANEL), logo())).single()
        assertEquals(Status.WARNING, warning.status)
        assertEquals("logo", warning.layerId)
        assertTrue(warning.message.startsWith("The logo is drawn in nearly the same color as what it sits on"), warning.message)
        assertEquals("27 percent of the logo shows", warning.measured)
        assertEquals("more than 50 percent", warning.limit)
    }

    @Test
    fun `the same logo on the page color passes, once`() {
        val result = readable(on(backdrop(SURFACE_PANEL), logo())).single()
        assertEquals(Status.PASS, result.status)
    }

    @Test
    fun `a plate in the page color under the logo makes it pass`() {
        val plate = shapeLayer(
            "logo-plate",
            ShapeKind.RECT,
            30.0,
            30.0,
            180.0,
            60.0,
            fill = solid("brand:surface"),
            cornerRadius = 30.0
        )
        assertEquals(Status.PASS, readable(on(backdrop(PRIMARY_PANEL), plate, logo())).single().status)
    }

    @Test
    fun `a plate that is no better than the panel does not make it pass`() {
        val plate = shapeLayer("logo-plate", ShapeKind.RECT, 30.0, 30.0, 180.0, 60.0, fill = solid("brand:ink"))
        assertEquals(Status.WARNING, readable(on(backdrop(PRIMARY_PANEL), plate, logo())).single().status)
    }

    @Test
    fun `a logo over a picture is not measured, and the review says so in a sentence of its own`() {
        val picture = imageLayer("hero", "hero/slow-mornings", 0.0, 0.0, 480.0, 320.0)
        val outcome = readable(on(backdrop(PRIMARY_PANEL), picture, logo())).single()

        assertEquals(Status.NOT_CHECKED, outcome.status)
        assertEquals("The logo stands on the photograph, where its contrast is not measured: look at it.", outcome.message)
        assertEquals("logo", outcome.layerId)
    }

    @Test
    fun `a logo moved off its plate onto the photograph keeps its place in the review as a check that was not made`() {
        val picture = imageLayer("hero", "hero/slow-mornings", 0.0, 0.0, 480.0, 320.0)
        val plate = shapeLayer("logo-plate", ShapeKind.RECT, 30.0, 30.0, 180.0, 60.0, fill = solid("brand:surface"), cornerRadius = 30.0)
        val onPlate = on(backdrop(PRIMARY_PANEL), picture, plate, logo())
        val onPicture = onPlate.copy(layers = onPlate.layers.map { if (it.id == "logo") (it as Layer.Logo).copy(x = 260.0, y = 220.0) else it })
        val before = review(onPlate, coffee.context("en"), coffee.kit)
        val after = review(onPicture, coffee.context("en"), coffee.kit)

        assertEquals(Status.PASS, before.of("logo_readable").single().status, "control: on its plate the logo is measured and read")
        assertEquals(Status.NOT_CHECKED, after.of("logo_readable").single().status)
        assertTrue(after.size >= before.size, "the review has ${after.size} outcomes where it had ${before.size}")
    }

    @Test
    fun `a logo over a gradient is not measured and gives no outcome`() {
        val gradient = shapeLayer(
            "fade",
            ShapeKind.RECT,
            0.0,
            0.0,
            480.0,
            320.0,
            fill = Fill.Linear(90.0, listOf(GradientStop(0.0, PRIMARY_PANEL), GradientStop(1.0, SURFACE_PANEL)))
        )
        assertTrue(readable(on(backdrop(PRIMARY_PANEL), gradient, logo())).isEmpty())
    }

    @Test
    fun `a logo with a background of its own is read on any ground`() {
        val own = migasolContext()
        val outcomes = review(on(backdrop(PRIMARY_PANEL), logo()), own, migasolKit).of("logo_readable")
        assertEquals(Status.PASS, outcomes.single().status)
    }

    @Test
    fun `a kit whose logo colors are not known is not measured`() {
        val t = coffee.tokens
        val blind = RenderContext(
            BrandTokens(t.colors, t.display, t.text, t.logos, t.logoAspects, t.revision),
            coffee.context("en").fonts,
            coffee.images,
            coffee.context("en").locale
        )
        assertTrue(readable(on(backdrop(PRIMARY_PANEL), logo()), blind).isEmpty())
    }

    @Test
    fun `a hidden logo and a creative without a logo are not measured`() {
        assertTrue(readable(on(backdrop(PRIMARY_PANEL), logo().copy(visible = false))).isEmpty())
        assertTrue(readable(on(backdrop(PRIMARY_PANEL))).isEmpty())
    }

    @Test
    fun `a logo drawn from a file of its own is not measured, because the kit does not describe it`() {
        assertTrue(readable(on(backdrop(PRIMARY_PANEL), logo().copy(asset = "logo/primary"))).isEmpty())
    }
}
