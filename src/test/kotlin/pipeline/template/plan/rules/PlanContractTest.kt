package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.isDecor
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.word
import io.github.clacy44.creative.pipeline.template.plan.compiler.fittingTypeSets
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.MARK_WORDS
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMark
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMarkSlot
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.concept.conceptsFor
import io.github.clacy44.creative.pipeline.template.plan.mend.CorrectedPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.prompt.PROMPT_VERSION
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val FREE_WINDOW_COLS = 4

private const val FREE_WINDOW_ROWS = 4

/**
 * The contract the type sets, the texture marks and the corrections are built on: the new words are read, checked and
 * compiled, and a plan that does not use them is as it was.
 */
class PlanContractTest {
    private val marks = listOf(
        PanelShape.DOTS,
        PanelShape.HATCH,
        PanelShape.PERFORATION,
        PanelShape.BARCODE,
        PanelShape.RAYS,
        PanelShape.RULE,
        PanelShape.CORNER_MARKS,
        PanelShape.CHEVRONS,
        PanelShape.BRUSH
    )
    private val leans = listOf(PanelShape.LEAN_RIGHT, PanelShape.LEAN_LEFT)

    /**
     * The first window of [FREE_WINDOW_COLS] by [FREE_WINDOW_ROWS] cells that shares no cell with the words, the legal line, the button or the
     * badge of [layout].
     */
    private fun freeWindow(layout: ShapeLayout): Area {
        val taken = listOfNotNull(layout.text.area, layout.legal.area, layout.button.area, layout.badge?.area)
        return (0..GRID - FREE_WINDOW_ROWS).flatMap { y -> (0..GRID - FREE_WINDOW_COLS).map { x -> Area(x, y, FREE_WINDOW_COLS, FREE_WINDOW_ROWS) } }.first { window -> taken.none { it.shares(window) } }
    }

    /**
     * The example plan in the poster type set with nine marks over the words and the picture and two leans in free
     * places, one panel of each new word.
     */
    private val markedPlan: LayoutPlan by lazy {
        val shapes = planShapes
        val plan = marks.chunked(2).foldIndexed(basePlan.copy(typeSet = TypeSet.POSTER)) { i, changed, pair ->
            changed.withShape(shapes[i]) { layout ->
                val picture = checkNotNull(layout.picture).area
                layout.copy(panels = layout.panels + listOfNotNull(
                    Panel(pair[0], layout.text.area, Role.ACCENT, 100, false),
                    pair.getOrNull(1)?.let { Panel(it, picture, Role.PRIMARY, 100, true) }
                ))
            }
        }
        plan.withShape(AspectClass.LANDSCAPE) { layout ->
            layout.copy(panels = layout.panels + leans.mapIndexed { i, word -> Panel(word, freeWindow(layout).let { if (i == 0) it else it.copy(x = 8) }, Role.ACCENT, 100, false) })
        }
    }

    @Test
    fun `a plan in the poster type set with one panel of each new word is read, passes the written rules and compiles to the shapes of the plan without them, then the marks`() {
        assertEquals(marks + leans, planShapes.flatMap { shape -> checkNotNull(markedPlan.layouts[shape]).panels.map { it.shape } }.filter { it in marks + leans })
        val text = encodePlan(markedPlan)
        assertTrue("\"typeSet\":\"poster\"" in text.replace(" ", "").replace("\n", ""), "the type set is written")
        val read = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(text)).value
        assertEquals(markedPlan, read)
        assertEquals(emptyList(), checkPlan(read))
        val withMarks = compiled(read)
        val without = compiled(read.copy(layouts = basePlan.layouts))

        for ((shape, layout) in without.layouts) {
            val marked = withMarks.layouts.getValue(shape)
            // The shapes of the plan without them come first and are the same; what follows is only the small shapes of
            // the marks and the leans.
            assertEquals(layout.shapes, marked.shapes.take(layout.shapes.size), "${shape.word}: the shapes of the panels that were there")
            assertTrue(marked.shapes.drop(layout.shapes.size).all { isMarkSlot(it.slot) || it.slot.matches(Regex("panel-\\d+")) }, "${shape.word}: what is added is marks and leans")
            assertEquals(layout.hero, marked.hero, shape.word)
            assertEquals(layout.stacks, marked.stacks, "${shape.word}: the columns of words, boxes included")
        }

        assertTrue(
            withMarks.layouts.values.sumOf { it.shapes.size } > without.layouts.values.sumOf { it.shapes.size },
            "the marks are drawn"
        )
    }

    @Test
    fun `every new word is a decoration word, and only the nine marks are marks`() {
        for (word in marks + leans)
            assertTrue(word.isDecor, word.word)

        assertEquals(marks.toSet(), PanelShape.entries.filter { it.isMark }.toSet())
        assertEquals(MARK_WORDS, marks.toSet())
    }

    @Test
    fun `a classic plan is written without the type set and a plan without the key reads as classic`() {
        assertEquals(TypeSet.CLASSIC, basePlan.typeSet)
        assertFalse("typeSet" in encodePlan(basePlan))
        assertFalse("typeSet" in encodePlan(basePlan.copy(typeSet = TypeSet.CLASSIC)))
        assertTrue("typeSet" in encodePlan(basePlan.copy(typeSet = TypeSet.CAPS)))
        assertEquals(
            listOf("classic", "poster", "editorial", "kicker", "caps", "script"),
            TypeSet.serializer().descriptor.let { d -> (0 until d.elementsCount).map { d.getElementName(it) } }
        )
    }

    @Test
    fun `a plan that passes is not corrected, every type set fits the example campaign, the concepts are given type sets and the version is 18`() {
        assertEquals(CorrectedPlan(plan = basePlan, mends = emptyList()), mendPlan(basePlan))
        assertEquals(18, PROMPT_VERSION)
        assertEquals(TypeSet.entries, fittingTypeSets(checkNotNull(builtInTemplate("arch")), proofCampaignOf(migasol)))
        // The concepts are no longer classic: each candidate is given a type set of its own (the first slice that gives
        // concepts type sets).
        assertTrue(conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens).none { it.typeSet == TypeSet.CLASSIC })
    }
}
