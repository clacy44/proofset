package io.github.clacy44.creative.pipeline.template.plan.variety

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.concept.conceptsFor
import io.github.clacy44.creative.pipeline.template.plan.concept.systemSpecs
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonIcon
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.TextAlign
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** What the variety mend sets in an answer so that the candidates of a request differ by construction. */
class VarietyMendTest {
    private val concepts = conceptsFor(3, PictureKind.PRODUCT, migasol.tokens)
    private val first = concepts.first()
    private val third = concepts.last()

    private fun builtIn(id: String): LayoutPlan = checkNotNull(builtInPlan(id)) { "the built-in plan $id is on file" }

    private fun LayoutPlan.square(change: (ShapeLayout) -> ShapeLayout) = copy(layouts = layouts.copy(square = change(layouts.square)))

    @Test
    fun `every shape gets the stance's alignment, logo corner and button, and the plan gets the concept's type set`() {
        val stance = checkNotNull(first.stance)
        val start = builtIn("arch").copy(typeSet = TypeSet.entries.first { it != first.typeSet })
        val mended = mendVariety(start, first).plan

        assertEquals(first.typeSet, mended.typeSet)

        for (shape in planShapes) {
            val layout = checkNotNull(mended.layouts[shape])

            assertEquals(stance.align.getValue(shape), layout.text.align, shape.word)
            assertEquals(stance.buttonShape, layout.button.shape, shape.word)
            assertEquals(stance.buttonIcon, layout.button.icon, shape.word)
            assertEquals(start.layouts[shape]?.button?.area, layout.button.area, "the button's area stays in ${shape.word}")
            assertEquals(start.layouts[shape]?.button?.color, layout.button.color, "the button's color stays in ${shape.word}")
        }
    }

    @Test
    fun `the logo is set to the stance's corner, except in a shape where the corner's cell lies inside the picture`() {
        val stance = checkNotNull(first.stance)
        val start = builtIn("arch").square { layout ->
            layout.copy(
                picture = layout.picture?.copy(area = Area(0, 0, 6, 12)),
                logo = layout.logo.copy(place = LogoCorner.BOTTOM_RIGHT)
            )
        }
        val mended = mendVariety(start, first).plan

        assertEquals(LogoCorner.TOP_LEFT, stance.logo, "the premise: the first position has its logo at the top left")
        assertEquals(LogoCorner.BOTTOM_RIGHT, mended.layouts.square.logo.place, "the cell (0, 0) is inside the picture, so the model's place stays")
        assertEquals(stance.logo, mended.layouts.landscape.logo.place)
    }

    @Test
    fun `the picture's tone is the stance's in a shape that has a picture, and a stance with no tone leaves it`() {
        val stance = checkNotNull(third.stance)
        val tone = assertNotNull(stance.tone, "the premise: a product on its own backdrop has a tone for the third position")
        val toned = mendVariety(builtIn("orbit"), third).plan

        for (shape in planShapes)
            toned.layouts[shape]?.picture?.let { assertEquals(tone, it.tone, shape.word) }

        val freed = mendVariety(builtIn("orbit"), third.copy(stance = stance.copy(tone = null))).plan
        val original = builtIn("orbit")

        for (shape in planShapes)
            assertEquals(original.layouts[shape]?.picture?.tone, freed.layouts[shape]?.picture?.tone, shape.word)
    }

    @Test
    fun `each shape that changed is told in a mend of its own, and the type set in one with no shape`() {
        val settled = mendVariety(builtIn("arch"), first).plan.copy(typeSet = first.typeSet)
        val start = settled.square { layout ->
            layout.copy(
                text = layout.text.copy(align = TextAlign.RIGHT),
                logo = layout.logo.copy(place = LogoCorner.TOP_RIGHT),
                button = layout.button.copy(shape = ButtonShape.SQUARE, icon = ButtonIcon.NONE),
                picture = layout.picture?.copy(area = Area(6, 0, 6, 12), tone = PictureTone.NONE)
            )
        }
        val other = TypeSet.entries.first { it != first.typeSet }
        val corrected = mendVariety(start.copy(typeSet = other), first)
        val shaped = corrected.mends.filter { it.shape != null }
        val typed = corrected.mends.filter { it.shape == null }

        assertEquals(listOf(AspectClass.SQUARE), shaped.map { it.shape })
        assertEquals("square: the studio set the words' alignment to left, the logo to topLeft and the button to pill with an arrow, as this candidate's concept asks.", shaped.single().sentence)
        assertTrue(corrected.mends.all { it.kind == MendKind.VARIETY })
        assertEquals(1, typed.size)
        assertTrue(typed.single().sentence.startsWith("The studio set the type set to "), typed.single().sentence)
    }

    @Test
    fun `a plan that already has everything is not changed, and is told of nothing`() {
        val once = mendVariety(builtIn("diagonal"), concepts[1])
        val again = mendVariety(once.plan, concepts[1])

        assertTrue(once.mends.isNotEmpty(), "the premise: the built-in plan is not the stance")
        assertEquals(once.plan, again.plan)
        assertEquals(emptyList(), again.mends)
    }

    @Test
    fun `a concept with no stance leaves the plan as it is`() {
        val plan = builtIn("arch")
        val corrected = mendVariety(plan, first.copy(stance = null))

        assertEquals(plan, corrected.plan)
        assertEquals(emptyList(), corrected.mends)
    }

    @Test
    fun `a candidate that carries a system keeps its system's button, and has the alignment and the logo of its position`() {
        val withSystem: PlanConcept = conceptsFor(2, PictureKind.PRODUCT, migasol.tokens, systems = systemSpecs)
            .first { it.system != null }
        val stance = checkNotNull(withSystem.stance)
        val start = builtIn("diagonal")
        val mended = mendVariety(start, withSystem).plan

        for (shape in planShapes) {
            val layout = checkNotNull(mended.layouts[shape])

            assertEquals(start.layouts[shape]?.button?.shape, layout.button.shape, "the button's shape is the plan's own in ${shape.word}")
            assertEquals(start.layouts[shape]?.button?.icon, layout.button.icon, "the button's icon is the plan's own in ${shape.word}")
            assertEquals(stance.align.getValue(shape), layout.text.align, shape.word)
        }
    }
}
