package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.ShapeKind
import io.github.clacy44.creative.pipeline.document.ShapeLayer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Built
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.buildDocument
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.Area
import io.github.clacy44.creative.pipeline.template.plan.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.PICTURE_MAX_WORDS_LINE
import io.github.clacy44.creative.pipeline.template.plan.Panel
import io.github.clacy44.creative.pipeline.template.plan.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.measurePictureRules
import io.github.clacy44.creative.pipeline.template.plan.planShapes
import io.github.clacy44.creative.pipeline.template.plan.rules.PictureRule
import io.github.clacy44.creative.pipeline.template.plan.rules.designsRefusedFor
import io.github.clacy44.creative.pipeline.template.plan.rules.liveRunPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.rulePictures
import io.github.clacy44.creative.pipeline.template.plan.rules.ruleSentences
import io.github.clacy44.creative.pipeline.template.plan.wordsLineMeasures
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

private const val WORDS_LINE_PHRASE = " its line is drawn across "

/**
 * The rule that a decoration's line must not be drawn across the panel the words sit on: an outline listed after a flat
 * opaque panel that holds the words is painted over that panel's edge, while one listed before it passes behind. The
 * plan of the live run (the "Golden Triangle Orbit" the owner marked) lists its triangle outline last, across the edge
 * of the panel of the words in the square and landscape shapes.
 */
@Tag("slow")
class PlanWordsLineRuleTest {
    private val outlinePlan: LayoutPlan by lazy { liveRunPlan("live-run-outline-over-the-words-panel") }

    private fun wordsLines(template: Template): List<String> = ruleSentences(template).filter { WORDS_LINE_PHRASE in it }

    /** [this] with [change] made to the panels of every one of its five shapes. */
    private fun LayoutPlan.withPanels(change: (List<Panel>) -> List<Panel>): LayoutPlan =
        planShapes.fold(this) { plan, shape -> plan.withShape(shape) { it.copy(panels = change(it.panels)) } }

    @Test
    fun `an outline listed after the panel the words sit on and drawn across its edge is refused in the square and landscape shapes, with the panel it crosses named`() {
        val sentences = wordsLines(compiled(outlinePlan))
        println("MEASURED outline over the words panel: $sentences")
        assertEquals(
            listOf(
                "square panel 4 (Medium rectangle 300x250): its line is drawn across panel 1, the panel the words sit on; move it off that panel, or give it that panel's overPicture and list it before the panel so that it passes behind",
                "landscape panel 4 (Landscape social 1200x628): its line is drawn across panel 1, the panel the words sit on; move it off that panel, or give it that panel's overPicture and list it before the panel so that it passes behind"
            ),
            sentences
        )
    }

    @Test
    fun `the tall, portrait and skyscraper shapes of the same plan are not refused, and the lengths measured are the ones the limit sits between`() {
        val measured = measurePictureRules(
            compiled(outlinePlan),
            builtInFormats(),
            proofCampaignOf(migasol).copy.getValue("en"),
            migasol.tokens,
            exampleFonts,
            rulePictures()
        ).wordsLines
        val longest = measured.groupBy { it.shape }.mapValues { (_, lines) -> lines.maxOf { it.cells } }
        println("MEASURED longest stroke over the words panel by shape: $longest")
        assertEquals(
            setOf(AspectClass.SKYSCRAPER, AspectClass.SQUARE, AspectClass.LANDSCAPE),
            longest.keys,
            "the tall and portrait shapes have no line passing into the panel, and a shape at 0 has no measure"
        )
        assertEquals(3.32, longest.getValue(AspectClass.SQUARE), 0.01)
        assertEquals(5.43, longest.getValue(AspectClass.LANDSCAPE), 0.01)
        assertEquals(0.08, longest.getValue(AspectClass.SKYSCRAPER), 0.01)
        assertTrue(longest.getValue(AspectClass.SKYSCRAPER) < PICTURE_MAX_WORDS_LINE && longest.getValue(AspectClass.SQUARE) >= PICTURE_MAX_WORDS_LINE)
        assertTrue(measured.all { it.line == "panel 4" && it.panel == "panel 1" }, measured.map { it.line to it.panel }.toString())
        assertEquals(emptyList(), wordsLines(compiled(outlinePlan)).filter { it.startsWith("portrait ") || it.startsWith("skyscraper ") })
    }

    @Test
    fun `the same plan with the outline listed before the panel of the words, so that it passes behind it, is not refused`() {
        val behind = outlinePlan.withPanels { panels -> panels.filter { it.shape == PanelShape.TRIANGLE_OUTLINE } + panels.filter { it.shape != PanelShape.TRIANGLE_OUTLINE } }
        assertEquals(emptyList(), wordsLines(compiled(behind)))
    }

    /** The document of [plan] in the "Square social" size, as the studio builds it for MigaSol. */
    private fun squareDocument(plan: LayoutPlan): CreativeDocument {
        val format = builtInFormats().first { it.name == "Square social" }
        val content = proofCampaignOf(migasol).copy.getValue("en").copy(hero = "hero/hot-cake-mix")
        return (buildDocument(compiled(plan), format, content, migasol.tokens, exampleFonts) as Built).document
    }

    @Test
    fun `the same outline over a panel that is see-through is not refused, and over one the words do not sit on is not either`() {
        val document = squareDocument(outlinePlan)
        val measured = wordsLineMeasures(document, AspectClass.SQUARE, "Square social 1080x1080", migasol.tokens)
        assertEquals(
            listOf("panel 4" to "panel 1"),
            measured.map { it.line to it.panel },
            "as built, the outline is over the panel of the words"
        )
        assertTrue(measured.single().cells >= PICTURE_MAX_WORDS_LINE, measured.single().cells.toString())
        // A plan cannot put the words on a see-through panel (checkPlan refuses it), so the panel of the document is
        // made see-through after it is built, as an edit would.
        val seeThrough = document.copy(layers = document.layers.map { if (it is ShapeLayer && it.slot == "panel-1") it.copy(opacity = 0.6) else it })
        assertEquals(emptyList(), wordsLineMeasures(seeThrough, AspectClass.SQUARE, "Square social 1080x1080", migasol.tokens), "the panel of the words at 60 percent")
        val aside = outlinePlan.withShape(AspectClass.SQUARE) { shape ->
            shape.copy(panels = shape.panels.map { if (it.shape == PanelShape.RECT) it.copy(area = Area(7, 2, 5, 9)) else it })
        }
        assertEquals(
            emptyList(),
            wordsLineMeasures(squareDocument(aside), AspectClass.SQUARE, "Square social 1080x1080", migasol.tokens),
            "the panel moved off the words"
        )
    }

    @Test
    fun `a panel of the words that covers the whole artboard is the ground, and a line over it is not measured by this rule`() {
        val covering = outlinePlan.withShape(AspectClass.SQUARE) { shape ->
            shape.copy(panels = shape.panels.map { if (it.shape == PanelShape.RECT) it.copy(area = Area(0, 0, 12, 12)) else it })
        }
        assertEquals(
            emptyList(),
            wordsLineMeasures(squareDocument(covering), AspectClass.SQUARE, "Square social 1080x1080", migasol.tokens)
        )
    }

    @Test
    fun `the three circles of an arcs panel listed after the panel of the words are one line, and the length judged is the sum of the three`() {
        val arcs = outlinePlan.withShape(AspectClass.SQUARE) { shape ->
            shape.copy(panels = shape.panels.map { if (it.shape == PanelShape.TRIANGLE_OUTLINE) it.copy(shape = PanelShape.ARCS) else it })
        }
        val document = squareDocument(arcs)
        assertEquals(
            setOf("panel-4", "panel-4-arc2", "panel-4-arc3"),
            document.layers.mapNotNull { it.slot }.filter { it.startsWith("panel-4") }.toSet(),
            "arcs compile to three circles"
        )
        val measured = wordsLineMeasures(document, AspectClass.SQUARE, "Square social 1080x1080", migasol.tokens)
        println("MEASURED arcs over the words panel: ${measured.map { Triple(it.line, it.panel, it.cells) }}")
        assertEquals(
            listOf("panel 4" to "panel 1"),
            measured.map { it.line to it.panel },
            "one measure for the three circles"
        )
        val outerOnly = document.copy(
            layers = document.layers.filterNot { it is ShapeLayer && it.slot in setOf("panel-4-arc2", "panel-4-arc3") }
        )
        val outer = wordsLineMeasures(outerOnly, AspectClass.SQUARE, "Square social 1080x1080", migasol.tokens).single().cells
        println("MEASURED outer circle alone: $outer")
        assertTrue(outer > 0.0, "the outer circle runs inside the panel")
        assertTrue(
            measured.single().cells > outer,
            "all three circles ${measured.single().cells} against the outer circle alone $outer"
        )
    }

    @Test
    fun `a closed outline lying wholly inside the panel of the words, with a hole in its stroke's area, is measured at its perimeter`() {
        val document = squareDocument(outlinePlan)
        val cell = document.artboard.width / 12.0
        // One cell square, in the lower part of the panel (rows 2 to 11 of the square shape), under the words' area
        // (rows 3 to 9) and clear of it.
        val inside = document.copy(layers = document.layers.map {
            if (it is ShapeLayer && it.slot == "panel-4") {
                it.copy(
                    shape = ShapeKind.RECT,
                    points = emptyList(),
                    cornerRadius = 0.0,
                    rotation = 0.0,
                    x = cell,
                    y = 9.5 * cell,
                    width = cell,
                    height = cell
                )
            } else it
        })
        val measured = wordsLineMeasures(inside, AspectClass.SQUARE, "Square social 1080x1080", migasol.tokens).single()
        println("MEASURED closed outline inside the words panel: ${measured.cells}")
        assertEquals("panel 4" to "panel 1", measured.line to measured.panel)
        assertEquals(4.0, measured.cells, 4.0 * 0.05, "the perimeter of a square one cell on a side")
    }

    @Test
    fun `the built-in orbit, whose ring runs across the empty part of the text column where the words sit on the background, is not refused`() {
        assertEquals(emptyList(), wordsLines(checkNotNull(builtInTemplate("orbit"))), "built-in template")
        assertEquals(emptyList(), wordsLines(compiled(assertNotNull(builtInPlan("orbit")))), "built-in plan")
    }

    @Test
    fun `no design on file is refused for a line over the panel of the words, under either example brand, with the seeded pack shot or without a photograph`() {
        val refused = designsRefusedFor(PictureRule.WORDS_LINE)
        println("MEASURED designs refused for a line over the words panel: $refused")
        assertEquals(emptyList(), refused)
    }
}
