package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_PANELS
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.systemPlan
import io.github.clacy44.creative.pipeline.template.plan.systemPlanIds
import io.github.clacy44.creative.pipeline.template.splitExamples
import java.awt.BasicStroke
import java.awt.Shape
import java.awt.geom.Area as OutlineArea
import java.awt.geom.Rectangle2D
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

/**
 * The two system plans (layouts/systems) carry their devices into the seven banner sizes, and still pass every check
 * and the proof.
 */
@Tag("slow")
class SystemBannersTest {
    private fun accepted(id: String): AcceptedPlan {
        val result = acceptPlan(Files.readString(Path.of("src/main/resources/layouts/systems/$id.json")), "system-$id")
        return assertIs<PlanResult.Ok<AcceptedPlan>>(result, id + (if (result is PlanResult.Refused) ": " + result.problems.joinToString(" | ") else "")).value
    }

    private val bannerSizes = builtInFormats().filter { aspectClassOf(it) == AspectClass.WIDE || aspectClassOf(it) == AspectClass.STRIP }

    @Test
    fun `both system plans carry banner devices, for the wide shape and for the strip shape`() {
        assertEquals(7, bannerSizes.size)

        for (id in systemPlanIds) {
            val banners = checkNotNull(systemPlan(id)?.banners) { "$id has no banners" }
            assertTrue(banners.wide != null && banners.wide.panels.isNotEmpty(), "$id wide")
            assertTrue(banners.strip != null && banners.strip.panels.isNotEmpty(), "$id strip")
        }
    }

    @Test
    fun `both system plans pass every check and the proof for both example brands in every language, banners included`() = runBlocking {
        for (id in systemPlanIds) {
            val plan = accepted(id)
            assertEquals(emptyList(), checkPlan(plan.plan), id)

            for (brand in exampleBrands)
                assertEquals(
                    emptyList(),
                    proveTemplate(plan.template, proofCampaignOf(brand)).problems,
                    "$id ${brand.id}"
                )
        }
    }

    /**
     * The panels and banner devices of [template] that lie over the product of an example campaign, in any size:
     * "<example> <size>: <slot>".
     */
    private fun coveringProduct(template: Template): List<String> {
        val covered = mutableListOf<String>()

        for (example in splitExamples)
            for (format in builtInFormats()) {
                val built = buildDocument(template, format, example.content("en"), example.brand.tokens, exampleFonts) as? BuildResult.Built ?: continue
                val layers = built.document.layers
                val product = layers.indexOfFirst { it.slot == "product" }

                if (product < 0)
                    continue

                val box = Rectangle2D.Double(layers[product].x, layers[product].y, layers[product].width, layers[product].height)
                layers.asSequence()
                    .drop(product + 1)
                    .filterIsInstance<Layer.Shape>()
                    .filter {
                        it.visible && (it.slot?.startsWith("panel-") == true || it.slot?.startsWith("banner-") == true)
                    }
                    .forEach { layer ->
                        // A line is what an outline draws: the area its stroke covers; any other shape covers its whole
                        // outline.
                        val outline: Shape = shapePath(
                            layer.shape,
                            Box(layer.x, layer.y, layer.width, layer.height),
                            layer.cornerRadius,
                            layer.points
                        )

                        val drawn = if (layer.fill == null) {
                            layer.stroke?.let { BasicStroke(it.width.toFloat()).createStrokedShape(outline) } ?: outline
                        } else {
                            outline
                        }

                        if (OutlineArea(drawn).apply { intersect(OutlineArea(box)) }.isEmpty.not())
                            covered += "${example.brand.id}/${example.product.id} ${format.id}: ${layer.slot}"
                    }
            }

        return covered
    }

    @Test
    fun `no panel of a system plan lies over the product of an example campaign in any of the five shapes, in any of the seventeen sizes`() {
        for (id in systemPlanIds)
            assertEquals(emptyList(), coveringProduct(accepted(id).template).take(40), id)
    }

    @Test
    fun `the measure finds a panel that is over the product, so that the pass above is not an empty search`() {
        // A panel the size of the artboard, drawn after the picture in every shape of the plan, covers the product
        // wherever the picture is.
        val over = Panel(PanelShape.RECT, Area(0, 0, 12, 12), Role.INK, 100, true)
        val plan = planShapes.fold(checkNotNull(systemPlan("red-geometric"))) { acc, shape -> acc.withShape(shape) { it.copy(panels = it.panels.take(MAX_PANELS - 1) + over) } }
        val compiledPlan = compilePlan(plan, "cover-control")
        assertEquals(emptyList(), (compiledPlan as? PlanResult.Refused)?.problems.orEmpty(), "the control plan compiles")
        val found = coveringProduct((compiledPlan as PlanResult.Ok).value)
        assertTrue(found.isNotEmpty(), "positive control: a full panel over the picture is found")
        // The control panel is the last of its shape's panels, and the shape with the most panels (up to the cap)
        // numbers it highest.
        val top = planShapes.maxOf { minOf(MAX_PANELS - 1, checkNotNull(systemPlan("red-geometric")!!.layouts[it]).panels.size) } + 1
        assertTrue(found.any { it.endsWith("panel-$top") }, found.take(5).toString())
    }

    @Test
    fun `at each of the seven banner sizes, with each example product as the seeded campaigns show it (the product over its backdrop), the document holds at least one banner device`() {
        val bare = mutableListOf<String>()

        for (id in systemPlanIds) {
            val template = accepted(id).template

            for (example in splitExamples)
                for (format in bannerSizes) {
                    val built = assertIs<BuildResult.Built>(
                        buildDocument(template, format, example.content("en"), example.brand.tokens, exampleFonts),
                        "$id ${example.brand.id}/${example.product.id} ${format.id}"
                    )

                    if (built.document.layers.none { it.slot?.startsWith("banner-") == true })
                        bare += "$id ${example.brand.id}/${example.product.id} ${format.id} (${format.width}x${format.height})"
                }
        }

        assertEquals(emptyList(), bare, "banner sizes with no device")
    }

    @Test
    fun `at each of the seven banner sizes, with each example brand and one photograph, the document holds at least one banner device`() {
        for (id in systemPlanIds) {
            val template = accepted(id).template

            for (brand in exampleBrands)
                for (format in bannerSizes) {
                    val built = assertIs<BuildResult.Built>(
                        buildDocument(
                            template,
                            format,
                            brand.content(brand.products.first(), exampleLocales.first()),
                            brand.tokens,
                            exampleFonts
                        ),
                        "$id ${brand.id} ${format.id}"
                    )
                    val devices = built.document.layers.filter { it.slot?.startsWith("banner-") == true }
                    assertTrue(devices.isNotEmpty(), "$id ${brand.id} ${format.id} (${format.width}x${format.height}) has no banner device")
                }
        }
    }
}
