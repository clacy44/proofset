package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.Origin
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.format.defaultSafeArea
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.Template
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private val designNames = listOf("live-strideon-diagonal-surge", "live-strideon-full-trail-poster", "live-strideon-crisp-trail-split")

private fun templateOf(name: String): Template {
    val stored = Files.readString(Path.of("src/test/resources/layout-live/$name.json"))
    val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(stored, PlanForm.STORED)).value

    return assertIs<PlanResult.Ok<Template>>(compilePlan(plan, name)).value
}

private fun frameOf(box: Box, width: Double, height: Double) = listOf(box.x, box.y, width - box.x - box.width, height - box.y - box.height)

private fun gapOf(a: Box, b: Box): Double {
    val dx = max(0.0, max(a.x - (b.x + b.width), b.x - (a.x + a.width)))
    val dy = max(0.0, max(a.y - (b.y + b.height), b.y - (a.y + a.height)))

    return hypot(dx, dy)
}

/** The plate of a logo keeps its air from the frame's edges and stays under 86 percent of the frame's width; a plate keeps its gap from a product; a design with a plate keeps marks off it. */
class PlateAirTest {
    private val brand = galleryBrands.first { it.id == "strideon" }
    private val content = brand.content(brand.productIds.first(), brand.locales.first()).copy(heroSubject = strideon.first().facts.heroSubject())
    private val formats = builtInFormats()

    private fun synthetic(plate: Box, logo: Box, width: Int = 120, height: Int = 600, safe: Insets = defaultSafeArea(width, height)): CreativeDocument {
        val shape = Layer.Shape(id = "logo-plate", name = "Logo plate", slot = "logo-plate", x = plate.x, y = plate.y, width = plate.width, height = plate.height, shape = ShapeKind.RECT)
        val mark = Layer.Logo(id = "logo", name = "Logo", slot = "logo", x = logo.x, y = logo.y, width = logo.width, height = logo.height)

        return CreativeDocument(
            artboard = Artboard(width = width, height = height, safeArea = safe),
            layers = listOf(shape, mark),
            origin = Origin(templateId = "t", formatId = "f", productId = "p", locale = "en")
        )
    }

    @Test
    fun `the plate of a logo keeps the larger of 6 px and 5 percent of the short side, and never more than 24 px, from every edge and is under 86 percent of the width at every size of the three designs`() {
        var plates = 0
        var narrowed = 0
        val faults = mutableListOf<String>()

        for (name in designNames) {
            val template = templateOf(name)

            for (format in formats.filter { it.safeArea == null }) {
                val built = buildDocumentFinished(template, format, content, brand.tokens, exampleFonts) as? BuildResult.Built ?: continue
                val plate = built.document.layers.firstOrNull { it.slot == "logo-plate" } ?: continue
                val box = Box(plate.x, plate.y, plate.width, plate.height)
                val air = min(24.0, max(6.0, 0.05 * min(format.width, format.height)))
                val logo = built.document.layers.first { it is Layer.Logo }
                plates++

                if (built.document.origin?.plateNote?.contains(PLATE_FIT_NOTE) == true)
                    narrowed++

                val sides = frameOf(box, format.width.toDouble(), format.height.toDouble())

                if (sides.any { it < air - 0.01 })
                    faults += "$name ${format.id}: the plate is nearer an edge than $air px: $sides"

                if (box.width > 0.86 * format.width + 0.01)
                    faults += "$name ${format.id}: the plate is ${box.width} px wide in a frame ${format.width} px wide"

                if (logo.height < 16.0 - 0.01)
                    faults += "$name ${format.id}: the logo is ${logo.height} px tall, under its floor"
            }
        }

        assertTrue(plates >= 30, "positive control: $plates plates")
        assertTrue(narrowed >= 2, "positive control: the logo is drawn smaller at $narrowed sizes")
        assertEquals(emptyList(), faults)
    }

    @Test
    fun `a plate wider than 86 percent of the frame, or nearer an edge than the air, is cut back toward its logo and the origin says so`() {
        val logo = Box(12.0, 564.9, 96.0, 23.9)
        val document = synthetic(Box(4.0, 557.7, 112.0, 38.3), logo)
        val held = platesClamped(document)
        val plate = held.layers.first { it.slot == "logo-plate" }

        assertTrue(plate.width <= 0.86 * 120 + 0.01, "the plate is ${plate.width} px wide")
        assertTrue(plate.x >= 6.0 - 0.01 && 120 - plate.x - plate.width >= 6.0 - 0.01, "the plate stands at ${plate.x} with width ${plate.width}")
        assertTrue(plate.x <= logo.x && plate.x + plate.width >= logo.x + logo.width, "the plate keeps the whole logo")
        val told = held.origin?.plateNote.orEmpty()

        assertTrue(PLATE_EDGE_NOTE in told && PLATE_WIDTH_NOTE in told, "the origin says what was done: $told")
        assertTrue(PLATE_PRODUCT_NOTE !in told, "no product box was given, so the plate was not kept off a product: $told")
    }

    @Test
    fun `a plate that is only too close to the edge is told as held from the edge, and a plate that is only too wide as narrowed`() {
        val near = platesClamped(synthetic(Box(2.0, 300.0, 60.0, 40.0), Box(12.0, 305.0, 40.0, 30.0))).origin?.plateNote
        val wide = platesClamped(synthetic(Box(6.0, 300.0, 108.0, 40.0), Box(30.0, 305.0, 60.0, 30.0))).origin?.plateNote

        assertEquals(PLATE_EDGE_NOTE, near, "a plate nearer the edge than its air is only held from the edge")
        assertEquals(PLATE_WIDTH_NOTE, wide, "a plate within the air of the edges but wider than its limit is only narrowed")
    }

    @Test
    fun `a plate whose logo is wider than the widest a plate may be is told as held from the edge, and never as narrowed, because it is not`() {
        val document = synthetic(Box(2.0, 300.0, 116.0, 40.0), Box(5.0, 305.0, 110.0, 30.0))
        val held = platesClamped(document)
        val plate = held.layers.first { it.slot == "logo-plate" }
        val told = held.origin?.plateNote.orEmpty()

        assertTrue(plate.width > 0.86 * 120, "positive control: the plate is still wider than the limit, flush to its logo: ${plate.width} px")
        assertTrue(PLATE_EDGE_NOTE in told, "positive control: the plate moved off the edge: $told")
        assertTrue(PLATE_WIDTH_NOTE !in told, "the plate was not narrowed to the widest a plate may be: $told")
    }

    @Test
    fun `a frame with bands of its own keeps the older edge floor and no width cap changes its plate`() {
        val logo = Box(60.0, 1300.0, 300.0, 100.0)
        val document = synthetic(Box(30.0, 1270.0, 360.0, 160.0), logo, width = 1080, height = 1920, safe = Insets(250.0, 0.0, 250.0, 0.0))
        val held = platesClamped(document)

        assertEquals(document.layers, held.layers)
    }

    @Test
    fun `a plate keeps the words' gap from a product box beside or below it, never under its logo, and says so`() {
        val logo = Box(12.0, 7.2, 80.0, 28.8)
        val document = synthetic(Box(6.0, 6.0, 96.0, 40.6), logo)
        val product = Box(10.0, 49.9, 100.0, 300.0)
        val before = gapOf(document.layers.first { it.slot == "logo-plate" }.let { Box(it.x, it.y, it.width, it.height) }, product)
        val held = platesClamped(document, listOf(product))
        val plate = held.layers.first { it.slot == "logo-plate" }.let { Box(it.x, it.y, it.width, it.height) }

        assertTrue(before < 6.0, "positive control: the plate stands $before px from the product")
        assertTrue(gapOf(plate, product) >= 6.0 - 0.01, "the plate stands ${gapOf(plate, product)} px from the product")
        assertTrue(plate.y + plate.height >= logo.y + logo.height, "the plate keeps the whole logo")
        // The logo stands 1.2 px from the plate's top edge, under the least padding, and the plate stands at its air from the edge there: the edge's sentence is true of it as well as the product's.
        assertEquals("$PLATE_PRODUCT_NOTE $PLATE_EDGE_NOTE", held.origin?.plateNote, "the origin says the plate was kept off the product, and that the edge holds its top padding under the least")
        assertEquals(platesClamped(document).layers.first { it.slot == "logo-plate" }.let { it.height }, 40.6, 0.5)
    }

    @Test
    fun `a large frame asks no more air than 24 px`() {
        val logo = Box(64.8, 64.8, 259.2, 64.6)
        val document = synthetic(Box(10.0, 10.0, 317.3, 103.3), logo, width = 1080, height = 1080)
        val plate = platesClamped(document).layers.first { it.slot == "logo-plate" }

        assertEquals(24.0, plate.x, 0.01)
        assertEquals(24.0, plate.y, 0.01)
    }

    @Test
    fun `a logo on a plate stands off the words' edge by at most its plate's least padding, and a logo with no plate keeps the shared edge exactly, at every size of the three designs`() {
        var onPlate = 0
        var offEdge = 0
        var bare = 0
        val faults = mutableListOf<String>()

        for (name in designNames) {
            val template = templateOf(name)

            for (format in formats.filter { it.safeArea == null }) {
                val before = buildDocument(template, format, content, brand.tokens, exampleFonts) as? BuildResult.Built ?: continue
                val after = buildDocumentFinished(template, format, content, brand.tokens, exampleFonts) as? BuildResult.Built ?: continue
                val was = before.document.layers.first { it is Layer.Logo }
                val now = after.document.layers.first { it is Layer.Logo }

                if (!sharesEdgeWithWords(before.document))
                    continue

                // A plate's padding is kept at the least by seating the logo inward, so a logo on a plate may stand off the words' edge by that padding and no further: the eye lines up the plate's edge.
                val moved = abs(was.x - now.x)
                val allowed = if (after.document.layers.any { it.slot == "logo-plate" }) leastPlateReach(Box(now.x, now.y, now.width, now.height)) else 0.0

                if (allowed > 0.0)
                    onPlate++
                else
                    bare++

                if (moved > 0.01 && allowed > 0.0)
                    offEdge++

                if (moved > allowed + 0.01)
                    faults += "$name ${format.id}: the logo was at ${was.x} and is at ${now.x}, off the edge by more than ${allowed} px"
            }
        }

        assertTrue(onPlate >= 10, "positive control: a logo on a plate shares an edge with the words at $onPlate sizes")
        assertTrue(offEdge >= 1, "positive control: a logo on a plate stands off the edge at $offEdge sizes")
        assertTrue(bare >= 1, "positive control: a logo with no plate shares an edge with the words at $bare sizes")
        assertEquals(emptyList(), faults)
    }
}
