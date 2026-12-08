package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.BadgeLayer
import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.ImageLayer
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.ShapeLayer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.layout.Built
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.isBannerSlot
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.BannerDevices
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PlanBanners
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.systemPlan
import io.github.clacy44.creative.pipeline.template.plan.systemPlanIds
import io.github.clacy44.creative.pipeline.template.splitExamples
import java.awt.geom.Area as OutlineArea
import java.awt.geom.Rectangle2D
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The engine leaves out a banner device whose outline meets the words, the button, the logo, the badge or the product,
 * and says nothing of it (LayoutEngine.kt).
 */
class BannerYieldTest {
    private val bannerSizes = builtInFormats().filter { aspectClassOf(it) == AspectClass.WIDE || aspectClassOf(it) == AspectClass.STRIP }

    private fun panel(shape: PanelShape, area: Area) = Panel(shape, area, Role.ACCENT, 100, false)

    private val everywhere = panel(PanelShape.RECT, Area(0, 0, 12, 12))

    private fun template(wide: List<Panel>, strip: List<Panel> = wide): Template =
        compiled(
            checkNotNull(builtInPlan("arch")).copy(banners = PlanBanners(BannerDevices(wide), BannerDevices(strip)))
        )

    private fun build(template: Template, size: Int, split: Boolean) = assertIs<Built>(
        buildDocument(
            template, bannerSizes[size],
            if (split) splitExamples.first().content("en") else exampleBrands.first().let { it.content(it.products.first(), exampleLocales.first()) },
            (if (split) splitExamples.first().brand else exampleBrands.first()).tokens, exampleFonts
        )
    ).document

    private fun List<Layer>.devices() = filterIsInstance<ShapeLayer>().filter { isBannerSlot(it.slot) }

    private fun outline(layer: ShapeLayer) = shapePath(
        layer.shape,
        Box(layer.x, layer.y, layer.width, layer.height),
        layer.cornerRadius,
        layer.points
    )

    @Test
    fun `the slots of a device are the banner slots, and no other slot is`() {
        for (slot in listOf("banner-1", "banner-12", "banner-3-m2", "banner-2-arc3", "banner-4-m10")) assertTrue(isBannerSlot(slot), slot)
        for (slot in listOf(null, "", "banner", "banner-", "banner-x", "banner-1-x", "banner-1-m", "banner-1-m1-m2", "panel-1", "panel-1-m1", "logo-plate", "product", "xbanner-1")) assertFalse(isBannerSlot(slot), slot.toString())
    }

    @Test
    fun `a device across the whole banner is left out at every banner size, with split content and with one photograph, and nothing says so`() {
        val template = template(listOf(everywhere))
        for (split in listOf(true, false)) for (size in bannerSizes.indices) {
            val document = build(template, size, split)
            assertEquals(emptyList(), document.layers.devices().map { it.slot }, "${bannerSizes[size].id} split=$split")
            assertEquals(
                emptyList(),
                document.origin?.dropped.orEmpty().filter { it.slot.startsWith("banner") },
                "${bannerSizes[size].id} split=$split: a device left out is not a note"
            )
        }
    }

    @Test
    fun `a device that meets nothing is kept, and a device across the words after it is left out, with the kept one's slot unchanged`() {
        // The first three panels of the red-geometric plan, whose banner devices are placed clear of the words, with
        // and without a panel over the whole banner added after them.
        val system = checkNotNull(systemPlan("red-geometric"))
        fun with(extra: List<Panel>) = compiled(
            system.copy(banners = PlanBanners(
                BannerDevices(checkNotNull(system.banners?.wide).panels.take(3) + extra),
                BannerDevices(checkNotNull(system.banners.strip).panels.take(3) + extra)
            )),
            "system-red-geometric"
        )
        val alone = with(emptyList())
        val withBoth = with(listOf(everywhere))
        val example = splitExamples.first()
        var kept = 0
        for (format in bannerSizes) {
            fun slots(template: Template) = assertIs<Built>(
                buildDocument(template, format, example.content("en"), example.brand.tokens, exampleFonts)
            ).document.layers.devices().map { it.slot }
            assertEquals(slots(alone), slots(withBoth), format.id)
            kept += slots(alone).size
        }
        assertTrue(
            kept >= bannerSizes.size,
            "positive control: the clear devices survive ($kept in all, for ${bannerSizes.size} sizes)"
        )
    }

    @Test
    fun `what is left of the devices never meets the button, the badge or the product, grown by nothing, at any banner size of either system plan with either kind of content`() {
        var checked = 0
        for (id in systemPlanIds) {
            val template = compiled(checkNotNull(systemPlan(id)), "system-$id")
            for (example in splitExamples) for (format in bannerSizes) {
                val document = assertIs<Built>(
                    buildDocument(template, format, example.content("en"), example.brand.tokens, exampleFonts)
                ).document
                val boxes = document.layers.filter { it is CtaLayer || (it is ImageLayer && it.slot == "product") || (it is BadgeLayer && it.rotation == 0.0) }
                    .map { Rectangle2D.Double(it.x, it.y, it.width, it.height) }
                for (device in document.layers.devices()) {
                    val area = OutlineArea(outline(device))
                    for (box in boxes) {
                        val shared = OutlineArea(area).apply { intersect(OutlineArea(box)) }
                        assertTrue(
                            shared.isEmpty,
                            "$id ${example.brand.id}/${example.product.id} ${format.id}: ${device.slot} meets a box"
                        )
                    }
                    checked++
                }
            }
        }
        assertTrue(checked > 20, "positive control: $checked devices were measured")
    }

    @Test
    fun `the shapes of the plan's own five shapes are not banner devices and are never left out by the banner rule`() {
        val square = builtInFormats().first { aspectClassOf(it) == AspectClass.SQUARE }
        val brand = exampleBrands.first()
        fun panels(plan: LayoutPlan) = assertIs<Built>(
            buildDocument(
                compiled(plan),
                square,
                brand.content(brand.products.first(), exampleLocales.first()),
                brand.tokens,
                exampleFonts
            )
        )
            .document.layers.asSequence()
            .filterIsInstance<ShapeLayer>()
            .filter { it.slot?.startsWith("panel-") == true }
            .map { it.slot }
            .toList()
        val plan = checkNotNull(systemPlan("red-geometric"))
        val without = panels(plan)
        assertTrue(without.isNotEmpty(), "positive control: the plan has panels in the square")
        assertEquals(
            without,
            panels(
                plan.copy(banners = PlanBanners(BannerDevices(listOf(everywhere)), BannerDevices(listOf(everywhere))))
            ),
            "the banner devices change nothing in the square"
        )
    }
}
