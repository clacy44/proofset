package io.github.clacy44.creative.pipeline.template.product

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.template.builtInTemplates
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.layout.BuildOptions
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentWith
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.systemPlanIds
import io.github.clacy44.creative.pipeline.template.splitExamples
import java.awt.geom.Area
import java.awt.geom.Rectangle2D
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * In a banner (the wide and strip classes) the cut-out product keeps the larger of 4 px and 4 percent of the frame's shorter side from every edge of the frame
 * (ProductAir.kt): where it would not, it is drawn smaller about its foot, never cropped.
 */
class ProductAirTest {
    private val banners = listOf("mobile-banner", "large-mobile-banner", "leaderboard", "large-leaderboard", "billboard", "email-banner", "web-hero")
        .map { id -> builtInFormats().single { it.id == id } }

    private fun accepted(id: String): AcceptedPlan {
        val result = acceptPlan(Files.readString(Path.of("src/main/resources/layouts/systems/$id.json")), "system-$id")

        return assertIs<PlanResult.Ok<AcceptedPlan>>(result, id).value
    }

    /** The sentences, one for each build of a system plan at a banner size whose cut-out product is nearer than its air to an edge of the frame, with [options]. */
    private fun tooNear(options: BuildOptions): List<String> = buildList {
        for (id in systemPlanIds) {
            val template = accepted(id).template

            for (example in splitExamples)
                for (locale in exampleLocales)
                    for (format in banners) {
                        val built = buildDocumentWith(template, format, example.content(locale), example.brand.tokens, exampleFonts, options)
                        val product = (built as? BuildResult.Built)?.document?.layers?.filterIsInstance<Layer.Image>()?.firstOrNull { it.slot == "product" } ?: continue
                        val air = productAir(format.width.toDouble(), format.height.toDouble())
                        val nearest = minOf(product.x, product.y, format.width - product.x - product.width, format.height - product.y - product.height)

                        if (nearest < air - 1e-6)
                            add("$id ${example.product.id} $locale ${format.id}: the product is ${"%.1f".format(nearest)} px from an edge, air ${"%.1f".format(air)}")
                    }
        }
    }

    @Test
    fun `the air is the larger of 4 px and 4 percent of the shorter side`() {
        assertEquals(4.0, productAir(320.0, 100.0), 1e-9)
        assertEquals(4.0, productAir(320.0, 50.0), 1e-9)
        assertEquals(4.0, productAir(970.0, 90.0), 1e-9)
        assertEquals(25.6, productAir(1920.0, 640.0), 1e-9)
    }

    @Test
    fun `a product whose lid is cut by the top edge of 320 by 100 is set down to its air, and one that does not fit the room is drawn smaller about its foot`() {
        val cut = keptInFrame(Box(243.0, 0.0, 35.0, 92.0), 320.0, 100.0, 4.0)

        assertEquals(Box(243.0, 4.0, 35.0, 92.0), cut, "a can 92 high at the top edge fits the room of 92 and is only set down")

        val tall = keptInFrame(Box(243.0, 0.0, 35.0, 100.0), 320.0, 100.0, 4.0)

        assertEquals(92.0, tall.height, 1e-9, "a can the whole frame high is drawn at the room's height")
        assertEquals(35.0 * 0.92, tall.width, 1e-9, "in its proportions")
        assertEquals(243.0 + 35.0 / 2, tall.x + tall.width / 2, 1e-9, "about the middle of its foot")
        assertEquals(96.0, tall.y + tall.height, 1e-9, "and its foot is no lower than the air allows")

        val touching = keptInFrame(Box(296.0, 1.0, 17.0, 44.0), 320.0, 50.0, 4.0)

        assertEquals(42.0, touching.height, 1e-9, "at 320 by 50 the can that touches the top is drawn at the room's 42")
        assertTrue(touching.y >= 4.0 - 1e-9 && touching.y + touching.height <= 46.0 + 1e-9, touching.toString())
        assertEquals(Box(100.0, 10.0, 30.0, 40.0), keptInFrame(Box(100.0, 10.0, 30.0, 40.0), 320.0, 100.0, 4.0), "a product that keeps its air is not touched")
        assertEquals(Box(1.0, 1.0, 50.0, 50.0), keptInFrame(Box(1.0, 1.0, 50.0, 50.0), 6.0, 6.0, 4.0), "a frame with no room is left as it is")
    }

    @Test
    fun `no cut-out product of a system plan stands nearer than its air to an edge of a banner, and without the rule some do`() {
        val without = tooNear(BuildOptions(productAir = false))

        assertTrue(without.isNotEmpty(), "positive control: without the rule the product stands within its air of an edge in some banner")
        assertEquals(emptyList(), tooNear(BuildOptions()))
    }

    private fun Layer.Image.within(format: Format, box: Box): Boolean {
        val outline = mask?.let { shapePath(it.shape, Box(x, y, width, height), it.cornerRadius, it.points) } ?: Rectangle2D.Double(x, y, width, height)
        val room = Area(outline).apply { intersect(Area(Rectangle2D.Double(0.0, 0.0, format.width.toDouble(), format.height.toDouble()))) }

        return room.contains(box.x + 0.5, box.y + 0.5, box.width - 1.0, box.height - 1.0)
    }

    @Test
    fun `an oversized cut-out of a built-in template in a banner keeps nine tenths of its size and stays inside its window's outline, and the plain shrink to the air does not`() {
        val oversized = ProductCut("cutout/oversized", 1000, 1000, 100, 50, 800, 900)
        val content = migasol.content(migasol.products[0], "en").copy(product = oversized, backdrop = "backdrop/hot-cake-mix")
        val found = mutableListOf<String>()
        var checked = 0
        var plain = 0

        for (template in builtInTemplates())
            for (format in banners) {
                if (template.layouts.getValue(aspectClassOf(format.width, format.height)).hero == null)
                    continue

                fun imagesOf(options: BuildOptions): List<Layer.Image>? =
                    (buildDocumentWith(template, format, content, migasol.tokens, exampleFonts, options) as? BuildResult.Built)?.document?.layers?.filterIsInstance<Layer.Image>()

                val before = imagesOf(BuildOptions(productAir = false)) ?: continue
                val after = imagesOf(BuildOptions()) ?: continue
                val was = before.firstOrNull { it.slot == "product" } ?: continue
                val now = after.firstOrNull { it.slot == "product" } ?: continue
                val backdrop = after.first { it.slot == "backdrop" }
                val nowBox = Box(now.x, now.y, now.width, now.height)
                val air = productAir(format.width.toDouble(), format.height.toDouble())
                val shrunk = keptInFrame(Box(was.x, was.y, was.width, was.height), format.width.toDouble(), format.height.toDouble(), air)

                checked++

                if (!backdrop.within(format, nowBox) || now.width < 0.9 * was.width - 1e-6 || now.height < 0.9 * was.height - 1e-6)
                    found += "${template.id} ${format.id}: ${was.width.toInt()}x${was.height.toInt()} at ${was.x},${was.y} became $nowBox"

                if (!backdrop.within(format, shrunk) || shrunk.width < 0.9 * was.width - 1e-6 || shrunk.height < 0.9 * was.height - 1e-6)
                    plain++
            }

        assertTrue(checked > 0 && plain > 0, "positive control: the plain shrink to the air leaves the window or draws a speck in some of the $checked builds ($plain)")
        assertEquals(emptyList(), found)
    }

    @Test
    fun `a product larger than the frame's room keeps its size and its place, nearer the edge than its air, and is never left outside the frame`() {
        val always = { _: Box -> true }
        val air = productAir(320.0, 50.0)

        // 48 px high at y 1 in a frame 50 high: keeping the air would cost 12.5 percent of its height, and no move keeps it: it stays, 1 px from each edge.
        val tall = Box(100.0, 1.0, 20.0, 48.0)
        val stayed = airedInFrame(tall, 320.0, 50.0, air, always)

        assertEquals(tall, stayed, "the product keeps its size and its place where the air would cost over a tenth")
        assertTrue(minOf(stayed.y, 50.0 - stayed.y - stayed.height) < air, "and stands nearer the edge than its air (${minOf(stayed.y, 50.0 - stayed.y - stayed.height)} px of $air)")

        // The same product cut by the frame's top edge is moved inside the frame, with no air, rather than left cut.
        val cut = airedInFrame(Box(100.0, -3.0, 20.0, 48.0), 320.0, 50.0, air, always)

        assertEquals(Box(100.0, 0.0, 20.0, 48.0), cut, "a product that fits the frame is never left cut by it")

        // Where the move would take it out of its window's outline it stays as it was; a product taller than the frame stays too, as no placement gives one.
        assertEquals(Box(100.0, -3.0, 20.0, 48.0), airedInFrame(Box(100.0, -3.0, 20.0, 48.0), 320.0, 50.0, air) { box -> box.y < 0.0 })
        assertEquals(Box(100.0, -4.0, 20.0, 58.0), airedInFrame(Box(100.0, -4.0, 20.0, 58.0), 320.0, 50.0, air, always))

        // Control: a product that costs under a tenth is still drawn to keep its air.
        assertEquals(42.0, airedInFrame(Box(100.0, 1.0, 20.0, 44.0), 320.0, 50.0, air, always).height, 1e-9)
    }
}
