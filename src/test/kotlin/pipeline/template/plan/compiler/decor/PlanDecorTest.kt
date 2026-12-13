package io.github.clacy44.creative.pipeline.template.plan.compiler.decor

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.format.customFormat
import io.github.clacy44.creative.pipeline.template.ShapeSpec
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.codec.planSchema
import io.github.clacy44.creative.pipeline.template.plan.compiler.FRAME_WIDTH
import io.github.clacy44.creative.pipeline.template.plan.compiler.RING_WIDTH
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.EyebrowCase
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineSize
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LegalBlock
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.Picture
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLayouts
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.TextAlign
import io.github.clacy44.creative.pipeline.template.plan.model.TextBlock
import io.github.clacy44.creative.pipeline.template.plan.model.TextValign
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.prompt.planSystemPrompt
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.nominalAspect
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureProblems
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.pipeline.template.plan.rules.DIAGONAL_DEGREES
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_PANELS
import io.github.clacy44.creative.pipeline.template.plan.rules.Under
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.panelAreaLimits
import io.github.clacy44.creative.pipeline.template.plan.rules.underArea
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.templateProblems
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.roundToLong
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag

/**
 * The plans written by hand for the decoration words, one for each step of the words' arrival: each passes every check,
 * the proof and the picture rules.
 */
internal val decorPlanFiles = listOf(
    "src/test/resources/layout-plans/decor-diagonal-bands-corners-and-triangle.json",
    "src/test/resources/layout-plans/decor-fade-under-words-over-a-tinted-photograph.json",
    "src/test/resources/layout-plans/decor-outlines-and-concentric-arcs-on-a-cream-page.json",
    "src/test/resources/layout-plans/decor-framed-print-with-offset-shadow-and-bands.json"
)

/**
 * [decorShapes] for panel [number] of the example plan's layout in [shape], which these tests do not read the layout
 * of.
 */
private fun decorOf(number: Int, panel: Panel, shape: AspectClass): List<ShapeSpec> =
    decorShapes(number, panel, shape, basePlan.layouts[shape] ?: basePlan.layouts.landscape, basePlan.type)

/** The words of the decoration language that draw one shape each (the arcs draw three). */
@Tag("slow")
class PlanDecorTest {
    private val area = Area(0, 4, 12, 8)

    private fun panel(
        shape: PanelShape,
        area: Area = this.area,
        color: Role = Role.ACCENT,
        opacity: Int = 100,
        over: Boolean = true
    ) = Panel(shape, area, color, opacity, over)

    private fun points(spec: ShapeSpec) = spec.points.map { it.x to it.y }

    private fun specs(shape: PanelShape, area: Area = this.area, aspect: AspectClass = AspectClass.SQUARE) = decorOf(
        1,
        panel(shape, area),
        aspect
    )

    private val squarePictures by lazy {
        val facts = measurePicture(ImageIO.read(Path.of("examples/migasol/assets/hot-cake-mix/reference.png").toFile()))
        listOf(LabeledFacts("product 1", "hero/hot-cake-mix", facts))
    }

    // ---- the corners' long edge ----

    @Test
    fun `a top corner's slanted edge is its lower one and a bottom corner's is its upper one in every shape`() {
        val message = "the top corners' long edge is their lower edge (PlanDecor slantUp line)"

        for (aspect in planShapes) {
            fun corner(shape: PanelShape) = decorOf(1, Panel(shape, Area(0, 6, 12, 2), Role.PRIMARY, 100, true), aspect)
                .single()
                .points

            for ((shape, x) in listOf(PanelShape.CORNER_TOP_LEFT to 0.0, PanelShape.CORNER_TOP_RIGHT to 1.0)) {
                val p = corner(shape)
                assertEquals(2, p.count { it.y == 0.0 }, "$message: ${shape.word} in ${aspect.word}")
                val rest = p.single { it.y != 0.0 }
                assertTrue(rest.y > 0.0, "$message: ${shape.word} in ${aspect.word}")
                assertEquals(x, rest.x, "$message: ${shape.word} in ${aspect.word}")
            }

            for (shape in listOf(PanelShape.CORNER_BOTTOM_LEFT, PanelShape.CORNER_BOTTOM_RIGHT)) {
                val p = corner(shape)
                assertEquals(2, p.count { it.y == 1.0 }, "$message: ${shape.word} in ${aspect.word}")
                assertTrue(p.single { it.y != 1.0 }.y < 1.0, "$message: ${shape.word} in ${aspect.word}")
            }
        }
    }

    @Test
    fun `a corner 12 columns wide has its long edge across the whole width from about seven tenths of the band line's rows, and cut short at one row, in every shape`() {
        for (aspect in planShapes) {
            // The far end of the long edge along the top (top left) or the bottom (bottom right): 1.0 and 0.0 when it
            // crosses the whole width.
            fun reach(high: Int) = listOf(PanelShape.CORNER_TOP_LEFT, PanelShape.CORNER_BOTTOM_RIGHT).map { shape ->
                decorOf(1, Panel(shape, Area(0, 0, 12, high), Role.PRIMARY, 100, true), aspect).single().points.let { if (shape == PanelShape.CORNER_TOP_LEFT) it[1].x else 1.0 - it[2].x }
            }
            val enough = ceil(0.7 * bandRows(12, aspect)).toInt()
            assertEquals(listOf(1.0, 1.0), reach(enough), "${aspect.word}: $enough rows")
            assertTrue(reach(1).all { it < 1.0 }, "${aspect.word}: one row is cut short")
        }
    }

    // ---- the angle ----

    @Test
    fun `the design's angle is 18 degrees and the rise of a band in a square area is worked out on paper`() {
        assertEquals(
        18,
        DIAGONAL_DEGREES
    )
        // A = 1, the area is 12 by 8 cells: r = 12 * 1 * tan(18) / 8 = 0.48738...
        assertEquals(
            listOf(0.0 to 0.4874, 1.0 to 0.0, 1.0 to 0.5126, 0.0 to 1.0),
            points(specs(PanelShape.BAND_UP).single())
        )
        assertEquals(
            listOf(0.0 to 0.0, 1.0 to 0.4874, 1.0 to 1.0, 0.0 to 0.5126),
            points(specs(PanelShape.BAND_DOWN).single())
        )
    }

    @Test
    fun `the corner words fill the named corner, with the long edge at the angle where the area is wide enough and cut short where it is not`() {
        // r = 0.4874: the long edge runs along the whole side it starts on and rises by r of the height.
        assertEquals(listOf(0.0 to 0.0, 1.0 to 0.0, 0.0 to 0.4874), points(specs(PanelShape.CORNER_TOP_LEFT).single()))
        assertEquals(listOf(0.0 to 0.0, 1.0 to 0.0, 1.0 to 0.4874), points(specs(PanelShape.CORNER_TOP_RIGHT).single()))
        assertEquals(
            listOf(0.0 to 0.5126, 1.0 to 1.0, 0.0 to 1.0),
            points(specs(PanelShape.CORNER_BOTTOM_LEFT).single())
        )
        assertEquals(
            listOf(1.0 to 0.5126, 1.0 to 1.0, 0.0 to 1.0),
            points(specs(PanelShape.CORNER_BOTTOM_RIGHT).single())
        )
        // 12 by 2 cells: r = 12 * tan(18) / 2 = 1.9495, more than 1, so the long edge runs the whole height and 1 / r =
        // 0.5129 of the width.
        val tall = Area(0, 0, 12, 2)
        assertEquals(
            listOf(0.0 to 0.0, 0.5129 to 0.0, 0.0 to 1.0),
            points(specs(PanelShape.CORNER_TOP_LEFT, tall).single())
        )
        assertEquals(
            listOf(0.4871 to 0.0, 1.0 to 0.0, 1.0 to 1.0),
            points(specs(PanelShape.CORNER_TOP_RIGHT, tall).single())
        )
    }

    @Test
    fun `a triangle has its point at the top middle and its base along the bottom, whatever the area, and every shape is a polygon with fill, opacity and side of the picture as the panel says`() {
        assertEquals(listOf(0.5 to 0.0, 1.0 to 1.0, 0.0 to 1.0), points(specs(PanelShape.TRIANGLE).single()))

        for (word in listOf(PanelShape.BAND_UP, PanelShape.BAND_DOWN, PanelShape.CORNER_TOP_LEFT, PanelShape.CORNER_BOTTOM_RIGHT, PanelShape.TRIANGLE)) {
            val spec = decorOf(3, panel(word, opacity = 60, over = false), AspectClass.SQUARE).single()
            assertEquals("panel-3", spec.slot, word.word)
            assertEquals("Panel 3", spec.name, word.word)
            assertEquals("brand:accent", spec.fill!!.color, word.word)
            assertEquals(null, spec.stroke, word.word)
            assertEquals(0.6, spec.opacity, word.word)
            assertEquals(false, spec.aboveHero, word.word)
            assertEquals(true, spec.points.all { it.x in 0.0..1.0 && it.y in 0.0..1.0 }, word.word)
        }
    }

    @Test
    fun `every point is written to four decimals`() {
        for (shape in planShapes)
            for (word in listOf(PanelShape.BAND_UP, PanelShape.BAND_DOWN, PanelShape.CORNER_TOP_LEFT, PanelShape.CORNER_BOTTOM_LEFT)) {
                for (point in decorOf(1, panel(word, Area(0, 0, 7, 9)), shape).single().points) {
                    assertEquals((point.x * 10_000).roundToLong() / 10_000.0, point.x, 0.0, "${shape.word} ${word.word}")
                    assertEquals((point.y * 10_000).roundToLong() / 10_000.0, point.y, 0.0, "${shape.word} ${word.word}")
                }
            }
    }

    @Test
    fun `a leanRight is one parallelogram leaning to the right, and a leanLeft is its mirror, whatever the area and the shape`() {
        val right = listOf(0.4 to 0.0, 1.0 to 0.0, 0.6 to 1.0, 0.0 to 1.0)
        val left = listOf(0.0 to 0.0, 0.6 to 0.0, 1.0 to 1.0, 0.4 to 1.0)

        for (shape in planShapes)
            for (box in listOf(Area(0, 0, 3, 3), Area(2, 5, 6, 2), Area(0, 0, 12, 4))) {
                val label = "${shape.word} $box"
                assertEquals(
                    right,
                    points(decorOf(1, panel(PanelShape.LEAN_RIGHT, box, over = false), shape).single()),
                    label
                )
                assertEquals(
                    left,
                    points(decorOf(1, panel(PanelShape.LEAN_LEFT, box, over = false), shape).single()),
                    label
                )
            }
    }

    @Test
    fun `a lean is one filled shape in the panel's color and opacity, named for its panel, and the mirror of the other`() {
        val spec = decorOf(
            3,
            panel(PanelShape.LEAN_LEFT, Area(0, 0, 3, 3), Role.SECONDARY, 60, over = false),
            AspectClass.SQUARE
        ).single()
        assertEquals("panel-3", spec.slot)
        assertEquals(0.6, spec.opacity, 1e-9)
        assertTrue(spec.fill != null && spec.stroke == null, "filled and not outlined")
        val mirrored = points(decorOf(3, panel(PanelShape.LEAN_RIGHT, Area(0, 0, 3, 3)), AspectClass.SQUARE).single()).map { (1.0 - it.first) to it.second }
        assertEquals(
            points(spec).sortedBy { it.first * 10 + it.second },
            mirrored.sortedBy { it.first * 10 + it.second }
        )
    }

    /**
     * The angle to the horizontal, in degrees, of the first edge of the first polygon of the built document (from the
     * point at the left to the one at the right).
     */
    private fun angleOf(plan: LayoutPlan, format: Format, from: Int): Double {
        val template = compiled(plan)
        val built = assertIs<BuildResult.Built>(
            buildDocument(template, format, proofCampaignOf(migasol).copy.getValue("en"), migasol.tokens, exampleFonts)
        )
        val layer = built.document.layers.filterIsInstance<Layer.Shape>().first { it.slot == "panel-1" }
        val a = layer.points[from]
        val b = layer.points[1]
        return Math.toDegrees(atan2((a.y - b.y) * layer.height, (b.x - a.x) * layer.width))
    }

    @Test
    fun `on a built document the top edge of a band rises at 18 degrees in the nominal format of every shape, and the spread over the other formats of the shape is printed`() {
        for (shape in planShapes) {
            // A band 6 cells wide whose area is high enough for the angle in this shape.
            val rows = bandRows(6, shape).coerceAtLeast(2)
            val plan = basePlan.withShape(shape) { it.copy(panels = listOf(Panel(PanelShape.BAND_UP, Area(6, 0, 6, rows), Role.ACCENT, 100, true))) }
            val formats = builtInFormats().filter { layoutClassOf(it) == shape }
            // The design's angle is the one of the nominal artboard (nominalAspect: the width over the height of the
            // shape's first preset), built as a size of its own with no safe area.
            val first = builtInFormats().first { aspectClassOf(it) == shape }
            val nominal = angleOf(plan, customFormat(first.width, first.height), 0)
            assertEquals(18.0, nominal, 0.5, "${shape.word} nominal format ${first.name}")
            val spread = formats.map { it.name to angleOf(plan, it, 0) }
            println("ANGLE SPREAD ${shape.word} (area 6 by $rows): " + spread.joinToString { "${it.first} ${"%.2f".format(it.second)}" })
        }
    }

    @Test
    fun `the long edge of a corner is at 18 degrees on a built document, down to the narrow shapes`() {
        for (shape in planShapes) {
            val rows = 2
            val plan = basePlan.withShape(shape) { it.copy(panels = listOf(Panel(PanelShape.CORNER_TOP_LEFT, Area(6, 0, 3, rows), Role.ACCENT, 100, true))) }
            val first = builtInFormats().first { aspectClassOf(it) == shape }
            val nominal = customFormat(first.width, first.height)
            val r = 3 * nominalAspect(shape) * tan(Math.toRadians(18.0)) / rows
            // The long edge runs from the point on the top edge to the point on the left edge; every area here is wide
            // enough for the angle (r is at most 1).
            assertTrue(r <= 1.0, "${shape.word}: r=$r")
            assertEquals(18.0, angleOf(plan, nominal, 2), 0.5, shape.word)
        }
    }

    // ---- the rule of the band ----

    @Test
    fun `a band too flat for its area is refused with the rows it needs, and the same band one row higher is accepted`() {
        // A = 1: 12 * tan(18) / 0.7 = 5.57, so at least 6 rows.
        fun sentences(rows: Int, word: PanelShape) = checkPlan(basePlan.withShape(AspectClass.SQUARE) { it.copy(panels = listOf(Panel(word, Area(6, 0, 12, rows), Role.ACCENT, 100, true))) })
            .filter { "panel 1" in it }
        assertEquals(listOf("square panel 1: a bandUp 12 cells wide needs at least 6 rows at the design's angle; make it at least 6 high or narrower"), sentences(5, PanelShape.BAND_UP))
        assertEquals(listOf("square panel 1: a bandDown 12 cells wide needs at least 6 rows at the design's angle; make it at least 6 high or narrower"), sentences(5, PanelShape.BAND_DOWN))
        assertEquals(emptyList(), sentences(6, PanelShape.BAND_UP))
        // The landscape is 1.91 times as wide as it is high, so the same width needs 12 * 1.91 * tan(18) / 0.7 = 10.6,
        // so 11 rows.
        val landscape = checkPlan(basePlan.withShape(AspectClass.LANDSCAPE) { it.copy(panels = listOf(Panel(PanelShape.BAND_UP, Area(0, 0, 12, 10), Role.ACCENT, 100, true))) })
        assertTrue("landscape panel 1: a bandUp 12 cells wide needs at least 11 rows at the design's angle; make it at least 11 high or narrower" in landscape, landscape.toString())
    }

    @Test
    fun `for every shape and each width the line of the instructions gives, a band of the rows it names passes the rule and one row fewer is refused with those rows`() {
        val widths = listOf(4, 6, 8, 10, 12)

        for (shape in planShapes)
            for (cols in widths) {
                val rows = bandRows(cols, shape)
                val where = "${shape.word} $cols wide"
                fun problems(rows: Int) = checkPlan(basePlan.withShape(shape) { it.copy(panels = listOf(Panel(PanelShape.BAND_UP, Area(12 - cols, 0, cols, rows), Role.ACCENT, 100, true))) })
                    .filter { "needs at least" in it }
                assertEquals(null, bandProblem(shape, 1, Panel(PanelShape.BAND_UP, Area(12 - cols, 0, cols, rows), Role.ACCENT, 100, true)), where)
                assertEquals(emptyList(), problems(rows), where)

                if (rows > 1) {
                    val sentence = "${shape.word} panel 1: a bandUp $cols cells wide needs at least $rows rows at the design's angle; make it at least $rows high or narrower"
                    assertEquals(listOf(sentence), problems(rows - 1), where)
                } else {
                    // A band of one row has no row fewer: an area of no rows is refused by the area's own limits, which the
                    // band rule leaves to them.
                    assertTrue(0 !in panelAreaLimits.h, where)
                }
            }
    }

    @Test
    fun `the instructions say that a band's area is its bounding box and give the least rows of each shape for widths of 4, 6, 8, 10 and 12 columns, as the band rule works them out, in the line after the angle's`() {
        val lines = decorPromptLines
        val at = lines.indexOfFirst { it.startsWith("The design's one angle is") }
        assertTrue(at >= 0)
        val line = lines[at + 1]
        assertEquals(
            "A band's area is its bounding box, not its thickness: the band rises across the area and is as thick as what is left of the area's height. " +
                "Least rows of the area for a width of 4, 6, 8, 10 and 12 columns: skyscraper 1, 1, 1, 2, 2; tall 2, 2, 3, 3, 4; portrait 2, 3, 3, 4, 5; square 2, 3, 4, 5, 6; landscape 4, 6, 8, 9, 11; each row more makes the band one row thicker. " +
                "A plan that names another angle needs the rows the band rule gives for it.",
            line
        )
        assertEquals(1, lines.count { it.startsWith("A band's area is its bounding box") })
        // The numbers of the line are the rule's: read them back from the sentence.
        val named = Regex("(skyscraper|tall|portrait|square|landscape) ((?:\\d+, ){4}\\d+)").findAll(line).associate { it.groupValues[1] to it.groupValues[2].split(", ").map(String::toInt) }
        assertEquals(planShapes.map { it.word }, named.keys.toList())

        for (shape in planShapes)
            assertEquals(
                listOf(4, 6, 8, 10, 12).map { bandRows(it, shape) },
                named.getValue(shape.word),
                shape.word
            )

        // The instructions carry it, in the place the decoration lines have.
        assertTrue(line in planSystemPrompt())
        // The claim of the last clause: the band is as thick as the area is high less what it rises, so a row more is a
        // row thicker (a square band, 6 wide: 3 rows less 1.95).
        fun thickness(rows: Int) = decorOf(1, panel(PanelShape.BAND_UP, Area(0, 0, 6, rows)), AspectClass.SQUARE)
            .single()
            .points
            .let { (it[3].y - it[0].y) * rows }
        assertEquals(1.0, thickness(4) - thickness(3), 0.01)
        assertEquals(3 - 6 * tan(Math.toRadians(18.0)), thickness(3), 0.01)
    }

    @Test
    fun `a band behind the words, the legal line or a button's own area is let through like any device, and so is a corner and a triangle, and the words take the color of what is under it`() {
        for (word in listOf(PanelShape.BAND_UP, PanelShape.BAND_DOWN, PanelShape.CORNER_TOP_LEFT, PanelShape.CORNER_BOTTOM_RIGHT, PanelShape.TRIANGLE)) {
            val plan = basePlan.withShape(AspectClass.SQUARE) { it.copy(panels = listOf(Panel(word, Area(0, 0, 12, 12), Role.PRIMARY, 100, false))) }
            val found = checkPlan(plan)
            assertTrue(found.none { it.startsWith("square text area") || it.startsWith("square legal area") }, "${word.word}: $found")
            val square = checkNotNull(plan.layouts[AspectClass.SQUARE])
            val under = underArea("square", "text area", square, square.text.area)
            assertEquals(square.background, assertIs<Under.Measured>(under, word.word).role, "${word.word}: the ground under the device gives the color")
        }
    }

    // ---- six panels, and the two rules that count a panel over the picture ----

    @Test
    fun `six panels are accepted and seven are refused, and the schema and the instructions say six`() {
        val one = Panel(PanelShape.TRIANGLE, Area(6, 0, 2, 2), Role.ACCENT, 100, true)
        assertEquals(6, MAX_PANELS)
        assertEquals(
            emptyList(),
            checkPlan(basePlan.withShape(AspectClass.SQUARE) { it.copy(panels = List(6) { one }) })
        )
        assertEquals(
            listOf("square panels: has 7; use at most 6"),
            checkPlan(basePlan.withShape(AspectClass.SQUARE) { it.copy(panels = List(7) { one }) })
        )
        val shape = (planSchema.getValue("properties") as JsonObject).getValue("layouts") as JsonObject
        val panels = ((((shape.getValue("properties") as JsonObject).getValue("square") as JsonObject).getValue(
            "properties"
        )) as JsonObject).getValue("panels") as JsonObject
        assertEquals("6", panels.getValue("maxItems").jsonPrimitive.content)
        assertTrue("panels: 0 to 6 colored shapes" in planSystemPrompt())
        assertTrue(planSchema.getValue("required") is JsonArray)
    }

    @Test
    fun `a band over the picture is counted by the plan's cover rule as the cells of its area, and by the rule on the built document as the points it hides`() {
        // The plan-level rule: a band of 12 by 12 cells over a picture of 12 by 12 covers all of its cells.
        val whole = basePlan.withShape(AspectClass.SQUARE) { it.copy(panels = listOf(Panel(PanelShape.BAND_UP, Area(6, 0, 6, 12), Role.PRIMARY, 100, true))) }
        assertTrue(checkPlan(whole).any { "square picture: opaque panels over it cover" in it }, checkPlan(whole).toString())
        // The built document's rule: a band across the middle of the picture covers the product, which is in the middle
        // of the photograph.
        val across = basePlan.withShape(AspectClass.SQUARE) {
            it.copy(
                picture = Picture(Area(6, 0, 6, 12), PictureMask.NONE, PictureFocus.CENTER, 100),
                panels = listOf(Panel(PanelShape.BAND_UP, Area(6, 4, 6, 5), Role.PRIMARY, 100, true))
            )
        }
        val template = compiled(across)
        val found = pictureProblems(
            template,
            builtInFormats(),
            proofCampaignOf(migasol).copy.getValue("en"),
            migasol.tokens,
            exampleFonts,
            squarePictures
        )
        assertTrue(found.any { it.startsWith("square panel 1") && " covers " in it }, found.toString())
    }

    // ---- fades ----

    private val fades = mapOf(
        PanelShape.FADE_FROM_LEFT to 0.0,
        PanelShape.FADE_FROM_TOP to 90.0,
        PanelShape.FADE_FROM_RIGHT to 180.0,
        PanelShape.FADE_FROM_BOTTOM to 270.0
    )

    @Test
    fun `a fade is a rectangle with a linear fill that is solid at the named edge and to the middle and fades to nothing, at the angle the renderer runs from that edge`() {
        for ((word, angle) in fades) {
            val spec = decorOf(2, panel(word, Area(0, 0, 12, 12), Role.PRIMARY, 100, true), AspectClass.SQUARE).single()
            assertEquals(ShapeKind.RECT, spec.shape, word.word)
            assertEquals(emptyList(), spec.points, word.word)
            assertEquals(null, spec.fill!!.color, word.word)
            val gradient = spec.fill.gradient!!
            assertEquals(angle, gradient.angle, word.word)
            assertEquals(
                listOf(0.0 to 1.0, 0.5 to 1.0, 1.0 to 0.0),
                gradient.stops.map { it.offset to it.opacity },
                word.word
            )
            assertEquals(setOf("brand:primary"), gradient.stops.map { it.color }.toSet(), word.word)
            assertEquals("panel-2", spec.slot)
            assertEquals(true, spec.aboveHero)
            assertEquals(1.0, spec.opacity)
        }
    }

    /** The square of the base plan with [panel] over its picture and the words, as they are, on top of it. */
    private fun withFade(word: PanelShape, fadeArea: Area, color: Role = Role.PRIMARY, opacity: Int = 100) = basePlan.withShape(AspectClass.SQUARE) {
        it.copy(panels = listOf(Panel(word, fadeArea, color, opacity, true)))
    }

    @Test
    fun `words in the solid half of a fade over the picture are accepted and take the text color of the fade's color, the legal line and a button too`() {
        // The base square holds its words in columns 0 to 5, rows 3 to 8 (text) and 10 to 11 (legal); a fade from the
        // left across the artboard is solid to column 6.
        val plan = withFade(PanelShape.FADE_FROM_LEFT, Area(0, 0, 12, 12))
        assertEquals(emptyList(), checkPlan(plan))
        val square = compiled(plan).layouts.getValue(AspectClass.SQUARE)
        assertEquals(
            setOf("brand:onPrimary"),
            square.stacks.asSequence().flatMap { it.items }.filter { it.slot != "cta" }.map { it.style.color }.toSet()
        )
        val onInk = withFade(PanelShape.FADE_FROM_LEFT, Area(0, 0, 12, 12), Role.INK)
        assertEquals(emptyList(), checkPlan(onInk))
        assertEquals(
            setOf("brand:surface"),
            compiled(onInk)
                .layouts
                .getValue(AspectClass.SQUARE)
                .stacks
                .flatMap { it.items }
                .filter { it.slot != "cta" }
                .map { it.style.color }
                .toSet()
        )
    }

    @Test
    fun `the solid half is exact in whole cells, in each of the four directions`() {
        // The words occupy columns 0 to 5 and rows 3 to 8, the legal line columns 0 to 5 and rows 10 to 11.
        val sentence = { number: Int -> "it sits on the fading half of panel $number; keep it in the half nearest the fade's solid edge, or make the fade larger" }
        fun problems(word: PanelShape, area: Area, change: (ShapeLayout) -> ShapeLayout = { it }) =
            checkPlan(basePlan.withShape(AspectClass.SQUARE) { change(it).copy(panels = listOf(Panel(word, area, Role.PRIMARY, 100, true))) }).filter { "text area" in it || "legal area" in it }
        // From the left: the area's right edge, 6, over the fade's width: 12 is the least.
        assertEquals(emptyList(), problems(PanelShape.FADE_FROM_LEFT, Area(0, 0, 12, 12)))
        assertEquals(
            listOf("square text area: " + sentence(1), "square legal area: " + sentence(1)),
            problems(PanelShape.FADE_FROM_LEFT, Area(0, 0, 11, 12))
        )
        // From the right: the words move to the right half so that the area's left edge is 6 and the fade starts at 0.
        val right = { l: ShapeLayout -> l.copy(text = l.text.copy(area = Area(6, 3, 6, 6)), legal = LegalBlock(Area(6, 10, 6, 2)), picture = l.picture!!.copy(area = Area(0, 0, 6, 12))) }
        assertEquals(emptyList(), problems(PanelShape.FADE_FROM_RIGHT, Area(0, 0, 12, 12), right))
        assertEquals(
            listOf("square text area: " + sentence(1), "square legal area: " + sentence(1)),
            problems(PanelShape.FADE_FROM_RIGHT, Area(1, 0, 11, 12), right)
        )
        // From the top: the text's bottom edge is row 9 (rows 3 to 8) and the legal line's is 12, so the fade must be
        // 24 rows high from the top.
        assertEquals(emptyList(), problems(PanelShape.FADE_FROM_TOP, Area(0, 0, 12, 24)))
        assertEquals(
            listOf("square legal area: " + sentence(1)),
            problems(PanelShape.FADE_FROM_TOP, Area(0, 0, 12, 23))
        )
        // From the bottom: the text's top edge is row 3 and the legal line's is 10, so a fade 18 rows high, which ends
        // at row 12, holds both.
        assertEquals(emptyList(), problems(PanelShape.FADE_FROM_BOTTOM, Area(0, -6, 12, 18)))
        assertEquals(
            listOf("square text area: " + sentence(1)),
            problems(PanelShape.FADE_FROM_BOTTOM, Area(0, -4, 12, 16))
        )
    }

    @Test
    fun `a fade under words that is see-through, secondary or only partly under them is refused with the sentences of any panel, and a fade does not hold the legal line out of the safe area's rules`() {
        val both = { what: String -> listOf("square text area: $what", "square legal area: $what") }
        assertEquals(
            both("panel 1 behind it is see-through; use opacity 100 there"),
            checkPlan(withFade(PanelShape.FADE_FROM_LEFT, Area(0, 0, 12, 12), opacity = 80)).filter { "panel" in it }
        )
        assertEquals(
            both("panel 1 behind it is secondary, which has no text color; use primary, accent, surface or ink"),
            checkPlan(withFade(PanelShape.FADE_FROM_LEFT, Area(0, 0, 12, 12), Role.SECONDARY))
        )
        assertEquals(
            both("panel 1 crosses it; the panel must cover all of the area or none of it: widen it to hold the whole area, or slide it along its edge until it clears the area; leave it out only as a last resort"),
            checkPlan(withFade(PanelShape.FADE_FROM_LEFT, Area(3, 0, 9, 12)))
        )
    }

    @Test
    fun `a fade under words that is drawn before the picture leaves the words on the picture`() {
        val plan = basePlan.withShape(AspectClass.SQUARE) { it.copy(picture = it.picture!!.copy(area = Area(0, 0, 12, 12)), panels = listOf(Panel(PanelShape.FADE_FROM_LEFT, Area(0, 0, 12, 12), Role.PRIMARY, 100, false))) }
        val found = checkPlan(plan)
        assertTrue("square text area: it sits on the picture; move it, or put an opaque panel over the picture behind it" in found, found.toString())
    }

    @Test
    fun `a fade counts as covering the picture only over the first 60 percent of its length from its solid edge`() {
        fun cover(width: Int) = checkPlan(basePlan.withShape(AspectClass.SQUARE) {
            it.copy(
                picture = it.picture!!.copy(area = Area(0, 0, 12, 12)),
                panels = listOf(Panel(PanelShape.FADE_FROM_LEFT, Area(0, 0, width, 12), Role.PRIMARY, 100, true)),
                text = it.text.copy(area = Area(0, 3, 5, 6)),
                legal = LegalBlock(Area(0, 10, 5, 2))
            )
        })

        // Width 10: the cells whose center is within 6 columns are columns 0 to 5, half of the picture, which is the
        // most allowed.
        assertEquals(emptyList(), cover(10))
        // Width 11: within 6.6 columns are columns 0 to 6, 7 of 12, 58 percent.
        assertEquals(listOf("square picture: opaque panels over it cover 58 percent of it; keep that to 50 or less"), cover(11))

        // The same fade from the top, bottom and right.
        fun coverOf(word: PanelShape, area: Area) = checkPlan(basePlan.withShape(AspectClass.SQUARE) {
            it.copy(
                picture = it.picture!!.copy(area = Area(0, 0, 12, 12)),
                panels = listOf(Panel(word, area, Role.PRIMARY, 100, true)),
                text = it.text.copy(area = Area(0, 0, 0 + 5, 6)),
                legal = LegalBlock(Area(0, 10, 5, 2))
            )
        }).filter { "picture:" in it }

        assertEquals(
            listOf("square picture: opaque panels over it cover 58 percent of it; keep that to 50 or less"),
            coverOf(PanelShape.FADE_FROM_RIGHT, Area(1, 0, 11, 12))
        )
        assertEquals(
            listOf("square picture: opaque panels over it cover 58 percent of it; keep that to 50 or less"),
            coverOf(PanelShape.FADE_FROM_TOP, Area(0, 0, 12, 11))
        )
    }

    @Test
    fun `the rule on the built document reads a fade's opacity at each point, so only the solid part of a fade over the product counts`() {
        // The product lies in columns 7 to 10 of the base square's picture (columns 6 to 11). A fade from the left over
        // columns 6 to 11 is at least 80 percent opaque to 6 + 3.6 = 9.6.
        val over = withFade(PanelShape.FADE_FROM_LEFT, Area(6, 0, 6, 12))
        val hidden = pictureProblems(
            compiled(over),
            builtInFormats(),
            proofCampaignOf(migasol).copy.getValue("en"),
            migasol.tokens,
            exampleFonts,
            squarePictures
        )
        assertTrue(hidden.any { it.startsWith("square panel 1") && "of the product" in it }, hidden.toString())
        // A fade from the left that ends before the product starts leaves it whole.
        val clear = withFade(PanelShape.FADE_FROM_LEFT, Area(6, 0, 1, 12))
        val whole = pictureProblems(
            compiled(clear),
            builtInFormats(),
            proofCampaignOf(migasol).copy.getValue("en"),
            migasol.tokens,
            exampleFonts,
            squarePictures
        )
        assertEquals(emptyList(), whole.filter { it.startsWith("square panel 1") })
    }

    /**
     * A full-bleed plan: the picture over the whole artboard, a tint over it, and a fade
     * under the words.
     */
    private fun fullBleedPlan(fadeWidth: Int): LayoutPlan {
        fun layout(shape: AspectClass, text: Area, legal: Area, fade: Panel, picture: Area = Area(0, 0, 12, 12)) = basePlan.layouts[shape]!!.copy(
            panels = listOf(Panel(PanelShape.RECT, picture, Role.PRIMARY, 50, true), fade),
            picture = Picture(picture, PictureMask.NONE, PictureFocus.CENTER, 100),
            text = TextBlock(text, TextAlign.LEFT, TextValign.MIDDLE, HeadlineSize.REGULAR, EyebrowCase.UPPER),
            legal = LegalBlock(legal),
            badge = null
        )
        val fromBottom = Panel(PanelShape.FADE_FROM_BOTTOM, Area(0, 0, 12, 12), Role.PRIMARY, 100, true)
        val tallFromBottom = Panel(PanelShape.FADE_FROM_BOTTOM, Area(0, -4, 12, 16), Role.PRIMARY, 100, true)
        val fromLeft = Panel(PanelShape.FADE_FROM_LEFT, Area(0, 0, fadeWidth, 12), Role.PRIMARY, 100, true)

        return basePlan.copy(
            name = "Full bleed fade", type = PlanType.FULLBLEED,
            layouts = PlanLayouts(
                skyscraper = layout(AspectClass.SKYSCRAPER, Area(0, 6, 12, 4), Area(0, 10, 12, 2), fromBottom),
                tall = layout(AspectClass.TALL, Area(0, 5, 12, 5), Area(0, 10, 12, 2), tallFromBottom),
                portrait = layout(AspectClass.PORTRAIT, Area(0, 6, 12, 4), Area(0, 10, 12, 2), fromBottom),
                square = layout(AspectClass.SQUARE, Area(0, 2, 5, 8), Area(0, 10, 5, 2), fromLeft),
                landscape = layout(AspectClass.LANDSCAPE, Area(0, 2, 5, 8), Area(0, 10, 5, 2), fromLeft)
            )
        )
    }

    @Test
    fun `a full-bleed plan with the picture over the whole artboard, a tint at 50 and a fade under the words compiles and passes the proof in all five shapes`() = runBlocking {
        val plan = fullBleedPlan(12)
        val template = compiled(plan)
        assertEquals(emptyList(), templateProblems(template))
        val proof = proveTemplate(template, proofCampaignOf(migasol))
        assertEquals(emptyList(), proof.problems)
        // A fade 12 wide counts 7 of 12 columns of the picture (58 percent) in the square and the landscape: over the
        // limit of 50, which a fade 10 wide meets.
        val found12 = checkPlan(plan).filter { "picture:" in it }
        assertTrue("square picture: opaque panels over it cover 58 percent of it; keep that to 50 or less" in found12 && "landscape picture: opaque panels over it cover 58 percent of it; keep that to 50 or less" in found12, found12.toString())
        assertEquals(emptyList(), checkPlan(fullBleedPlan(10)).filter { it.startsWith("square picture:") || it.startsWith("landscape picture:") })
        val found = pictureProblems(template, builtInFormats(), proofCampaignOf(migasol).copy.getValue("en"), migasol.tokens, exampleFonts, squarePictures)
        println("FULL BLEED on the seeded pack shot, fade 12 wide: " + found)
    }

    // ---- outlines and arcs ----

    private val outlines = mapOf(
        PanelShape.RECT_OUTLINE to PanelShape.RECT,
        PanelShape.ROUNDED_OUTLINE to PanelShape.ROUNDED,
        PanelShape.TRIANGLE_OUTLINE to PanelShape.TRIANGLE,
        PanelShape.BAND_UP_OUTLINE to PanelShape.BAND_UP,
        PanelShape.BAND_DOWN_OUTLINE to PanelShape.BAND_DOWN
    )

    @Test
    fun `an outline is the filled word's own shape, points and corner radius with no fill and a stroke of the ring's width in the color`() {
        for ((outline, filled) in outlines) {
            val line = decorShapesOrPlain(outline)
            val solid = decorShapesOrPlain(filled)
            assertEquals(solid.shape, line.shape, outline.word)
            assertEquals(solid.points, line.points, outline.word)
            assertEquals(solid.cornerRadius, line.cornerRadius, outline.word)
            assertEquals(solid.box, line.box, outline.word)
            assertEquals(null, line.fill, outline.word)
            assertEquals("brand:accent", line.stroke!!.color, outline.word)
            assertEquals(RING_WIDTH, line.stroke.width, outline.word)
            assertEquals("0.012u", line.stroke.width, outline.word)
            assertEquals(1.0, line.opacity, outline.word)
            assertEquals(true, line.aboveHero, outline.word)
        }
    }

    /**
     * The one shape a word compiles to, by [decorShapes] for a decoration word and by the plan compiler for a plain
     * rect or rounded panel.
     */
    private fun decorShapesOrPlain(word: PanelShape): ShapeSpec {
        val plan = basePlan.withShape(AspectClass.SQUARE) { it.copy(panels = listOf(panel(word).copy(area = Area(6, 0, 6, 6)))) }
        return compiled(plan).layouts.getValue(AspectClass.SQUARE).shapes.single()
    }

    @Test
    fun `an outline over the picture covers none of it, by the plan's rule and by the rule on the built document, where the filled shape does`() {
        fun plan(word: PanelShape) = basePlan.withShape(AspectClass.SQUARE) {
            it.copy(
                picture = Picture(Area(6, 0, 6, 12), PictureMask.NONE, PictureFocus.CENTER, 100),
                panels = listOf(Panel(word, Area(6, 0, 6, 12), Role.PRIMARY, 100, true))
            )
        }

        for ((outline, filled) in outlines) {
            assertEquals(emptyList(), checkPlan(plan(outline)).filter { "picture:" in it }, outline.word)
            // The band words need a taller area than 6 by 12 allows for the plan's other checks, and the plain rect or
            // rounded one counts as it always did.
            assertTrue(
                checkPlan(plan(filled)).any { "square picture: opaque panels over it cover 100 percent of it" in it },
                filled.word
            )
            val built = pictureProblems(
                compiled(plan(outline)),
                builtInFormats(),
                proofCampaignOf(migasol).copy.getValue("en"),
                migasol.tokens,
                exampleFonts,
                squarePictures
            )
            // The outline is laid across the product on purpose, to show that it covers none of it; the line rule's own
            // sentence (PlanLineRuleTest) is another finding.
            assertEquals(
                emptyList(),
                built.filter { it.startsWith("square panel 1") && " its line crosses " !in it },
                outline.word
            )
        }

        // The control: the same pack shot with the filled word does give a finding on the built document.
        val control = pictureProblems(
            compiled(plan(PanelShape.RECT)),
            builtInFormats(),
            proofCampaignOf(migasol).copy.getValue("en"),
            migasol.tokens,
            exampleFonts,
            squarePictures
        )
        assertTrue(control.any { it.startsWith("square panel 1") && " covers " in it }, control.toString())
    }

    @Test
    fun `an outline or the arcs behind the words, the legal line or a button's own area is let through like any device, and the words take the color of what is under it`() {
        for (word in outlines.keys + PanelShape.ARCS) {
            val plan = basePlan.withShape(AspectClass.SQUARE) { it.copy(panels = listOf(Panel(word, Area(0, 0, 12, 12), Role.PRIMARY, 100, false))) }
            val found = checkPlan(plan)
            assertTrue(found.none { it.startsWith("square text area") || it.startsWith("square legal area") }, "${word.word}: $found")
            val square = checkNotNull(plan.layouts[AspectClass.SQUARE])
            val under = underArea("square", "text area", square, square.text.area)
            assertEquals(square.background, assertIs<Under.Measured>(under, word.word).role, "${word.word}: the ground under the device gives the color")
        }
    }

    @Test
    fun `a band outline is held to the rule of the band, with its own word in the sentence`() {
        val found = checkPlan(basePlan.withShape(AspectClass.SQUARE) { it.copy(panels = listOf(Panel(PanelShape.BAND_UP_OUTLINE, Area(6, 0, 12, 5), Role.ACCENT, 100, true))) })
        assertTrue("square panel 1: a bandUpOutline 12 cells wide needs at least 6 rows at the design's angle; make it at least 6 high or narrower" in found, found.toString())
        assertTrue(checkPlan(basePlan.withShape(AspectClass.SQUARE) { it.copy(panels = listOf(Panel(PanelShape.BAND_DOWN_OUTLINE, Area(6, 0, 12, 5), Role.ACCENT, 100, true))) }).any { "a bandDownOutline 12 cells wide" in it })
    }

    @Test
    fun `the arcs are three ellipses of one center at 100, 72 and 44 percent of the largest circle, with no fill, the ring's line and the slots and names the decoration words give`() {
        val specs = decorOf(3, Panel(PanelShape.ARCS, Area(6, 2, 6, 8), Role.SECONDARY, 100, true), AspectClass.SQUARE)
        assertEquals(listOf("panel-3", "panel-3-arc2", "panel-3-arc3"), specs.map { it.slot })
        assertEquals(listOf("Panel 3", "Panel 3 arc 2", "Panel 3 arc 3"), specs.map { it.name })
        assertEquals(
            setOf(ShapeKind.ELLIPSE),
            specs.map { it.shape }.toSet()
        )
        assertEquals(listOf(null, null, null), specs.map { it.fill })
        assertEquals(setOf("brand:secondary" to "0.012u"), specs.map { it.stroke!!.color to it.stroke.width }.toSet())
        assertEquals(listOf(1.0, 1.0, 1.0), specs.map { it.box.aspect })
        assertEquals(listOf(true, true, true), specs.map { it.aboveHero })
        // x = 6 + 6 * (1 - s) / 2 twelfths of the width and y = 2 + 8 * (1 - s) / 2 twelfths of the height, w = 6 s, h
        // = 8 s.
        assertEquals(listOf("0.5w", "0.57w", "0.64w"), specs.map { it.box.x })
        assertEquals(listOf("0.166667h", "0.26h", "0.353333h"), specs.map { it.box.y })
        assertEquals(listOf("0.5w", "0.36w", "0.22w"), specs.map { it.box.w })
        assertEquals(listOf("0.666667h", "0.48h", "0.293333h"), specs.map { it.box.h })
    }

    @Test
    fun `on a built document the three arcs share a center within half a pixel and their widths are in the ratio 100 to 72 to 44, in every size of every shape`() {
        for (shape in planShapes) {
            val plan = basePlan.withShape(shape) { it.copy(panels = listOf(Panel(PanelShape.ARCS, Area(6, 0, 6, 2), Role.ACCENT, 100, true))) }

            for (format in builtInFormats().filter { layoutClassOf(it) == shape }) {
                val built = assertIs<BuildResult.Built>(buildDocument(compiled(plan), format, proofCampaignOf(migasol).copy.getValue("en"), migasol.tokens, exampleFonts))
                val layers = built.document.layers.filterIsInstance<Layer.Shape>().filter { it.slot?.startsWith("panel-1") == true }
                assertEquals(3, layers.size, "${shape.word} ${format.name}")
                val centers = layers.map { (it.x + it.width / 2) to (it.y + it.height / 2) }

                for (c in centers) {
                    assertEquals(centers[0].first, c.first, 0.5, "${shape.word} ${format.name} x")
                    assertEquals(centers[0].second, c.second, 0.5, "${shape.word} ${format.name} y")
                }

                for (layer in layers)
                    assertEquals(layer.width, layer.height, 0.5, "${shape.word} ${format.name} each is a circle")

                assertEquals(0.72, layers[1].width / layers[0].width, 0.002, "${shape.word} ${format.name}")
                assertEquals(0.44, layers[2].width / layers[0].width, 0.002, "${shape.word} ${format.name}")
            }
        }
    }

    @Test
    fun `arcs cost one panel of the six, so five other panels beside them are accepted and six are not`() {
        val one = Panel(PanelShape.TRIANGLE, Area(6, 0, 2, 2), Role.ACCENT, 100, true)
        val arcs = Panel(PanelShape.ARCS, Area(8, 0, 4, 4), Role.ACCENT, 100, true)
        assertEquals(
            emptyList(),
            checkPlan(basePlan.withShape(AspectClass.SQUARE) { it.copy(panels = List(5) { one } + arcs) })
        )
        assertEquals(
            listOf("square panels: has 7; use at most 6"),
            checkPlan(basePlan.withShape(AspectClass.SQUARE) { it.copy(panels = List(6) { one } + arcs) })
        )
    }

    // ---- the framed picture ----

    private fun framedHero(background: Role) = compiled(
        basePlan.withShape(AspectClass.SQUARE) {
            it.copy(background = background, panels = emptyList(), button = it.button.copy(color = if (background == Role.ACCENT) FillRole.PRIMARY else FillRole.ACCENT), picture = it.picture!!.copy(mask = PictureMask.FRAMED))
        }
    ).layouts.getValue(AspectClass.SQUARE).hero!!

    @Test
    fun `a framed picture is the whole rectangle with a border of sixteen thousandths of the shorter side plus 2px, in the surface color and in ink where the background is surface`() {
        for (background in listOf(Role.PRIMARY, Role.ACCENT, Role.INK)) {
            val hero = framedHero(background)
            assertEquals(null, hero.mask, "$background mask")
            assertEquals(null, hero.box.aspect, "$background box")
            assertEquals("brand:surface", hero.stroke!!.color, background.name)
            assertEquals("0.016u + 2px", hero.stroke.width, background.name)
        }

        val onSurface = framedHero(Role.SURFACE)
        assertEquals(null, onSurface.mask)
        assertEquals("brand:ink", onSurface.stroke!!.color)
        assertEquals("0.016u + 2px", onSurface.stroke.width)
        assertEquals(FRAME_WIDTH, onSurface.stroke.width)
    }

    @Test
    fun `on a built document the border of a framed picture is sixteen thousandths of the shorter side plus 2 pixels, in every size, and the other masks have the borders they had`() {
        val plan = basePlan.withShape(AspectClass.SQUARE) { it.copy(background = Role.ACCENT, panels = emptyList(), button = it.button.copy(color = FillRole.PRIMARY), picture = it.picture!!.copy(mask = PictureMask.FRAMED)) }

        for (format in builtInFormats().filter { aspectClassOf(it) == AspectClass.SQUARE }) {
            val built = assertIs<BuildResult.Built>(
                buildDocument(
                    compiled(plan),
                    format,
                    proofCampaignOf(migasol).copy.getValue("en"),
                    migasol.tokens,
                    exampleFonts
                )
            )
            val hero = built.document.layers.filterIsInstance<Layer.Image>().single { it.slot == "hero" }
            assertEquals(null, hero.mask, format.name)
            assertEquals(0.016 * minOf(format.width, format.height) + 2, hero.stroke!!.width, 0.01, format.name)
        }

        val plain = basePlan.withShape(AspectClass.SQUARE) { it.copy(picture = it.picture!!.copy(mask = PictureMask.NONE)) }
        val built = assertIs<BuildResult.Built>(buildDocument(compiled(plain), builtInFormats().first { aspectClassOf(it) == AspectClass.SQUARE }, proofCampaignOf(migasol).copy.getValue("en"), migasol.tokens, exampleFonts))
        assertEquals(null, built.document.layers.filterIsInstance<Layer.Image>().single { it.slot == "hero" }.stroke)
    }

    @Test
    fun `a framed picture of the seeded pack shot passes the picture rules in the five shapes`() {
        val plan = readPlan(decorPlanFiles.last())
        with(plan.layouts) { for (layout in listOf(skyscraper, tall, portrait, square, landscape)) assertEquals(PictureMask.FRAMED, layout.picture!!.mask) }
        val template = compiled(plan)
        assertEquals(
            emptyList(),
            pictureProblems(
                template,
                builtInFormats(),
                proofCampaignOf(migasol).copy.getValue("en"),
                migasol.tokens,
                exampleFonts,
                squarePictures
            )
        )
    }

    // ---- the plans written by hand ----

    @Test
    fun `every hand-written decoration plan passes every check, compiles, passes the proof and the picture rules on the seeded pack shot`() = runBlocking {
        for (file in decorPlanFiles) {
            val plan = readPlan(file)
            assertEquals(emptyList(), checkPlan(plan), file)
            val template = compiled(plan)
            assertEquals(emptyList(), templateProblems(template), file)
            val proof = proveTemplate(template, proofCampaignOf(migasol))
            assertEquals(emptyList(), proof.problems, file)
            assertEquals(
                emptyList(),
                pictureProblems(
                    template,
                    builtInFormats(),
                    proofCampaignOf(migasol).copy.getValue("en"),
                    migasol.tokens,
                    exampleFonts,
                    squarePictures
                ),
                file
            )
            assertTrue(
                plan.layouts.square.panels.size >= 4 || plan.layouts.tall.panels.size >= 4,
                "$file uses several panels"
            )
        }
    }
}
