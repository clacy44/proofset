package io.github.clacy44.creative.pipeline.template.plan.proof

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Crop
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.Point
import io.github.clacy44.creative.pipeline.document.ShapeKind
import io.github.clacy44.creative.pipeline.document.Stroke
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.doc
import io.github.clacy44.creative.pipeline.render.imageLayer
import io.github.clacy44.creative.pipeline.render.shapeLayer
import io.github.clacy44.creative.pipeline.render.solid
import io.github.clacy44.creative.pipeline.template.Built
import io.github.clacy44.creative.pipeline.template.ExampleBrand
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.buildDocument
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.Area
import io.github.clacy44.creative.pipeline.template.plan.CutMeasure
import io.github.clacy44.creative.pipeline.template.plan.HeroWindow
import io.github.clacy44.creative.pipeline.template.plan.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.PICTURE_MIN_ON_ARTBOARD
import io.github.clacy44.creative.pipeline.template.plan.PICTURE_MIN_STUB_AREA
import io.github.clacy44.creative.pipeline.template.plan.Panel
import io.github.clacy44.creative.pipeline.template.plan.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.Region
import io.github.clacy44.creative.pipeline.template.plan.Role
import io.github.clacy44.creative.pipeline.template.plan.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.brand
import io.github.clacy44.creative.pipeline.template.plan.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.cutFindings
import io.github.clacy44.creative.pipeline.template.plan.cutMeasures
import io.github.clacy44.creative.pipeline.template.plan.heroWindowsOf
import io.github.clacy44.creative.pipeline.template.plan.isMark
import io.github.clacy44.creative.pipeline.template.plan.isMarkSlot
import io.github.clacy44.creative.pipeline.template.plan.measurePictureRules
import io.github.clacy44.creative.pipeline.template.plan.percent
import io.github.clacy44.creative.pipeline.template.plan.planShapes
import io.github.clacy44.creative.pipeline.template.plan.regionMap
import io.github.clacy44.creative.pipeline.template.plan.rules.DesignOnFile
import io.github.clacy44.creative.pipeline.template.plan.rules.PictureRule
import io.github.clacy44.creative.pipeline.template.plan.rules.designsOnFile
import io.github.clacy44.creative.pipeline.template.plan.rules.designsRefusedFor
import io.github.clacy44.creative.pipeline.template.plan.rules.fittedFor
import io.github.clacy44.creative.pipeline.template.plan.rules.inShape
import io.github.clacy44.creative.pipeline.template.plan.rules.liveRunPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.refusedBy
import io.github.clacy44.creative.pipeline.template.plan.rules.rulePictures
import io.github.clacy44.creative.pipeline.template.plan.rules.ruleSentences
import io.github.clacy44.creative.pipeline.template.plan.slantPoints
import io.github.clacy44.creative.pipeline.template.plan.sliverFindings
import io.github.clacy44.creative.pipeline.template.plan.sliverMeasures
import io.github.clacy44.creative.pipeline.template.plan.word
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

private const val CUT_PHRASE = " of it is on the artboard; "

private const val NEEDLE_PLAN = "live-run-needle-and-cut-band"

/**
 * The recorded answer that was refused for its diagonal panels and carries the same needle: it is on file because it
 * was refused, and the thin leftover rule must refuse it.
 */
private const val NEEDLE_ANSWER = "src/test/resources/layout-live-batch/live-batch-diagonal-panels-over-the-product-in-five-shapes.json"

/**
 * The rules about leftover pieces. The cut shape (R6c): a filled decoration with straight sides, mostly off the
 * artboard, is a stub; a round one cut by the edge is
 * a device. The thin leftover (R6a): a strip of the background or of the photograph that is under 4.5 percent of the short side thick and at least two cells long is refused;
 * a panel's own thin shape, and a thin speck under two cells long, are not.
 */
@Tag("slow")
class PlanSliverRuleTest {
    private fun cutSentences(template: Template): List<String> = ruleSentences(template).filter { CUT_PHRASE in it }

    /**
     * The sentences of the thin leftover rule for [template] in every size and for [brand] (the picture rules cap their
     * sentences at eight, which a scan must not).
     */
    private fun sliverSentences(template: Template, brand: ExampleBrand = migasol): List<String> =
        sliverFindings(
            measurePictureRules(
                template,
                builtInFormats(),
                proofCampaignOf(brand).copy.getValue("en"),
                brand.tokens,
                exampleFonts,
                rulePictures()
            ).slivers
        ).map { it.sentence }

    /**
     * The example plan with its square shape's panels set to [panels]; the plan's picture is the right half, and the
     * words and badge lie in the left.
     */
    private fun square(panels: List<Panel>): Template = compiled(
        basePlan.withShape(AspectClass.SQUARE) { it.copy(panels = panels) }
    )

    /**
     * The same, in the skyscraper shape, whose bands need the fewest rows (3 for 18 columns, 9 in the square), so that
     * one 18 columns wide fits above its words.
     */
    private fun skyscraper(panels: List<Panel>): Template = compiled(
        basePlan.withShape(AspectClass.SKYSCRAPER) { it.copy(panels = panels) }
    )

    private fun panel(shape: PanelShape, area: Area) = Panel(shape, area, Role.ACCENT, 100, false)

    @Test
    fun `the band of the live run that lies half off the artboard is refused in tall with the share that is on it, and no other shape of that plan is`() {
        val sentences = cutSentences(compiled(liveRunPlan(NEEDLE_PLAN)))
        println("MEASURED live run needle and cut band: $sentences")
        assertEquals(
            listOf("tall panel 1 (Half-page 300x600): only 50% of it is on the artboard; keep an angular shape inside the artboard or remove it"),
            sentences
        )
    }

    @Test
    fun `square and landscape of that plan, whose panels lie on the artboard, and its skyscraper and portrait are not refused for a cut shape`() {
        val template = compiled(liveRunPlan(NEEDLE_PLAN))
        val measured = measurePictureRules(
            template,
            builtInFormats(),
            proofCampaignOf(migasol).copy.getValue("en"),
            migasol.tokens,
            exampleFonts,
            rulePictures()
        )
        for (shape in listOf(AspectClass.SKYSCRAPER, AspectClass.PORTRAIT, AspectClass.SQUARE, AspectClass.LANDSCAPE)) {
            val shares = measured.cuts.filter { it.shape == shape }.map { it.name to percent(it.share) }
            assertTrue(shares.isNotEmpty() && shares.all { it.second == 100 }, "$shape: $shares")
        }
        assertEquals(
            listOf("panel 1" to 50),
            measured.cuts
                .filter { it.shape == AspectClass.TALL && it.share < 1.0 }
                .map { it.name to percent(it.share) }
                .distinct()
        )
    }

    @Test
    fun `a rect half off the artboard is not refused with the cut sentence, and neither is one with three quarters of it on the artboard`() {
        assertEquals(
            emptyList(),
            cutSentences(square(listOf(panel(PanelShape.RECT, Area(10, 0, 4, 3))))),
            "what the edge leaves of an upright rect is a rect"
        )
        assertEquals(
            emptyList(),
            cutSentences(square(listOf(panel(PanelShape.RECT, Area(9, 0, 4, 3))))),
            "3 of 4 columns is the share the rule allows"
        )
    }

    @Test
    fun `a band that runs off a corner of the artboard, or crosses it from edge to edge, is a device and not a stub`() {
        assertEquals(
            emptyList(),
            cutSentences(square(listOf(panel(PanelShape.BAND_UP, Area(-1, -1, 6, 3))))),
            "off the left and top edges: a ribbon across a corner"
        )
        assertEquals(
            emptyList(),
            cutSentences(skyscraper(listOf(panel(PanelShape.BAND_UP, Area(-3, 0, 18, 3))))),
            "off the left and right edges: a band across the artboard, 0.667 of it on"
        )
        assertEquals(
            emptyList(),
            cutSentences(square(listOf(panel(PanelShape.RECT, Area(-6, 0, 24, 3))))),
            "off the left and right edges: a rect across the artboard, 0.5 of it on"
        )
    }

    @Test
    fun `a band that runs off one edge only and leaves half of itself on the artboard is refused, and a rect that does the same is not`() {
        assertEquals(
            listOf("square panel 1 (Square social 1080x1080): only 50% of it is on the artboard; keep an angular shape inside the artboard or remove it"),
            cutSentences(square(listOf(panel(PanelShape.BAND_UP, Area(-2, 0, 4, 3)))))
        )
        assertEquals(
            emptyList(),
            cutSentences(square(listOf(panel(PanelShape.RECT, Area(6, 10, 4, 4))))),
            "half off the bottom edge: still a rect"
        )
    }

    @Test
    fun `the stub of a shape is the one with the least on the artboard whatever the rounding, and a shape that is not a stub never takes its place`() {
        val first = CutMeasure(AspectClass.TALL, "Vertical story 1080x1920", "panel 1", 0.752, 1, true)
        val second = CutMeasure(AspectClass.TALL, "Half-page 300x600", "panel 1", 0.748, 1, true)
        val sentences = cutFindings(listOf(first, second)).map { it.sentence }
        assertEquals(
            1,
            sentences.size,
            "0.752 and 0.748 both round to 75%, and only the second is under the limit: $sentences"
        )
        assertTrue(second.where in sentences.single() && "only 74%" in sentences.single(), sentences.single())
        val crossing = CutMeasure(AspectClass.TALL, "Vertical story 1080x1920", "panel 2", 0.2, 2, true)
        val unseen = CutMeasure(AspectClass.TALL, "Vertical story 1080x1920", "panel 3", 0.0, 1, false)
        val among = cutFindings(listOf(crossing, unseen, first, second)).map { it.sentence }
        assertTrue(
            among.size == 1 && second.where in among.single(),
            "a shape off two edges, and one that draws nothing, are not stubs: $among"
        )
    }

    @Test
    fun `a circle, an ellipse and an arch half off the artboard are not refused, as round shapes cut by the edge are a device`() {
        for (shape in listOf(PanelShape.CIRCLE, PanelShape.ELLIPSE, PanelShape.ARCH)) {
            assertEquals(emptyList(), cutSentences(square(listOf(panel(shape, Area(10, 0, 4, 4))))), shape.word)
        }
    }

    @Test
    fun `a document with no filled decoration has no cut measure, and a line that runs off the artboard is not a filled shape`() {
        val artboard = doc(
            200,
            200,
            shapeLayer("background", ShapeKind.RECT, 0.0, 0.0, 200.0, 200.0, fill = solid("#112233")).copy(
                slot = "background"
            )
        )
        assertEquals(emptyList(), cutMeasures(artboard, AspectClass.SQUARE, "test"))
        val line = shapeLayer(
            "panel-1",
            ShapeKind.RECT,
            150.0,
            0.0,
            100.0,
            100.0,
            stroke = Stroke("#FF0000", 4.0)
        )
        assertEquals(
            emptyList(),
            cutMeasures(artboard.copy(layers = artboard.layers + line), AspectClass.SQUARE, "test")
        )
    }

    // ---- the map of regions (R6a), measured and not refused ----

    private val tokens = migasol.tokens

    private fun background(color: String) = shapeLayer(
        "background",
        ShapeKind.RECT,
        0.0,
        0.0,
        200.0,
        200.0,
        fill = solid(color)
    ).copy(slot = "background")

    private fun regions(vararg layers: Layer): List<Region> = regionMap(
        doc(200, 200, *layers),
        null,
        tokens
    )

    @Test
    fun `two touching fills of one color that are both opaque are one region, and a fill of another color, or not fully opaque, is a region of its own`() {
        val ground = background("#112233")
        val same = shapeLayer("panel-1", ShapeKind.RECT, 0.0, 100.0, 120.0, 100.0, fill = solid("#112233"))
        assertEquals(
            listOf("the background"),
            regions(ground, same).map { it.what },
            "a panel in the background's color is part of the background"
        )
        assertEquals(listOf(40_000), regions(ground, same).map { it.points }, "the one region is the whole artboard")
        assertEquals(
            listOf("the background", "panel 1"),
            regions(ground, same.copy(fill = solid("#112234"))).map { it.what }.sortedBy { it != "the background" },
            "another color, even by one step, is another region"
        )
        assertEquals(
            listOf("the background", "panel 1"),
            regions(ground, same.copy(opacity = 0.5)).map { it.what }.sortedBy { it != "the background" },
            "a fill that is not opaque"
        )
        val apart = same.copy(id = "panel-2", y = 0.0, x = 150.0, width = 50.0, height = 50.0)
        assertEquals(
            1,
            regions(ground, same, apart).size,
            "two panels of the background's color and the background are one region"
        )
    }

    @Test
    fun `a strip left between two fills is a region whose thickness is its width over the artboard's short side, and it names what lies on both sides`() {
        val photograph = imageLayer("hero", "hero/test", 0.0, 100.0, 200.0, 100.0).copy(slot = "hero")
        val over = shapeLayer("panel-1", ShapeKind.RECT, 0.0, 110.0, 200.0, 90.0, fill = solid("#445566"))
        val window = HeroWindow(
            AspectClass.SQUARE,
            "test",
            Box(0.0, 100.0, 200.0, 100.0),
            Box(0.0, 0.0, 200.0, 200.0),
            null,
            null,
            Crop(),
            emptyList()
        )
        val found = regionMap(doc(200, 200, background("#112233"), photograph, over), window, tokens).single { it.what == "the photograph" }
        assertEquals(2000, found.points, "10 rows of 200 points")
        assertEquals(0.05, found.thickness, 0.006, "a strip 10 points thick on an artboard 200 points on a side")
        assertEquals(listOf("the background", "panel 1"), found.between)
        assertEquals("panel 1", found.panel)
        assertEquals(6..6, found.rows)
        assertEquals(0..11, found.columns)
    }

    /**
     * The needle of the live run, [NEEDLE_PLAN] in the tall shape at 1080 by 1920: the document, and the regions of its
     * map.
     */
    private fun needleRegions(): List<Region> {
        val template = compiled(liveRunPlan(NEEDLE_PLAN))
        val format = builtInFormats().first { it.name == "Half-page" }
        val content = proofCampaignOf(migasol).copy.getValue("en")
        val pictures = rulePictures()
        val document: CreativeDocument = assertIs<Built>(
            buildDocument(template, format, content.copy(hero = pictures.first().asset), tokens, exampleFonts)
        ).document
        val window = heroWindowsOf(template, AspectClass.TALL, listOf(format), content, tokens, exampleFonts, pictures).single()
        return regionMap(document, window, tokens)
    }

    @Test
    fun `the needle of the live run is a strip of the photograph between the background and panel 2 in row 7`() {
        val regions = needleRegions().filter { it.points >= 4 }
        val needle = regions.minBy { it.thickness }
        println("MEASURED needle: ${needle.what} ${needle.thickness * 1080} px thick, ${needle.points} points, rows ${needle.rows}, columns ${needle.columns}, between ${needle.between}, panel ${needle.panel}, length ${needle.length}")
        assertEquals("the photograph", needle.what)
        assertEquals(listOf("the background", "panel 2"), needle.between)
        assertEquals(7..7, needle.rows)
        assertEquals(3..10, needle.columns)
        assertEquals(20.0, needle.thickness * 1080, 3.0, "about 20 px on the 1080 px artboard")
        assertEquals(7.0, needle.length, 0.1, "eight cells of the grid by the sample points it covers")
        assertTrue(needle.share < 0.005, "a few tenths of a percent of the artboard: ${needle.share}")
    }

    @Test
    fun `the needle of the live run is refused in skyscraper, tall and portrait with its thickness, its place and what lies either side of it, and not in square or landscape`() {
        val sentences = sliverSentences(compiled(liveRunPlan(NEEDLE_PLAN)))
        println("MEASURED live run needle: $sentences")
        assertEquals(
            listOf(
                "skyscraper (Wide skyscraper 160x600): a strip of the photograph 6 px thin shows between the background and panel 1 in row 7, columns 2 to 11; close the gap or widen it to at least 8 px$slantHint",
                "tall (Half-page 300x600): a strip of the photograph 6 px thin shows between the background and panel 2 in row 7, columns 3 to 10; close the gap or widen it to at least 14 px$slantHint",
                "portrait (Portrait social 1080x1350): a strip of the photograph 21 px thin shows between the background and panel 2 in row 4, columns 6 to 11; close the gap or widen it to at least 49 px$slantHint"
            ),
            sentences
        )
        // The skyscraper's needle is 6 px of 160, 3.44 percent of its short side: under the 4.5 percent a strip must be
        // thicker than, so it is refused with the other two. Square and landscape give none.
        assertTrue(sentences.none { it.startsWith("square ") || it.startsWith("landscape ") }, sentences.toString())
    }

    @Test
    fun `the same plan with its slants three rows high gives no strip sentence`() {
        val plan = liveRunPlan(NEEDLE_PLAN)
        val high = listOf(AspectClass.SKYSCRAPER, AspectClass.TALL, AspectClass.PORTRAIT).fold(plan) { changed, shape ->
            changed.withShape(shape) { layout ->
                layout.copy(panels = layout.panels.map { if (it.shape == PanelShape.SLANT_UP) it.copy(area = it.area.copy(h = 3)) else it })
            }
        }
        assertEquals(emptyList(), sliverSentences(compiled(high)))
    }

    private fun strips(vararg layers: Layer): List<String> =
        sliverFindings(sliverMeasures(doc(200, 200, *layers), null, tokens, AspectClass.SQUARE, "test")).map { it.sentence }

    @Test
    fun `a thin stripe that is a panel's own shape gives no strip sentence, and the same strip left between two panels does`() {
        val ground = background("#112233")
        val stripe = shapeLayer("panel-1", ShapeKind.RECT, 0.0, 90.0, 200.0, 4.0, fill = solid("#445566"))
        assertEquals(emptyList(), strips(ground, stripe), "a stripe 4 px thick and 200 px long is a design")
        val above = shapeLayer("panel-1", ShapeKind.RECT, 0.0, 0.0, 200.0, 90.0, fill = solid("#445566"))
        val below = shapeLayer("panel-2", ShapeKind.RECT, 0.0, 94.0, 200.0, 106.0, fill = solid("#665544"))
        assertEquals(
            listOf("square (test): a strip of the background 4 px thin shows between panel 1 and panel 2 in row 5, columns 0 to 11; close the gap or widen it to at least 9 px"),
            strips(ground, above, below)
        )
    }

    @Test
    fun `a thin leftover that is under two cells long gives no strip sentence, and one that is two cells long does`() {
        val ground = background("#112233")
        val main = shapeLayer("panel-1", ShapeKind.RECT, 0.0, 0.0, 196.0, 200.0, fill = solid("#445566"))
        fun notch(from: Double) = shapeLayer(
            "panel-2",
            ShapeKind.RECT,
            196.0,
            from,
            4.0,
            200.0 - from,
            fill = solid("#445566")
        )
        val short = sliverMeasures(doc(200, 200, ground, main, notch(16.0)), null, tokens, AspectClass.SQUARE, "test")
        assertEquals(listOf("the background"), short.map { it.what }, "a strip 4 px thick and 16 px long is measured")
        assertEquals(0.96, short.single().length, 0.03, "16 px of a cell 16.7 px high")
        assertEquals(emptyList(), strips(ground, main, notch(16.0)))
        assertEquals(1, strips(ground, main, notch(40.0)).size, "40 px is 2.4 cells")
    }

    @Test
    fun `a region's length is the longer side of its bounding box in cells of the grid`() {
        val photograph = imageLayer("hero", "hero/test", 0.0, 100.0, 200.0, 100.0).copy(slot = "hero")
        val over = shapeLayer("panel-1", ShapeKind.RECT, 0.0, 110.0, 200.0, 90.0, fill = solid("#445566"))
        val window = HeroWindow(
            AspectClass.SQUARE,
            "test",
            Box(0.0, 100.0, 200.0, 100.0),
            Box(0.0, 0.0, 200.0, 200.0),
            null,
            null,
            Crop(),
            emptyList()
        )
        val found = regionMap(doc(200, 200, background("#112233"), photograph, over), window, tokens).single { it.what == "the photograph" }
        assertEquals(
            12.0,
            found.length,
            0.01,
            "200 points of an artboard 200 points wide: the twelve cells of its width"
        )
    }

    @Test
    fun `no design on file is refused for a cut shape`() {
        // The control: the same function finds the band of the live run (its share is 0.5, in both sizes of the tall
        // shape).
        val control = measurePictureRules(
            compiled(liveRunPlan(NEEDLE_PLAN)),
            builtInFormats(),
            proofCampaignOf(migasol).copy.getValue("en"),
            migasol.tokens,
            exampleFonts,
            rulePictures()
        )
        assertEquals(listOf("tall panel 1"), refusedBy(PictureRule.STUB, control).distinct())
        val refused = designsRefusedFor(PictureRule.STUB)
        println("MEASURED designs refused for a cut shape: $refused")
        assertEquals(emptyList(), refused)
    }

    @Test
    fun `a rounded rect and a fade half off one edge are not refused with the cut sentence, and a band half off one edge still is`() {
        assertEquals(emptyList(), cutSentences(square(listOf(panel(PanelShape.ROUNDED, Area(10, 0, 4, 3))))), "a rounded rect cut by the edge")
        assertEquals(emptyList(), cutSentences(square(listOf(panel(PanelShape.FADE_FROM_LEFT, Area(10, 0, 4, 3))))), "a fade cut by the edge")
        assertEquals(
            listOf("square panel 1 (Square social 1080x1080): only 50% of it is on the artboard; keep an angular shape inside the artboard or remove it"),
            cutSentences(square(listOf(panel(PanelShape.BAND_UP, Area(-2, 0, 4, 3)))))
        )
    }

    /**
     * A corner triangle 400 points wide and high, right angle at its bottom right, whose top is at [top] on an artboard
     * 1000 points on a side: it runs off the bottom edge only.
     */
    private fun cornerAt(top: Double): CreativeDocument = doc(
        1000,
        1000,
        shapeLayer(
            "panel-1",
            ShapeKind.POLYGON,
            300.0,
            top,
            400.0,
            400.0,
            fill = solid("#445566"),
            points = listOf(Point(1.0, 0.0), Point(1.0, 1.0), Point(0.0, 1.0))
        )
    )

    @Test
    fun `a corner triangle whose part on the artboard is under the least share of the artboard is not refused, and the same one moved so that a tenth of it shows is`() {
        val wedge = cutMeasures(cornerAt(990.0), AspectClass.SQUARE, "test").single()
        assertTrue(wedge.edges == 1 && wedge.share < PICTURE_MIN_ON_ARTBOARD && !wedge.visible, "50 square points of 1,000,000 are under $PICTURE_MIN_STUB_AREA: share ${wedge.share}, visible ${wedge.visible}")
        assertEquals(emptyList(), cutFindings(listOf(wedge)))
        val tenth = cutMeasures(cornerAt(874.0), AspectClass.SQUARE, "test").single()
        assertEquals(0.099, tenth.share, 0.001)
        assertEquals(
            listOf("square panel 1 (test): only 9% of it is on the artboard; keep an angular shape inside the artboard or remove it"),
            cutFindings(listOf(tenth)).map { it.sentence }
        )
    }

    @Test
    fun `the faded triangle horizon of the live run has no cut finding in any shape, though its corner triangle leaves a wedge on the skyscraper`() {
        val template = compiled(liveRunPlan("live-run-faded-triangle-horizon"))
        val measured = measurePictureRules(
            template,
            builtInFormats(),
            proofCampaignOf(migasol).copy.getValue("en"),
            migasol.tokens,
            exampleFonts,
            rulePictures()
        )
        val wedges = measured.cuts.filter { it.shape == AspectClass.SKYSCRAPER && it.edges == 1 && it.share < 0.01 && it.share > 0.0 }
        assertTrue(
            wedges.isNotEmpty() && wedges.none { it.visible },
            "the control: the wedge is measured, and does not show: ${wedges.map { it.name to it.share }}"
        )
        assertEquals(emptyList(), refusedBy(PictureRule.STUB, measured))
        assertEquals(emptyList(), cutSentences(template))
    }

    @Test
    fun `no design on file is refused for a strip but the recorded answer that carries the needle, and that one only in tall and portrait`() {
        val control = measurePictureRules(
            compiled(liveRunPlan(NEEDLE_PLAN)),
            builtInFormats(),
            proofCampaignOf(migasol).copy.getValue("en"),
            migasol.tokens,
            exampleFonts,
            rulePictures()
        )
        assertEquals(
            listOf("skyscraper the photograph", "tall the photograph", "portrait the photograph"),
            refusedBy(PictureRule.SLIVER, control).distinct()
        )
        val refused = designsRefusedFor(PictureRule.SLIVER)
        println("MEASURED designs refused for a strip: $refused")
        assertEquals(
            listOf(
                "$NEEDLE_ANSWER (larkwell) portrait the photograph",
                "$NEEDLE_ANSWER (larkwell) tall the photograph",
                "$NEEDLE_ANSWER (migasol) portrait the photograph",
                "$NEEDLE_ANSWER (migasol) tall the photograph"
            ),
            refused
        )
    }

    @Test
    fun `the recorded answer that was refused for its diagonal panels is refused for the strips they leave in tall and portrait, with the sentences of the rule at work`() {
        val design = designsOnFile().single { it.name == NEEDLE_ANSWER }
        val sentences = sliverSentences(fittedFor(design, migasol, rulePictures()))
        println("MEASURED recorded answer: $sentences")
        assertEquals(
            listOf(
                "tall (Half-page 300x600): a strip of the photograph 8 px thin shows between the background and panel 4 in row 8, columns 0 to 8; close the gap or widen it to at least 14 px$slantHint",
                "portrait (Portrait social 1080x1350): a strip of the photograph 21 px thin shows between the background and panel 3 in row 7, columns 0 to 7; close the gap or widen it to at least 49 px$slantHint"
            ),
            sentences
        )
    }

    // ---- the live run whose block lies above the photograph and ends in a one-row slantUp ----

    private val oneRowSlantPlan = "live-run-one-row-slant-under-a-block-above-the-photograph"

    private val slantHint = "; a slantUp or slantDown slants only its top edge: for a block that lies above the photograph use cornerTopLeft or cornerTopRight instead, and for one below it lay the slant, or a cornerBottomLeft or cornerBottomRight, inside the photograph's last rows"

    /**
     * What the picture rules say of [plan] for MigaSol's hot cake mix with its seeded photograph, fitted as the
     * designer fits a plan (fittedFor).
     */
    private fun pictureSentences(plan: LayoutPlan): List<String> = ruleSentences(
        fittedFor(DesignOnFile(oneRowSlantPlan, compiled(plan), plan), migasol, rulePictures())
    )

    /**
     * The plan with, in tall and portrait, the slantUp panels replaced by one [shape] over the photograph's first rows,
     * [rows] high and as wide as the artboard, in the block's color.
     */
    private fun withCornerOverFirstRows(shape: PanelShape, rows: Int): LayoutPlan = listOf(
        AspectClass.TALL,
        AspectClass.PORTRAIT
    ).fold(liveRunPlan(oneRowSlantPlan)) { changed, size ->
        changed.withShape(size) { layout ->
            val first = checkNotNull(layout.picture).area.y
            val corner = Panel(shape, Area(0, first, 12, rows), Role.PRIMARY, 100, true)
            layout.copy(panels = listOf(corner) + layout.panels.filter { it.shape != PanelShape.SLANT_UP })
        }
    }

    @Test
    fun `the plan of the live run whose block lies above the photograph is refused in tall and portrait for the strip that its one-row slantUp leaves, and the sentence says which shape slants which edge`() {
        val plan = liveRunPlan(oneRowSlantPlan)
        assertEquals(
            emptyList(),
            checkPlan(plan),
            "the plan passes the plan rules: it is refused by the picture rules only"
        )
        for (size in listOf(AspectClass.TALL, AspectClass.PORTRAIT)) {
            val layout = plan.layouts[size]!!
            assertEquals(
                layout.picture!!.area.y,
                layout.panels.asSequence()
                    .filter { it.shape == PanelShape.SLANT_UP }
                    .map { it.area.y }
                    .distinct()
                    .single(),
                "${size.word}: both slants lie on the photograph's first row"
            )
            assertTrue(
                layout.panels.filter { it.shape == PanelShape.SLANT_UP }.all { it.area.h == 1 && it.overPicture }
            )
        }
        val sentences = pictureSentences(plan)
        println("MEASURED one-row slant: ${sentences.filter { it.startsWith("tall ") || it.startsWith("portrait ") }}")
        assertEquals(
            listOf(
                "tall (Half-page 300x600): a strip of the photograph 8 px thin shows between the background and panel 2 in row 6, columns 0 to 9; close the gap or widen it to at least 14 px$slantHint",
                "portrait (Portrait social 1080x1350): a strip of the photograph 13 px thin shows between the background and panel 2 in row 5, columns 0 to 8; close the gap or widen it to at least 49 px$slantHint"
            ),
            sentences.filter { it.startsWith("tall ") || it.startsWith("portrait ") }
        )
    }

    @Test
    fun `the same plan with one cornerTopLeft in the block's color over the photograph's first rows in place of the slantUp panels gives no picture-rule sentence in tall and portrait`() {
        val mended = withCornerOverFirstRows(PanelShape.CORNER_TOP_LEFT, 2)
        assertEquals(emptyList(), checkPlan(mended))
        assertEquals(
            listOf(PanelShape.CORNER_TOP_LEFT, PanelShape.BAND_UP),
            mended.layouts.tall.panels.map { it.shape }
        )
        val sentences = pictureSentences(mended)
        println("MEASURED mended: ${sentences.filter { it.startsWith("tall ") || it.startsWith("portrait ") }}")
        assertEquals(emptyList(), sentences.inShape("tall"))
        assertEquals(emptyList(), sentences.inShape("portrait"))
    }

    @Test
    fun `a thin strip beside a slantUp or slantDown says which edge they slant, and one beside a polygon that is not a slant, or a rect, does not`() {
        val ground = background("#112233")
        val below = shapeLayer("panel-2", ShapeKind.RECT, 0.0, 94.0, 200.0, 106.0, fill = solid("#665544"))
        fun above(points: List<Point>) = shapeLayer(
            "panel-1",
            ShapeKind.POLYGON,
            0.0,
            0.0,
            200.0,
            90.0,
            fill = solid("#445566"),
            points = points
        )
        val plain = "square (test): a strip of the background 4 px thin shows between panel 1 and panel 2 in row 5, columns 0 to 11; close the gap or widen it to at least 9 px"
        for (word in listOf(PanelShape.SLANT_UP, PanelShape.SLANT_DOWN)) {
            val measures = sliverMeasures(
                doc(
                    200,
                    200,
                    ground,
                    shapeLayer(
                        "panel-1",
                        ShapeKind.POLYGON,
                        0.0,
                        0.0,
                        200.0,
                        90.0,
                        fill = solid("#445566"),
                        points = slantPoints(word)
                    ),
                    below
                ),
                null,
                tokens,
                AspectClass.SQUARE,
                "test"
            )
            assertTrue(
                measures.isNotEmpty() && measures.all { it.onSlant },
                "${word.word}: ${measures.map { it.what to it.onSlant }}"
            )
        }
        val corner = listOf(Point(0.0, 0.0), Point(1.0, 0.0), Point(1.0, 1.0), Point(0.0, 1.0))
        val control = sliverMeasures(
            doc(200, 200, ground, above(corner), below),
            null,
            tokens,
            AspectClass.SQUARE,
            "test"
        )
        assertTrue(
            control.isNotEmpty() && control.none { it.onSlant },
            "a polygon whose points are not a slant's: ${control.map { it.what to it.onSlant }}"
        )
        assertEquals(listOf(plain), sliverFindings(control).map { it.sentence })
        assertEquals(
            listOf(plain),
            strips(ground, shapeLayer("panel-1", ShapeKind.RECT, 0.0, 0.0, 200.0, 90.0, fill = solid("#445566")), below)
        )
    }

    // ---- the small shapes of a texture mark ----

    /**
     * A filled rect of [color] in a document 200 points on a side; [slot] says whether it is a small shape of a mark
     * (PlanMarks.kt) or a panel of the plan.
     */
    private fun block(slot: String, x: Double, y: Double, w: Double, h: Double, color: String = "#445566") =
        shapeLayer(slot, ShapeKind.RECT, x, y, w, h, fill = solid(color)).copy(slot = slot)

    /**
     * Two walls 10 points thick with 4 points of the background between them, closed at both ends by a bar: a pocket of
     * the ground, 4 points across and 140 long.
     */
    private fun pocket(slot: (Int) -> String): List<Layer> = listOf(
        block(slot(1), 20.0, 20.0, 10.0, 160.0),
        block(slot(2), 34.0, 20.0, 10.0, 160.0),
        block(slot(3), 20.0, 20.0, 24.0, 10.0),
        block(slot(4), 20.0, 170.0, 24.0, 10.0)
    )

    @Test
    fun `the small shapes of a mark are left out of the map, so an enclosed pocket that they leave is no strip, and the same pocket left by panels is`() {
        val ground = background("#112233")
        val byPanels = sliverFindings(
            sliverMeasures(
                doc(200, 200, ground, *pocket { "panel-$it" }.toTypedArray()),
                null,
                tokens,
                AspectClass.SQUARE,
                "test"
            )
        ).map { it.sentence }
        assertEquals(
            1,
            byPanels.size,
            "the control: panels that close a pocket of the ground leave a thin strip: $byPanels"
        )
        assertTrue(
            byPanels.single().startsWith("square (test): a strip of the background 4 px thin shows between"),
            byPanels.single()
        )
        val byMarks = sliverMeasures(
            doc(200, 200, ground, *pocket { "panel-3-m$it" }.toTypedArray()),
            null,
            tokens,
            AspectClass.SQUARE,
            "test"
        )
        assertEquals(emptyList(), sliverFindings(byMarks).map { it.sentence }, "the bars of a mark leave no leftover")
        assertEquals(emptyList(), byMarks.map { it.what })
        assertEquals(
            listOf("the background"),
            regions(ground, *pocket { "panel-3-m$it" }.toTypedArray()).map { it.what },
            "the map holds the background alone"
        )
    }

    @Test
    fun `a real strip is still found when a mark lies beside it, and a mark over it does not hide it`() {
        val ground = background("#112233")
        val walls = pocket { "panel-$it" }
        val hatch = (0 until 5).map { block("panel-9-m${it + 1}", 100.0 + it * 15, 20.0, 6.0, 60.0, "#778899") }
        val beside = sliverFindings(
            sliverMeasures(
                doc(200, 200, ground, *walls.toTypedArray(), *hatch.toTypedArray()),
                null,
                tokens,
                AspectClass.SQUARE,
                "test"
            )
        ).map { it.sentence }
        assertEquals(1, beside.size, "$beside")
        assertTrue(
            beside.single().startsWith("square (test): a strip of the background 4 px thin shows between"),
            beside.single()
        )
        val covering = block("panel-8-m1", 30.0, 30.0, 4.0, 140.0, "#778899")
        val over = sliverFindings(
            sliverMeasures(
                doc(200, 200, ground, *walls.toTypedArray(), covering),
                null,
                tokens,
                AspectClass.SQUARE,
                "test"
            )
        ).map { it.sentence }
        assertEquals(
            beside,
            over,
            "a bar of a mark laid over the strip is not a region of the map, so the strip is measured as it was"
        )
        val bytPanel = sliverFindings(
            sliverMeasures(
                doc(200, 200, ground, *walls.toTypedArray(), covering.copy(id = "panel-8", slot = "panel-8")),
                null,
                tokens,
                AspectClass.SQUARE,
                "test"
            )
        ).map { it.sentence }
        assertEquals(emptyList(), bytPanel, "the control: a panel laid over the strip does close it")
    }

    @Test
    fun `a plan of marks of every word has the cut and thin-strip findings of the same plan with the marks taken out`() {
        val marked = readPlan("src/test/resources/layout-plans/marks-every-word.json")
        val taken = marked.copy(layouts = planShapes.fold(marked.layouts) { layouts, shape ->
            val change = { layout: ShapeLayout -> layout.copy(panels = layout.panels.filter { !it.shape.isMark }) }
            when (shape) {
                AspectClass.SKYSCRAPER -> layouts.copy(skyscraper = change(layouts.skyscraper))
                AspectClass.TALL -> layouts.copy(tall = change(layouts.tall))
                AspectClass.PORTRAIT -> layouts.copy(portrait = change(layouts.portrait))
                AspectClass.SQUARE -> layouts.copy(square = change(layouts.square))
                else -> layouts.copy(landscape = change(layouts.landscape))
            }
        })
        assertTrue(
            compiled(marked).layouts.values.sumOf { layout -> layout.shapes.count { isMarkSlot(it.slot) } } > 40,
            "the plan did draw many marks"
        )
        assertEquals(0, compiled(taken).layouts.values.sumOf { layout -> layout.shapes.count { isMarkSlot(it.slot) } })
        for (brand in exampleBrands) {
            val copy = proofCampaignOf(brand).copy.getValue("en")
            val withMarks = measurePictureRules(
                compiled(marked),
                builtInFormats(),
                copy,
                brand.tokens,
                exampleFonts,
                rulePictures()
            )
            val without = measurePictureRules(
                compiled(taken),
                builtInFormats(),
                copy,
                brand.tokens,
                exampleFonts,
                rulePictures()
            )
            assertEquals(refusedBy(PictureRule.SLIVER, without), refusedBy(PictureRule.SLIVER, withMarks), brand.id)
            assertEquals(refusedBy(PictureRule.STUB, without), refusedBy(PictureRule.STUB, withMarks), brand.id)
            assertEquals(
                without.slivers.map { it.what to it.thickness },
                withMarks.slivers.map { it.what to it.thickness },
                "${brand.id}: not a thin leftover more or less"
            )
        }
    }
}
