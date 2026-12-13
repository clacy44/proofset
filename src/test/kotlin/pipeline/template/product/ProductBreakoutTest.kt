package io.github.clacy44.creative.pipeline.template.product

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.CLEARANCE
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.seam.EdgeSide
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.wordLineBoxes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroFindings
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measureHero
import kotlin.math.abs
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** How far the box lies outside [window], the most over its four sides; 0 or less when it is inside. */
private fun Box.outside(window: Box): Double =
    max(max(window.x - x, x + width - (window.x + window.width)), max(window.y - y, y + height - (window.y + window.height)))

/**
 * In a split of a loud style (bold, geometric) the product of a cut-out may stand across the seam's edge onto the ground, by at most 0.12 of the
 * short side, and never under or over a line of words. The picture rules read that product against the box it was let stand in, so they do not
 * call it cut, past its edge or too small; they still count what lies over the part that stands across.
 */
@Tag("slow")
class ProductBreakoutTest {
    private val brand = exampleBrands.first()

    /** One size of a case: its creative, the window of the picture, the product, the lines of words and the frame. */
    private class Placed(
        val format: Format,
        val document: CreativeDocument,
        val window: Box,
        val product: Box,
        val words: List<Box>,
        /** The boxes of every text, button, logo and badge, which the builder keeps the product clear of. */
        val others: List<Box>
    ) {

        val frame = Box(0.0, 0.0, format.width.toDouble(), format.height.toDouble())
        val short = minOf(format.width, format.height).toDouble()
        val overhang = product.outside(window)
        val crosses = overhang > 1.0

        /** The least overhang a crossing has: 0.04 of the short side, or 0.03 of the window's extent across the seam if that is more. */
        val least: Double
            get() {
                val sideways = max(window.x - product.x, product.x + product.width - (window.x + window.width)) >=
                    max(window.y - product.y, product.y + product.height - (window.y + window.height))

                return max(0.03 * (if (sideways) window.width else window.height), 0.04 * short)
            }

        /** The product's extent along the axis it crosses the seam on. */
        val extent: Double
            get() = if (max(window.x - product.x, product.x + product.width - (window.x + window.width)) >=
                max(window.y - product.y, product.y + product.height - (window.y + window.height))
            ) {
                product.width
            } else {
                product.height
            }
    }

    /** The cases already run: the stages are slow and the tests read the same builds. */
    private val cases = mutableMapOf<String, Pair<BreakoutRun, List<Placed>>>()

    private fun placed(file: String, style: Style): Pair<BreakoutRun, List<Placed>> = cases.getOrPut(file) { run(file, style) }

    private fun run(file: String, style: Style): Pair<BreakoutRun, List<Placed>> {
        val run = breakoutRun(file, style)
        val sizes = run.formats.map { format ->
            val document = run.build(format)
            val images = document.layers.filterIsInstance<Layer.Image>()
            val buttons = document.layers.filterIsInstance<Layer.Cta>().filter { it.visible }.map { layerBox(it) }

            Placed(
                format,
                document,
                layerBox(images.first { it.slot == "backdrop" }),
                layerBox(images.first { it.slot == "product" }),
                wordLineBoxes(document, brand.tokens, exampleFonts) + buttons,
                document.layers.filter { it is Layer.Text || it is Layer.Cta || it is Layer.Logo || it is Layer.Badge }.map { layerBox(it) }
            )
        }

        return run to sizes
    }

    private fun Box.meets(other: Box): Boolean = x < other.x + other.width && other.x < x + width && y < other.y + other.height && other.y < y + height

    private fun Box.inside(frame: Box): Boolean = x >= frame.x - 0.5 && y >= frame.y - 0.5 && x + width <= frame.x + frame.width + 0.5 && y + height <= frame.y + frame.height + 0.5

    /** The findings of the picture rules for the product of [size]'s creative, read from [document] as the final proof reads it. */
    private fun findingsOf(run: BreakoutRun, size: Placed, document: CreativeDocument): List<Kind> {
        val shape = aspectClassOf(size.format)
        val window = checkNotNull(heroWindowOf(document, shape, size.format.id, size.frame))
        val measure = measureHero(window, run.pictures.first(), window.crop, alone = true, lines = true)

        return heroFindings(measure).map { it.kind }
    }

    @Test
    fun `a loud cut-out crosses the seam by at most twelve percent of the short side, is never cut, and meets no line of words`() {
        for ((file, style) in breakoutReferences) {
            val (run, sizes) = placed(file, style)

            for (size in sizes) {
                val where = "$file ${size.format.id}"

                assertTrue(size.overhang <= 0.12 * size.short + 1.0, "$where: it crosses by ${size.overhang}")
                assertTrue(size.product.inside(size.frame), "$where: the frame cuts the product, which lies at ${size.product}")
                assertTrue(size.words.none { it.meets(size.product) }, "$where: the product meets a line of words")

                if (!size.crosses)
                    continue

                assertTrue(size.overhang >= size.least - 1.0, "$where: it crosses by only ${size.overhang}, the least is ${size.least}")
                assertTrue(size.overhang <= 0.10 * size.short + 1.0, "$where: it crosses by ${size.overhang}, past the largest step ${0.10 * size.short}")
                assertTrue(size.extent - size.overhang >= size.extent / 3 - 1.0, "$where: less than a third of the product stays inside the window")

                val reach = assertNotNull(size.document.origin?.productReach, "$where: a product that crosses records its reach")
                val kinds = findingsOf(run, size, size.document)
                assertEquals(emptyList(), kinds.filter { it in setOf(Kind.CUT, Kind.MARGIN, Kind.SIZE, Kind.COVER, Kind.LINE) }, "$where: the picture rules' findings, reach $reach")
            }
        }

        assertTrue(
            breakoutReferences.any { (file, style) -> placed(file, style).second.any { it.crosses } },
            "the product crosses the seam's edge at some size of some case: ${breakoutReferences.map { (file, style) -> file to placed(file, style).second.filter { it.crosses }.map { it.format.id } }}"
        )
    }

    @Test
    fun `positive control, without the recorded reach the same crossing is read as cut or past its edge`() {
        for ((file, style) in breakoutReferences) {
            val (run, sizes) = placed(file, style)

            for (size in sizes.filter { it.crosses }) {
                val bare = size.document.copy(origin = size.document.origin?.copy(productReach = null))
                val kinds = findingsOf(run, size, bare)

                assertTrue(Kind.CUT in kinds || Kind.MARGIN in kinds, "$file ${size.format.id}: without its reach the crossing is cut or past the edge, it reads $kinds")
            }
        }
    }

    @Test
    fun `positive control, a line of words laid over the part that stands across is counted as covering the product`() {
        for ((file, style) in breakoutReferences) {
            val (run, sizes) = placed(file, style)
            val size = sizes.firstOrNull { it.crosses } ?: continue
            val shape = aspectClassOf(size.format)
            val strip = overhangStrip(size)
            val words = size.document.layers.filterIsInstance<Layer.Text>().first().copy(x = strip.x, y = strip.y, width = strip.width, height = strip.height)
            val covered = size.document.copy(layers = size.document.layers + words)
            val bareCovered = covered.copy(origin = covered.origin?.copy(productReach = null))

            val measure = { document: CreativeDocument ->
                val window = checkNotNull(heroWindowOf(document, shape, size.format.id, size.frame))
                measureHero(window, run.pictures.first(), window.crop, alone = true).covered
            }

            assertTrue(measure(covered) > 0.0, "$file ${size.format.id}: words over the part that stands across cover the product")
            assertEquals(0.0, measure(bareCovered), 0.0, "$file ${size.format.id}: control, the same words over a part read as out of view cover nothing")
            assertNull(bareCovered.origin?.productReach)
        }
    }

    /** The part of the product that lies past the window's edge, on the side where it lies furthest past. */
    private fun overhangStrip(size: Placed): Box {
        val window = size.window
        val product = size.product
        val past = mapOf(
            "left" to window.x - product.x,
            "right" to product.x + product.width - (window.x + window.width),
            "top" to window.y - product.y,
            "bottom" to product.y + product.height - (window.y + window.height)
        )
        val (side, amount) = past.maxBy { it.value }

        return when (side) {
            "left" -> Box(product.x, product.y, amount, product.height)
            "right" -> Box(window.x + window.width, product.y, amount, product.height)
            "top" -> Box(product.x, product.y, product.width, amount)
            else -> Box(product.x, window.y + window.height, product.width, amount)
        }
    }

    @Test
    fun `a recorded reach beyond the window grown by twelve percent of the short side is cut down to it, and one inside it is kept`() {
        val (_, sizes) = placed("ref-5-red", Style.GEOMETRIC)

        for (size in sizes.filter { it.crosses }) {
            val shape = aspectClassOf(size.format)
            val grow = 0.12 * size.short
            val limit = Box(size.window.x - grow, size.window.y - grow, size.window.width + 2 * grow, size.window.height + 2 * grow).meet(size.frame)
            val kept = checkNotNull(heroWindowOf(size.document, shape, size.format.id, size.frame)?.reach)
            val widened = size.document.copy(origin = size.document.origin?.copy(productReach = size.frame))
            val honored = checkNotNull(heroWindowOf(widened, shape, size.format.id, size.frame)?.reach)
            val where = "red ${size.format.id}"

            assertEquals(checkNotNull(size.document.origin?.productReach), kept, "$where: control, a reach inside the bound is kept whole")
            assertEquals(limit, honored, "$where: a reach beyond the bound is cut down to the window grown, on the artboard")
        }

        assertTrue(
            sizes.filter { it.crosses }.any { size ->
                val grow = 0.12 * size.short

                Box(size.window.x - grow, size.window.y - grow, size.window.width + 2 * grow, size.window.height + 2 * grow).meet(size.frame) != size.frame
            },
            "control: at some size the bound is tighter than the artboard, so the cut is a cut"
        )
    }

    @Test
    fun `the bold reference crosses the seam at one size at least, and each crossing is at least the least and at most the cap`() {
        val sizes = placed("ref-3-flash", Style.BOLD).second
        val crossing = sizes.filter { it.crosses }

        assertTrue(crossing.isNotEmpty(), "ref-3-flash: no size crosses; overhangs: ${sizes.map { it.format.id to it.overhang }}")

        for (size in crossing) {
            assertTrue(size.overhang >= size.least - 1.0, "flash ${size.format.id}: it crosses by only ${size.overhang}, the least is ${size.least}")
            assertTrue(size.overhang <= 0.12 * size.short + 1.0, "flash ${size.format.id}: it crosses by ${size.overhang}, the cap is ${0.12 * size.short}")
        }
    }

    @Test
    fun `a near-miss is slid across the seam to the least overhang, and kept plain where a line of words stands in the way or the reach ends`() {
        val window = Box(600.0, 0.0, 400.0, 800.0)
        val reach = Box(480.0, 0.0, 520.0, 800.0)
        val product = Box(598.0, 100.0, 200.0, 600.0)
        val least = max(0.03 * 400.0, 0.04 * 800.0)

        val slid = assertNotNull(slideAcross(product, window, listOf(EdgeSide.LEFT), reach, 800.0) { true }, "nothing in the way: the near-miss is slid")
        assertTrue(window.x - slid.x >= least, "it stands across by at least the least $least: ${window.x - slid.x}")
        assertTrue(window.x - slid.x <= least + 1.0, "it is slid no further than needed: ${window.x - slid.x}")
        assertEquals(product.y, slid.y, "it is slid along the axis that crosses the edge only")

        val words = Box(540.0, 50.0, 50.0, 200.0)
        assertNull(slideAcross(product, window, listOf(EdgeSide.LEFT), reach, 800.0) { !it.meets(words) }, "a line of words in the way keeps the plain placement")
        assertNull(slideAcross(product, window, listOf(EdgeSide.LEFT), Box(590.0, 0.0, 410.0, 800.0), 800.0) { true }, "the reach is too narrow: the plain placement")

        val clear = Box(700.0, 100.0, 200.0, 600.0)
        assertEquals(clear, slideAcross(clear, window, listOf(EdgeSide.LEFT), reach, 800.0) { false }, "control: a product clear of the edge is not moved")
        val across = Box(540.0, 100.0, 200.0, 600.0)
        assertEquals(across, slideAcross(across, window, listOf(EdgeSide.LEFT), reach, 800.0) { false }, "control: a product that stands across by the least is not moved")
    }

    @Test
    fun `a calm style keeps its product inside its window at every size and records no reach`() {
        val calm = breakoutRun("ref-5-red", Style.EDITORIAL)

        assertTrue(!calm.accepted.template.productBreaksOut, "the calm template does not break out")

        for (format in calm.formats) {
            val document = calm.build(format)
            val images = document.layers.filterIsInstance<Layer.Image>()
            val outside = layerBox(images.first { it.slot == "product" }).outside(layerBox(images.first { it.slot == "backdrop" }))

            assertTrue(outside <= 1.0, "calm ${format.id}: the product lies ${outside} px outside its window")
            assertNull(document.origin?.productReach, "calm ${format.id}: no reach")
        }
    }

    @Test
    fun `a single photograph has no product layer and records no reach, in the template of a loud style`() {
        val loud = placed("ref-5-red", Style.GEOMETRIC).first
        val photograph = brand.content(brand.products.first(), "en")

        assertTrue(loud.accepted.template.productBreaksOut, "control: the template breaks out")

        for (format in loud.formats) {
            val document = assertIs<BuildResult.Built>(buildDocument(loud.accepted.template, format, photograph, brand.tokens, exampleFonts), format.id).document

            assertTrue(document.layers.filterIsInstance<Layer.Image>().none { it.slot == "product" }, "${format.id}: no product layer")
            assertNull(document.origin?.productReach, "${format.id}: no reach")
        }
    }

    @Test
    fun `at the story the product stays where the plain build puts it and records no reach`() {
        for ((file, style) in breakoutReferences) {
            val (run, sizes) = placed(file, style)
            val story = sizes.first { it.format.id == "story" }
            val plain = run.build(story.format, run.accepted.template.planReading())
            val plainProduct = layerBox(plain.layers.filterIsInstance<Layer.Image>().first { it.slot == "product" })

            assertTrue(run.accepted.template.productBreaksOut, "$file: control, the template breaks out")
            assertNull(story.document.origin?.productReach, "$file: no reach at the story")
            assertEquals(plainProduct, story.product, "$file: the product at the story is the plain one")
            assertTrue(story.product.inside(story.frame), "$file: the story's product is inside the frame")
        }
    }

    @Test
    fun `the banners of a made design keep the plain placement and record no reach`() {
        for ((file, style) in breakoutReferences) {
            val run = placed(file, style).first
            val plan = run.accepted.plan
            val made = plan.copy(layouts = plan.layouts.copy(wide = null, strip = null))
            val template = assertIs<PlanResult.Ok<Template>>(compilePlan(made, "banners-$file"), file).value
            val banners = run.formats.filter { aspectClassOf(it) == AspectClass.WIDE || aspectClassOf(it) == AspectClass.STRIP }

            assertTrue(template.productBreaksOut, "$file: control, the template breaks out")
            assertTrue(banners.isNotEmpty(), "$file: there are wide and strip sizes")

            for (format in banners) {
                assertNotNull(template.layouts[aspectClassOf(format)]?.bannerPicture, "$file ${format.id}: control, the banner is a made design")

                val document = run.build(format, template)

                assertNull(document.origin?.productReach, "$file ${format.id}: no reach in a banner")
            }
        }
    }

    @Test
    fun `the red portrait's product stands across by as much as is free, and every larger step is stopped by the words, the reach or the third that must stay inside`() {
        val size = placed("ref-5-red", Style.GEOMETRIC).second.first { it.format.id == "social-portrait" }
        val steps = listOf(0.10, 0.08, 0.06, 0.04).map { it * size.short }
        val clearance = CLEARANCE * size.short
        val blockers = (size.words + size.others).map { Box(it.x - clearance, it.y - clearance, it.width + 2 * clearance, it.height + 2 * clearance) }

        assertTrue(size.crosses && size.overhang >= steps.last() - 1.0, "the portrait crosses by ${size.overhang}, the least step is ${steps.last()}")

        for (larger in steps.filter { it > size.overhang + 1.0 }) {
            val moved = size.product.copy(y = size.product.y + (larger - size.overhang))
            val reachBottom = size.window.y + size.window.height + 0.12 * size.short
            val stopped = blockers.any { it.meets(moved) } || moved.y + moved.height > reachBottom || size.product.height - larger < size.product.height / 3

            assertTrue(stopped, "the larger step $larger was free, yet the product crosses by only ${size.overhang}")
        }
    }

    @Test
    fun `a product that stands across goes on to the largest step that is free, and a line of words at seven percent of the short side holds it to six or four`() {
        val window = Box(0.0, 0.0, 1000.0, 700.0)
        val reach = Box(0.0, 0.0, 1000.0, 820.0)
        val product = Box(300.0, 100.0, 300.0, 640.0)
        val short = 1000.0
        val sides = listOf(EdgeSide.BOTTOM)
        fun over(box: Box): Double = box.y + box.height - (window.y + window.height)

        assertEquals(100.0, over(standFurtherAcross(product, window, sides, reach, short) { true }), 1e-6, "nothing in the way: the largest step, 0.10")

        val words = Box(250.0, 700.0 + 70.0, 400.0, 40.0)
        val held = standFurtherAcross(product, window, sides, reach, short) { !it.meets(words) }
        assertEquals(60.0, over(held), 1e-6, "a line of words at 0.07 stops the steps 0.10 and 0.08: it takes 0.06")

        val near = Box(250.0, 700.0 + 50.0, 400.0, 40.0)
        assertEquals(40.0, over(standFurtherAcross(product, window, sides, reach, short) { !it.meets(near) }), 1e-6, "words at 0.05 leave only 0.04")

        val tight = Box(0.0, 0.0, 1000.0, 770.0)
        assertEquals(60.0, over(standFurtherAcross(product, window, sides, tight, short) { true }), 1e-6, "a reach that ends at 0.07 holds it to 0.06")

        val inside = product.copy(y = 20.0)
        assertEquals(inside, standFurtherAcross(inside, window, sides, reach, short) { true }, "control: a product that does not cross is not moved")

        val small = Box(300.0, 600.0, 300.0, 120.0)
        assertEquals(80.0, over(standFurtherAcross(small, window, sides, reach, short) { true }), 1e-6, "a third of a small product must stay inside: 0.10 leaves too little, 0.08 leaves a third")
    }

    private fun Box.meet(other: Box): Box {
        val x0 = max(x, other.x)
        val y0 = max(y, other.y)

        return Box(x0, y0, minOf(x + width, other.x + other.width) - x0, minOf(y + height, other.y + other.height) - y0)
    }
}
