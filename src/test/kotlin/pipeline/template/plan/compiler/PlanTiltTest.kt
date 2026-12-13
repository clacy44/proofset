package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.ItemSpec
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.decodeTemplate
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.Expansion
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.law.headlineTiltsIn
import io.github.clacy44.creative.pipeline.template.plan.direct.model.HeadlineTilt
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.model.loudStyles
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.templateProblems
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The headline's tilt, from the direction's word to the template: asked for in every class but the strip, and written only when it is asked for. */
class PlanTiltTest {
    private val reference = referenceDirections.first { it.style == Style.GEOMETRIC }

    private fun expansionWith(style: Style, tilt: HeadlineTilt): Expansion {
        val answer = reference.answer
        val direction = answer.direction.copy(style = style, type = answer.direction.type.copy(tilt = tilt))

        return expandDirection(direction, DirectionCampaign(answer.name, answer.idea, familyOf(reference)))
    }

    private fun planWith(tilt: HeadlineTilt, style: Style = Style.GEOMETRIC): LayoutPlan = expansionWith(style, tilt).plan

    private fun compiled(plan: LayoutPlan): Template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "made-test")).value

    private fun items(layout: ClassLayout): List<ItemSpec> = layout.stacks.flatMap { it.items }

    private fun headlineOf(layout: ClassLayout): ItemSpec = items(layout).single { it.slot == "headline" }

    @Test
    fun `a tilted geometric plan asks for the tilt in the headline of all six classes but the strip, in the story, and in no other item`() {
        val template = compiled(planWith(HeadlineTilt.TILTED))

        assertEquals(AspectClass.entries.size, template.layouts.size)

        for ((shape, layout) in template.layouts) {
            assertEquals(shape != AspectClass.STRIP, headlineOf(layout).style.tilt, shape.toString())
            assertTrue(items(layout).filter { it.slot != "headline" }.none { it.style.tilt }, shape.toString())
        }

        assertEquals(6, template.layouts.count { (_, layout) -> headlineOf(layout).style.tilt })

        val story = assertNotNull(template.story, "a directed plan with a tall layout has a story")
        assertTrue(headlineOf(story).style.tilt, "the story")
    }

    @Test
    fun `a level plan asks for the tilt nowhere, and its bytes have no tilt key`() {
        val template = compiled(planWith(HeadlineTilt.LEVEL))

        assertTrue((template.layouts.values + listOfNotNull(template.story)).none { layout -> items(layout).any { it.style.tilt } })
        assertFalse("tilt" in encodeTemplate(template))
        assertEquals(encodeTemplate(compiled(expandedPlanOf(reference).let { it.copy(direction = it.direction?.copy(style = Style.GEOMETRIC)) })), encodeTemplate(template))
    }

    @Test
    fun `a tilted template writes the key and nothing else of the level one changes, and it reads back as it was written`() {
        val level = encodeTemplate(compiled(planWith(HeadlineTilt.LEVEL)))
        val template = compiled(planWith(HeadlineTilt.TILTED))
        val tilted = encodeTemplate(template)
        val key = Regex(",\\s*\"tilt\": true")

        assertEquals(7, key.findAll(tilted).count(), "six classes and the story write the key, and the strip does not")
        assertEquals(level, tilted.replace(key, ""), "removing the key gives the level template, byte for byte")
        assertEquals(template, decodeTemplate(tilted))
    }

    @Test
    fun `the tilt is asked for only in a class that is not the strip, and only when the direction says tilted`() {
        for (shape in AspectClass.entries) {
            assertEquals(shape != AspectClass.STRIP, headlineTiltsIn(shape, HeadlineTilt.TILTED), shape.toString())
            assertFalse(headlineTiltsIn(shape, HeadlineTilt.LEVEL), shape.toString())
        }
    }

    @Test
    fun `a template whose eyebrow asks for the tilt is refused, because only the headline may tilt`() {
        val template = compiled(planWith(HeadlineTilt.TILTED))
        val square = template.layouts.getValue(AspectClass.SQUARE)
        val stacks = square.stacks.map { stack ->
            stack.copy(items = stack.items.map { if (it.slot == "eyebrow") it.copy(style = it.style.copy(tilt = true)) else it })
        }
        val refused = templateProblems(template.copy(layouts = template.layouts + (AspectClass.SQUARE to square.copy(stacks = stacks))))

        assertTrue(refused.any { it.endsWith("eyebrow: only the headline may tilt") }, refused.toString())
        assertEquals(emptyList(), templateProblems(template))
    }

    @Test
    fun `a direction of a quiet style that writes tilted is compiled level and says so in the notes, and a loud style tilts and says nothing`() {
        for (style in Style.entries) {
            val expansion = expansionWith(style, HeadlineTilt.TILTED)
            val template = compiled(expansion.plan)
            val tilted = template.layouts.count { (_, layout) -> headlineOf(layout).style.tilt }
            val said = expansion.notes.filter { it.sentence.startsWith("The headline stands level") }

            if (style in loudStyles) {
                assertEquals(6, tilted, style.toString())
                assertEquals(emptyList(), said, style.toString())
            } else {
                assertEquals(0, tilted, style.toString())
                assertEquals(listOf("The headline stands level: the ${style.directionWord()} style does not tilt."), said.map { it.sentence }, style.toString())
                assertFalse("tilt" in encodeTemplate(template), style.toString())
            }
        }

        assertEquals(emptyList(), expansionWith(Style.MINIMAL, HeadlineTilt.LEVEL).notes.filter { it.sentence.startsWith("The headline stands level") })
    }

    @Test
    fun `a direction with no style that writes tilted is compiled level, with the note that names no style`() {
        val answer = reference.answer
        val direction = answer.direction.copy(style = null, type = answer.direction.type.copy(tilt = HeadlineTilt.TILTED))
        val expansion = expandDirection(direction, DirectionCampaign(answer.name, answer.idea, familyOf(reference)))

        assertEquals(0, compiled(expansion.plan).layouts.count { (_, layout) -> headlineOf(layout).style.tilt })
        assertTrue(expansion.notes.any { it.sentence == "The headline stands level: no style is named, and only the bold and geometric styles tilt." })
    }
}
