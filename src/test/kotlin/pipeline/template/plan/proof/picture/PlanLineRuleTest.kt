package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.Stroke
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.shapeLayer
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.rules.PictureRule
import io.github.clacy44.creative.pipeline.template.plan.rules.citrusCan
import io.github.clacy44.creative.pipeline.template.plan.rules.designsRefusedFor
import io.github.clacy44.creative.pipeline.template.plan.rules.inShape
import io.github.clacy44.creative.pipeline.template.plan.rules.liveRunPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.ruleSentences
import java.awt.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

private const val LINE_PHRASE = " its line crosses "

/**
 * The rule that a decoration's line must not be drawn across the product: an outline, a ring or arcs drawn after the
 * picture have a stroke and no fill, so the cover rule never counted them, and the instructions already say that their
 * line must not cross the product.
 */
@Tag("slow")
class PlanLineRuleTest {
    /**
     * The example plan with its square shape's panels set to [panels]: the picture is its right half, and the seeded
     * carton lies in columns 7 to 10 and rows 3 to 10 of it.
     */
    private fun square(panels: List<Panel>): Template = compiled(
        basePlan.withShape(AspectClass.SQUARE) { it.copy(panels = panels) }
    )

    private val outline = Panel(PanelShape.RECT_OUTLINE, Area(7, 3, 2, 4), Role.ACCENT, 100, true)

    private fun squareLines(panels: List<Panel>): List<String> = ruleSentences(square(panels))
        .inShape("square")
        .filter { LINE_PHRASE in it }

    @Test
    fun `an outline drawn over the picture whose line crosses the product is refused by name, with the cells the product lies in`() {
        assertEquals(
            listOf(
                "square panel 1 (Square social 1080x1080): its line crosses the product, which lies in columns 7 to 10 and rows 3 to 10 (counted from 0); slide panel 1 along its edge or shrink it until it clears the product, or move the window; lay it behind the picture only when neither clears it"
            ),
            squareLines(listOf(outline))
        )
    }

    @Test
    fun `a ring that runs through the product is refused too, as the other words that draw a line`() {
        val ring = Panel(PanelShape.RING, Area(7, 4, 3, 5), Role.ACCENT, 100, true)
        val sentences = squareLines(listOf(ring))
        assertEquals(1, sentences.size, sentences.toString())
        assertTrue(
            sentences.single().startsWith("square panel 1 (Square social 1080x1080): its line crosses the product, "),
            sentences.single()
        )
    }

    @Test
    fun `the same outline beside the product, and the same outline drawn before the picture, are not refused for a line`() {
        assertEquals(emptyList(), squareLines(listOf(outline.copy(area = Area(10, 0, 2, 3)))), "beside the product")
        assertEquals(emptyList(), squareLines(listOf(outline.copy(overPicture = false))), "drawn before the picture")
    }

    private val facts = PictureFacts(1000, 1000, PictureKind.PACK_SHOT, Frac(0.25, 0.25, 0.5, 0.5), Color.WHITE)

    private val carton = LabeledFacts("product 1", "hero/test", facts)

    /**
     * A window of the whole artboard, 1000 by 1000, over a photograph of the same size: the product is drawn at 250 to
     * 750 each way, and the line's rectangle is [box].
     */
    private fun lineWindow(box: Box): HeroWindow {
        val artboard = Box(0.0, 0.0, 1000.0, 1000.0)
        val line = shapeLayer(
            "panel-1",
            ShapeKind.RECT,
            box.x,
            box.y,
            box.width,
            box.height,
            stroke = Stroke("#FF0000", 4.0)
        )
        return HeroWindow(AspectClass.SQUARE, "test", artboard, artboard, null, null, Crop(), emptyList(), listOf(line))
    }

    /** The line of [lineWindow] that crosses the product, asked for as the picture rules ask. */
    private fun lineAcross(box: Box): String? = measureHero(lineWindow(box), carton, Crop(), alone = true, lines = true).crossedBy

    @Test
    fun `a line that only grazes the edge of the product's box is not a crossing, and one that reaches inside the two percent of its inset is`() {
        // The right edge of the rectangle is a line 4 px wide centerd on x = 252 (250 to 254); the box is inset by 2
        // percent of 500, which is 10 px, so it starts at 260.
        assertNull(
        lineAcross(Box(100.0, 0.0, 152.0, 1000.0)),
        "a line from 250 to 254 grazes the edge"
    )
        assertNull(lineAcross(Box(100.0, 0.0, 156.0, 1000.0)), "a line from 254 to 258 stops short of the inset")
        assertEquals(
            "panel 1",
            lineAcross(Box(100.0, 0.0, 160.0, 1000.0)),
            "a line from 258 to 262 reaches 2 px past the inset"
        )
        assertEquals("panel 1", lineAcross(Box(100.0, 0.0, 400.0, 1000.0)), "a line through the middle")
    }

    @Test
    fun `a line is measured only when the caller asks for it with lines, so the fit, which calls with the default, measures none even when it samples`() {
        val across = lineWindow(Box(100.0, 0.0, 400.0, 1000.0))
        assertNull(
            measureHero(across, carton, Crop(), alone = true, sampled = true).crossedBy,
            "sampled, lines left at its default"
        )
        assertEquals(
            "panel 1",
            measureHero(across, carton, Crop(), alone = true, sampled = true, lines = true).crossedBy,
            "sampled, with lines"
        )
        assertNull(
            measureHero(across, carton, Crop(), alone = true, sampled = false, lines = true).crossedBy,
            "lines need the sampled measure"
        )
    }

    @Test
    fun `an arcs panel whose smallest circle alone crosses the product is named by the panel the plan wrote, not by the circle that is drawn`() {
        // The plan's panel 1 is three circles about one center (PlanDecor.kt: slots panel-1, panel-1-arc2,
        // panel-1-arc3, of 100, 72 and 44 percent of its area). This one is 12 cells wide about cell (9, 7), the middle
        // of the carton: the circles of 100 and 72 percent lie round the carton's inset box, and only the one of 44
        // percent runs through it. The words are narrowed to columns 0 to 2 and the badge dropped, because a panel may
        // not cross their areas.
        val arcs = Panel(PanelShape.ARCS, Area(3, 1, 12, 12), Role.ACCENT, 100, true)
        val template = compiled(basePlan.withShape(AspectClass.SQUARE) {
            it.copy(
                panels = listOf(arcs),
                badge = null,
                text = it.text.copy(area = Area(0, 3, 3, 6)),
                legal = it.legal.copy(area = Area(0, 10, 3, 2))
            )
        })
        val sentences = ruleSentences(template).inShape("square").filter { LINE_PHRASE in it }
        assertEquals(1, sentences.size, sentences.toString())
        assertTrue(
            sentences.single().startsWith("square panel 1 (Square social 1080x1080): its line crosses the product, "),
            sentences.single()
        )
        assertTrue(sentences.single().endsWith("; slide panel 1 along its edge or shrink it until it clears the product, or move the window; lay it behind the picture only when neither clears it"), sentences.single())
    }

    @Test
    fun `no design on file is refused for a line, under either example brand, with the seeded pack shot or without a photograph`() {
        // Every plan is fitted to the picture first, as the designer does it, and every size is measured, not the
        // capped sentences. The two plans written for the decoration words (PlanDecor) once drew an outline through the
        // seeded carton in some shapes; their panels were moved off the product, so the list is empty.
        val refused = designsRefusedFor(PictureRule.LINE)
        println("MEASURED designs refused for a line: $refused")
        assertEquals(PINNED_LINE_OFFENDERS, refused)
    }

    @Test
    fun `the plan of the live run with an outline across the can is refused with the sentence that names the line, measured on the located can`() {
        val sentences = ruleSentences(
            compiled(liveRunPlan("live-run-outline-line-across-the-product")),
            larkwell,
            pictures = listOf(citrusCan)
        ).filter { LINE_PHRASE in it }
        println("MEASURED live run outline across the can: $sentences")
        assertEquals(
            listOf(
                "portrait panel 3 (Portrait social 1080x1350): its line crosses the product, which lies in columns 5 to 6 and rows 7 to 11 (counted from 0); slide panel 3 along its edge or shrink it until it clears the product, or move the window; lay it behind the picture only when neither clears it",
                "square panel 3 (Square social 1080x1080): its line crosses the product, which lies in columns 2 to 3 and rows 3 to 8 (counted from 0); slide panel 3 along its edge or shrink it until it clears the product, or move the window; lay it behind the picture only when neither clears it",
                "landscape panel 2 (Landscape social 1200x628): its line crosses the product, which lies in columns 2 to 3 and rows 3 to 8 (counted from 0); slide panel 2 along its edge or shrink it until it clears the product, or move the window; lay it behind the picture only when neither clears it"
            ),
            sentences
        )
    }
}

private val PINNED_LINE_OFFENDERS: List<String> = emptyList()
