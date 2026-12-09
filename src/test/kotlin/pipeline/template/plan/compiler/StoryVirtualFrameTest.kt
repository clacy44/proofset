package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.layout.virtualFormatOf
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.systemPlan
import io.github.clacy44.creative.pipeline.template.plan.systemPlanIds
import io.github.clacy44.creative.pipeline.template.splitExamples
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The story is built for its virtual frame (StoryFrame.kt): the real 1080 by 1920 frame with only the covered top band
 * (333.6 px) and bottom band (448.8 px) cut off, a 1080 by 1138 size of the square class, laid out as the engine lays
 * out any square size, then moved down by the top band, with what touched the virtual top or bottom carried out to the
 * real edge. A plan's template takes it; a built-in family template keeps its own story build.
 */
class StoryVirtualFrameTest {
    private val story: Format = builtInFormats().first { it.id == "story" }
    private val virtual: Format = checkNotNull(virtualFormatOf(story))
    private val top = checkNotNull(story.safeArea).top
    private val bottom = checkNotNull(story.safeArea).bottom
    private val side = checkNotNull(story.safeArea).left
    private val tolerance = 1.0

    private val plans: Map<String, LayoutPlan> = buildMap {
        for (word in listOf("arch", "orbit", "diagonal", "fullbleed"))
            put("built-in $word", checkNotNull(builtInPlan(word)))

        for (file in listOf("arch", "orbit", "diagonal", "fullbleed"))
            put("worked $file", readPlan("src/main/resources/layouts/worked/$file.json"))

        for (file in listOf("live1-1-arch", "live1-2-red-geometric", "live1-3-orbit", "live2-1-orbit", "live2-2-arch", "live2-3-diagonal-flash-script"))
            put("model $file", readPlan("src/test/resources/layout-fill-plans/$file.json"))

        for (id in systemPlanIds)
            put("system $id", checkNotNull(systemPlan(id)))

        for (file in listOf("decor-outlines-and-concentric-arcs-on-a-cream-page", "decor-diagonal-bands-corners-and-triangle", "decor-framed-print-with-offset-shadow-and-bands", "good-edge-to-edge", "decor-fade-under-words-over-a-tinted-photograph"))
            put(file, readPlan("src/test/resources/layout-plans/$file.json"))
    }

    /** Every plan, brand and language built at the story and at the virtual size. */
    private fun builds(): List<Triple<String, CreativeDocument, CreativeDocument>> = buildList {
        for ((name, plan) in plans)
            for (brand in exampleBrands)
                for ((locale, copy) in proofCampaignOf(brand).copy) {
                    val template = compiled(plan)
                    val real = assertIs<BuildResult.Built>(
                        buildDocument(template, story, copy, brand.tokens, exampleFonts),
                        "$name ${brand.id} $locale story"
                    ).document
                    val own = assertIs<BuildResult.Built>(
                        buildDocument(template, virtual, copy, brand.tokens, exampleFonts),
                        "$name ${brand.id} $locale virtual"
                    ).document
                    add(Triple("$name ${brand.id} $locale", real, own))
                }
    }

    @Test
    fun `the virtual frame of the story is 1080 by 1138, a square size with no safe area of its own, and the story takes the layout of the square class`() {
        assertEquals(1080, virtual.width)
        assertEquals(1138, virtual.height)
        assertEquals(null, virtual.safeArea)
        assertEquals(AspectClass.SQUARE, layoutClassOf(story))
        assertEquals(AspectClass.TALL, layoutClassOf(builtInFormats().first { it.id == "half-page" }))

        for (format in builtInFormats().filter { it.safeArea == null })
            assertEquals(aspectClassOf(format), layoutClassOf(format), format.id)

        assertEquals(
            setOf("social-square", "medium-rectangle", "large-rectangle", "story"),
            builtInFormats().filter { layoutClassOf(it) == AspectClass.SQUARE }.map { it.id }.toSet()
        )
        assertEquals(
            listOf("half-page"),
            builtInFormats().filter { layoutClassOf(it) == AspectClass.TALL }.map { it.id }
        )
    }

    @Test
    fun `every word, button, badge and logo lies in the story's safe rectangle`() {
        var checked = 0

        for ((name, real, _) in builds())
            for (layer in real.layers) {
                if (layer !is Layer.Text && layer !is Layer.Cta && layer !is Layer.Badge && layer !is Layer.Logo)
                    continue

                checked++
                assertTrue(
                    layer.x >= side - tolerance && layer.x + layer.width <= 1080 - side + tolerance,
                    "$name ${layer.id} x ${layer.x} w ${layer.width}"
                )
                assertTrue(
                    layer.y >= top - tolerance && layer.y + layer.height <= 1920 - bottom + tolerance,
                    "$name ${layer.id} y ${layer.y} h ${layer.height}"
                )
            }

        assertTrue(checked > 200, "positive control: $checked layers checked")
    }

    @Test
    fun `a layer that does not bleed is the 1080 by 1138 build moved down by the top band, and one that bleeds reaches the real edge it touched`() {
        var moved = 0
        var bled = 0

        for ((name, real, own) in builds()) {
            assertEquals(1920, real.artboard.height)
            assertEquals(top, real.artboard.safeArea.top, name)
            assertEquals(bottom, real.artboard.safeArea.bottom, name)
            val byId = real.layers.associateBy { it.id }

            for (v in own.layers) {
                if (v.id == "background") {
                    val ground = assertIs<Layer.Shape>(byId.getValue("background"))
                    assertEquals(0.0, ground.y, 1e-9, name)
                    assertEquals(1920.0, ground.height, 1e-9, name)
                    continue
                }

                val r = assertNotNull(byId[v.id], "$name ${v.id} is in the story build")
                assertEquals(v.x, r.x, 1e-9, "$name ${v.id}")
                assertEquals(v.width, r.width, 1e-9, "$name ${v.id}")
                val onTop = v.y <= 0.5
                val onBottom = v.y + v.height >= virtual.height - 0.5
                val grew = abs(r.height - v.height) > 1e-9

                if (!grew) {
                    assertEquals(v.y + top, r.y, 1e-9, "$name ${v.id} is moved down")
                    moved++
                } else {
                    bled++
                    assertTrue(onTop || onBottom, "$name ${v.id} grew without touching the virtual top or bottom")
                    assertTrue(r is Layer.Shape, "$name ${v.id} only a rectangle bleeds")

                    if (onTop)
                        assertEquals(0.0, r.y, 1e-9, "$name ${v.id} reaches the top")

                    if (onBottom)
                        assertEquals(1920.0, r.y + r.height, 1e-9, "$name ${v.id} reaches the bottom")
                }

                if (v is Layer.Shape && v.shape != ShapeKind.RECT && v.shape != ShapeKind.POLYGON)
                    assertFalse(grew, "$name ${v.id} an ellipse, ring or arch does not bleed")

                if (v is Layer.Image)
                    assertFalse(grew, "$name ${v.id} a picture is only moved: a window that grows would take a taller crop of its photograph and cut the product")
            }

            // What a polygon's edge on the virtual boundary adds is a rectangle spanning it, out to the real edge.
            for (extra in real.layers.filter { it.id.endsWith("-bleed-top") || it.id.endsWith("-bleed-bottom") }) {
                val rect = assertIs<Layer.Shape>(extra)
                assertEquals(ShapeKind.RECT, rect.shape, name)
                assertTrue(rect.y == 0.0 || rect.y + rect.height == 1920.0, "$name ${rect.id} reaches the real edge")
                bled++
            }
        }

        assertTrue(moved > 500 && bled > 20, "positive control: $moved moved, $bled bled")
    }

    /**
     * Every plan, split example (a product cut out over its own backdrop) and language built at the story and at the
     * virtual size.
     */
    private fun splitBuilds(): List<Triple<String, CreativeDocument, CreativeDocument>> = buildList {
        for ((name, plan) in plans)
            for (example in splitExamples)
                for (locale in proofCampaignOf(example.brand).copy.keys) {
                    val template = compiled(plan)
                    val content = example.content(locale)
                    val real = assertIs<BuildResult.Built>(
                        buildDocument(template, story, content, example.brand.tokens, exampleFonts),
                        "$name ${example.brand.id}/${example.product.id} $locale story"
                    ).document
                    val own = assertIs<BuildResult.Built>(
                        buildDocument(template, virtual, content, example.brand.tokens, exampleFonts),
                        "$name ${example.brand.id}/${example.product.id} $locale virtual"
                    ).document
                    add(Triple("$name ${example.brand.id}/${example.product.id} $locale", real, own))
                }
    }

    @Test
    fun `the backdrop of split content reaches the real edge it touched unless it has a mask, and the product keeps the virtual build's box moved down by the top band`() {
        var bledTop = 0
        var bledBottom = 0
        var maskedKept = 0
        var products = 0

        for ((name, real, own) in splitBuilds()) {
            val backdrop = own.layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "backdrop" }
            val product = own.layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "product" }

            if (backdrop == null || product == null)
                continue

            val r = real.layers.filterIsInstance<Layer.Image>().first { it.slot == "backdrop" }
            val p = real.layers.filterIsInstance<Layer.Image>().first { it.slot == "product" }
            assertEquals(product.x, p.x, 1e-9, "$name product x")
            assertEquals(product.y + top, p.y, 1e-9, "$name product y is the virtual one moved down")
            assertEquals(product.width, p.width, 1e-9, "$name product width")
            assertEquals(product.height, p.height, 1e-9, "$name product height")
            products++

            // The product stays on its backdrop: what the virtual build set inside the backdrop's window is inside the
            // window that was carried out.
            if (product.y >= backdrop.y - 1e-9 && product.y + product.height <= backdrop.y + backdrop.height + 1e-9)
                assertTrue(p.y >= r.y - 1e-9 && p.y + p.height <= r.y + r.height + 1e-9, "$name the product lies inside its backdrop")

            assertEquals(backdrop.tone, r.tone, "$name the backdrop keeps its tone")
            assertEquals(backdrop.crop, r.crop, "$name the backdrop keeps its crop settings (the cover is worked out for the window it has)")
            assertEquals(backdrop.x, r.x, 1e-9, name)
            assertEquals(backdrop.width, r.width, 1e-9, name)
            val onTop = backdrop.y <= 0.5
            val onBottom = backdrop.y + backdrop.height >= virtual.height - 0.5

            if (backdrop.mask != null) {
                assertEquals(backdrop.height, r.height, 1e-9, "$name a masked backdrop does not bleed")
                assertEquals(backdrop.y + top, r.y, 1e-9, "$name a masked backdrop is moved")
                maskedKept++
                continue
            }

            if (onTop) { assertEquals(0.0, r.y, 1e-9, "$name the backdrop reaches the top"); bledTop++ } else assertEquals(backdrop.y + top, r.y, 1e-9, "$name the backdrop is moved")

            if (onBottom) { assertEquals(1920.0, r.y + r.height, 1e-9, "$name the backdrop reaches the bottom"); bledBottom++ } else assertEquals(backdrop.y + backdrop.height + top, r.y + r.height, 1e-9, "$name the backdrop ends where it did")
        }

        assertTrue(products > 100, "positive control: $products split builds")
        assertTrue(
            bledTop > 0 && bledBottom > 0 && maskedKept > 0,
            "positive control: bled top $bledTop, bled bottom $bledBottom, masked and kept $maskedKept"
        )
    }

    @Test
    fun `a fade that ends on the virtual top or bottom runs on to the real edge in its end color`() {
        // The square layout of the fade plan with its band replaced by a fade from the bottom in the lower right and a
        // fade from the top in the upper middle, each on a free part of the artboard and running to its edge.
        val faded = readPlan("src/test/resources/layout-plans/decor-fade-under-words-over-a-tinted-photograph.json").withShape(AspectClass.SQUARE) { layout ->
            layout.copy(panels = layout.panels.take(2) + listOf(Panel(PanelShape.FADE_FROM_BOTTOM, Area(5, 8, 7, 4), Role.PRIMARY, 100, true), Panel(PanelShape.FADE_FROM_TOP, Area(5, 0, 5, 3), Role.ACCENT, 100, true)))
        }
        var tails = 0
        val both = buildList {
            for (brand in exampleBrands)
                for ((locale, copy) in proofCampaignOf(brand).copy) {
                    val template = compiled(faded)
                    val real = assertIs<BuildResult.Built>(buildDocument(template, story, copy, brand.tokens, exampleFonts)).document
                    val own = assertIs<BuildResult.Built>(buildDocument(template, virtual, copy, brand.tokens, exampleFonts)).document
                    add(Triple("faded ${brand.id} $locale", real, own))
                }
        }

        for ((name, real, own) in both)
            for (v in own.layers.filterIsInstance<Layer.Shape>()) {
                val fill = v.fill as? Fill.Linear ?: continue

                if (v.shape != ShapeKind.RECT || v.stroke != null || (abs(fill.angle - 90.0) >= 1.0 && abs(fill.angle - 270.0) >= 1.0))
                    continue

                val moved = real.layers.first { it.id == v.id }
                assertEquals(v.y + top, moved.y, 1e-9, "$name ${v.id} the fade itself is only moved")
                assertEquals(v.height, moved.height, 1e-9, name)
                val stops = fill.stops.sortedBy { it.offset }
                val down = abs(fill.angle - 90.0) < 1.0

                if (v.y <= 0.5) {
                    val stop = if (down) stops.first() else stops.last()
                    val tail = real.layers.firstOrNull { it.id == v.id + "-bleed-top" }

                    if (stop.opacity > 0.0) {
                        val t = assertIs<Layer.Shape>(assertNotNull(tail, "$name ${v.id} has a tail at the top"))
                        assertEquals(0.0, t.y, 1e-9)
                        assertEquals(moved.y, t.y + t.height, 1e-9)
                        assertEquals(Fill.Solid(stop.color), t.fill)
                        tails++
                    }
                }

                if (v.y + v.height >= virtual.height - 0.5) {
                    val stop = if (down) stops.last() else stops.first()
                    val tail = real.layers.firstOrNull { it.id == v.id + "-bleed-bottom" }

                    if (stop.opacity > 0.0) {
                        val t = assertIs<Layer.Shape>(assertNotNull(tail, "$name ${v.id} has a tail at the bottom"))
                        assertEquals(moved.y + moved.height, t.y, 1e-9)
                        assertEquals(1920.0, t.y + t.height, 1e-9)
                        assertEquals(Fill.Solid(stop.color), t.fill)
                        tails++
                    }
                }
            }

        assertTrue(tails >= 4, "positive control: $tails fade tails (a top and a bottom one in each of the two brands, at least)")
    }

    @Test
    fun `a circle keeps its width equal to its height at the story`() {
        var circles = 0

        for ((name, real, own) in builds())
            for (v in own.layers.filterIsInstance<Layer.Shape>().filter { it.shape == ShapeKind.ELLIPSE && abs(it.width - it.height) < 0.5 }) {
                val r = assertIs<Layer.Shape>(real.layers.first { it.id == v.id }, name)
                assertEquals(r.width, r.height, 0.5, "$name ${v.id}")
                circles++
            }

        assertTrue(circles > 10, "positive control: $circles circles")
    }

    @Test
    fun `a built-in family template takes no virtual frame, so its story build is the one it always had`() {
        for (family in listOf("arch", "orbit", "diagonal", "fullbleed")) {
            val template: Template = checkNotNull(builtInTemplate(family))
            assertFalse(template.virtualFrame, family)

            for (brand in exampleBrands) {
                val built = assertIs<BuildResult.Built>(
                    buildDocument(
                        template,
                        story,
                        proofCampaignOf(brand).copy.getValue("en"),
                        brand.tokens,
                        exampleFonts
                    ),
                    family
                ).document
                assertEquals(story.height, built.artboard.height, family)
                assertTrue(built.layers.none { it.id.contains("-bleed") }, family)
            }
        }

        assertTrue(compiled(checkNotNull(builtInPlan("arch"))).virtualFrame, "a compiled plan takes it")
    }
}
