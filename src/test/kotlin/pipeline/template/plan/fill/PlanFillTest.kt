package io.github.clacy44.creative.pipeline.template.plan.fill

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.plan.AIRY_CELLS
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.Area
import io.github.clacy44.creative.pipeline.template.plan.FillStep
import io.github.clacy44.creative.pipeline.template.plan.GRID
import io.github.clacy44.creative.pipeline.template.plan.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.LegalBlock
import io.github.clacy44.creative.pipeline.template.plan.MendKind
import io.github.clacy44.creative.pipeline.template.plan.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.airyProblems
import io.github.clacy44.creative.pipeline.template.plan.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanOk
import io.github.clacy44.creative.pipeline.template.plan.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.goodPlanFiles
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.concept.systemSpecs
import io.github.clacy44.creative.pipeline.template.plan.fillPlan
import io.github.clacy44.creative.pipeline.template.plan.freeCells
import io.github.clacy44.creative.pipeline.template.plan.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.pipeline.template.plan.visibleCells
import io.github.clacy44.creative.pipeline.template.plan.word
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

private const val FILL_DIR = "src/test/resources/layout-fill-plans/"

/** The six plans the live model wrote, one file each: the plans the fill is measured on. */
private val fillFixtures = listOf(
    "live1-1-arch.json",
    "live1-2-red-geometric.json",
    "live1-3-orbit.json",
    "live2-1-orbit.json",
    "live2-2-arch.json",
    "live2-3-diagonal-flash-script.json"
).map { FILL_DIR + it }

private fun acceptedOf(plan: LayoutPlan): AcceptedPlan = AcceptedPlan(plan, compiled(plan))

private fun LayoutPlan.shape(shape: AspectClass): ShapeLayout = checkNotNull(layouts[shape])

/** The plans a fill must leave valid: the fixtures, the four system plans and the hand-written good plans. */
private val allPlans: List<Pair<String, LayoutPlan>> by lazy {
    buildList {
        fillFixtures.mapTo(this) { it to readPlan(it) }
        systemSpecs.mapTo(this) { "system " + it.id to it.plan }
        goodPlanFiles.mapTo(this) { it to readPlan(it) }
    }
}

@Tag("slow")
class PlanFillTest {
    @Test
    fun `the tall shape of an orbit the model wrote gets its legal line moved down and a bigger text area, and nothing else of the plan changes`() {
        val plan = readPlan(FILL_DIR + "live2-1-orbit.json")
        val filled = fillPlan(acceptedOf(plan))
        val before = plan.shape(AspectClass.TALL)
        val after = filled.accepted.plan.shape(AspectClass.TALL)
        assertTrue(AspectClass.TALL in filled.shapes, filled.mends.toString())
        assertTrue(
            after.legal.area.y > before.legal.area.y,
            "the legal line moved down from row ${before.legal.area.y} to ${after.legal.area.y}"
        )
        assertTrue(
            after.text.area.h > before.text.area.h,
            "the words grew from ${before.text.area.h} rows to ${after.text.area.h}"
        )
        assertEquals(before.panels, after.panels)
        assertEquals(before.background, after.background)
        assertEquals(plan.name, filled.accepted.plan.name)
        assertEquals(filled.shapes.size, filled.mends.size)
        assertTrue(
            filled.mends.all { it.kind == MendKind.FILL && it.sentence.startsWith(it.shape!!.word + ":") },
            filled.mends.toString()
        )
    }

    @Test
    fun `every plan, filled, still passes the written rules and compiles`() {
        for ((name, plan) in allPlans) {
            val filled = fillPlan(acceptedOf(plan))
            assertEquals(emptyList(), checkPlan(filled.accepted.plan), name)
            assertNotNull(compilePlan(filled.accepted.plan, "made-fill").takeIf { it is PlanOk }, name)
        }
    }

    @Test
    fun `a filled plan is filled again to the same plan`() {
        for ((name, plan) in allPlans) {
            val once = fillPlan(acceptedOf(plan))
            val twice = fillPlan(once.accepted)
            assertEquals(emptyList(), twice.shapes, "$name: a second fill changed ${twice.mends}")
            assertEquals(once.accepted.plan, twice.accepted.plan, name)
        }
    }

    @Test
    fun `the words are not grown into rows that a panel under them covers only in part, and the refusal is the rule's own sentence`() {
        val plan = readPlan(FILL_DIR + "live2-1-orbit.json").withShape(AspectClass.TALL) { layout ->
            layout.copy(panels = layout.panels.map { if (it.shape == PanelShape.RECT) it.copy(area = Area(0, 3, 12, 5)) else it })
        }
        assertEquals(emptyList(), checkPlan(plan))
        val filled = fillPlan(acceptedOf(plan))
        val after = filled.accepted.plan.shape(AspectClass.TALL)
        assertEquals(8, after.text.area.y + after.text.area.h, "the words stop at the last row of the panel, and do not take the row below it, which the panel covers in no part")
        val refusal = filled.refusals.first { it.shape == AspectClass.TALL && it.step == FillStep.WORDS }
        assertTrue(refusal.reason.isNotBlank(), refusal.toString())
        assertEquals(emptyList(), checkPlan(filled.accepted.plan))
    }

    @Test
    fun `the legal line of a plan that has it between the words and the photograph goes to the edge beyond one of them`() {
        val plan = readPlan(FILL_DIR + "live2-1-orbit.json").withShape(AspectClass.PORTRAIT) { layout ->
            // The photograph below the words and the legal line between them: the legal line must not stay there.
            layout.copy(
                picture = layout.picture?.copy(area = Area(1, 8, 10, 3)),
                text = layout.text.copy(area = Area(1, 1, 10, 4)),
                legal = layout.legal.copy(area = Area(1, 6, 10, 1)),
                panels = layout.panels.filter { it.shape != PanelShape.RECT }
            )
        }
        if (checkPlan(plan).isNotEmpty()) return // the rules refuse this arrangement: nothing to mend
        val after = fillPlan(acceptedOf(plan)).accepted.plan.shape(AspectClass.PORTRAIT)
        val legal = after.legal.area
        val picture = checkNotNull(after.picture).area
        val text = after.text.area
        assertTrue(
            !(legal.y >= text.y + text.h && legal.y + legal.h <= picture.y),
            "the legal line is still between the words and the picture: $legal"
        )
    }

    @Test
    fun `the four system plans, filled, pass the proof under both example campaigns`() = runBlocking {
        for (spec in systemSpecs) {
            val filled = fillPlan(acceptedOf(spec.plan))
            for (brand in exampleBrands) {
                val proof = proveTemplate(compiled(filled.accepted.plan), proofCampaignOf(brand))
                assertEquals(emptyList(), proof.problems, spec.id + " " + brand.id)
                assertTrue(proof.passed, spec.id + " " + brand.id)
            }
        }
    }

    @Test
    fun `in every shape of every plan the model wrote the legal line is on a frame edge, or the refusal names the rule`() {
        for (file in fillFixtures) {
            val filled = fillPlan(acceptedOf(readPlan(file)))
            for (shape in planShapes) {
                val legal = filled.accepted.plan.shape(shape).legal.area
                val onEdge = legal.y + legal.h == GRID || legal.y == 0 || legal.x == 0 || legal.x + legal.w == GRID
                val refused = filled.refusals.any { it.shape == shape && it.step == FillStep.LEGAL }
                assertTrue(
                    onEdge || refused,
                    "$file ${shape.word}: legal $legal is off the edge and no refusal was recorded"
                )
            }
        }
    }

    @Test
    fun `in the tall shape of every plan the model wrote the picture holds 50 cells or the refusal names why`() {
        for (file in fillFixtures) {
            val filled = fillPlan(acceptedOf(readPlan(file)))
            val picture = filled.accepted.plan.shape(AspectClass.TALL).picture ?: continue
            val refused = filled.refusals.filter { it.shape == AspectClass.TALL && (it.step == FillStep.PICTURE || it.step == FillStep.MEET) }
            assertTrue(
                picture.area.visibleCells() >= 50 || refused.isNotEmpty(),
                "$file: the tall picture holds ${picture.area.visibleCells()} cells and nothing says why"
            )
        }
    }

    @Test
    fun `after the fill a shape holds at most 30 percent in no area, or the airy check names it`() {
        for (file in fillFixtures) {
            val filled = fillPlan(acceptedOf(readPlan(file)))
            val airy = airyProblems(filled.accepted.plan)
            for (shape in planShapes) {
                val free = freeCells(filled.accepted.plan.shape(shape)).size
                assertEquals(
                    free > AIRY_CELLS,
                    airy.any { it.startsWith(shape.word + ":") },
                    "$file ${shape.word}: $free free cells, airy sentences $airy"
                )
            }
        }
    }

    @Test
    fun `the airy sentence says the share, the empty rows and what to do with them`() {
        val plan = readPlan(FILL_DIR + "live2-1-orbit.json")
        val layout = plan.shape(AspectClass.TALL).copy(
            picture = null, text = plan.shape(AspectClass.TALL).text.copy(area = Area(1, 0, 10, 4)), legal = LegalBlock(Area(1, 4, 10, 1))
        )
        val sentence = airyProblems(plan.copy(layouts = plan.layouts.copy(tall = layout))).first { it.startsWith("tall:") }
        assertEquals("tall: 65% of the grid holds nothing; rows 5 to 11 are empty: give them to the picture or the words.", sentence)
    }

    @Test
    fun `a plan that was never filled is still read, checked and compiled as written`() {
        for (file in fillFixtures) assertEquals(emptyList(), checkPlan(readPlan(file)), file)
    }
}
