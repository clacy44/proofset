package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.expandedPlanOf
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.fill.FilledPlan
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsMeter
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * The story's law decided again where the clearing of the full photographs gave the tall class another window (ThenCleared.kt): the plan's story fields were decided in a window that is no longer
 * drawn, so they are reset and the law reads the plan as it is drawn; where the tall class's window is as it was the fill is left as it is.
 */
class ThenStoriedTest {
    private val meter = WordsMeter { _, _ -> emptyList() }
    private val plans = referenceDirections.map { expandedPlanOf(it) }.filter { it.direction != null }

    private fun accepted(plan: LayoutPlan) = AcceptedPlan(plan, assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "then-storied")).value)

    private val storyMend = Mend(null, MendKind.FILL, "The story gives the photograph 6 rows, not 4, so that the window follows the copy.")
    private val classMend = Mend(AspectClass.SQUARE, MendKind.FILL, "The square gives the photograph 6 cells, not 7, so that the headline reaches its size.")

    @Test
    fun `a clearing that gave the tall class another window has the story decided again on the plan as it is drawn, with the story's mends replaced`() {
        val was = plans.first()
        val other = assertNotNull(plans.firstOrNull { it.layouts.tall.picture != was.layouts.tall.picture }, "positive control: two references lay the tall photograph differently")
        val stale = other.copy(storyRows = 6, storyAtFoot = true)
        val filled = FilledPlan(accepted(stale), listOf(AspectClass.TALL), listOf(storyMend, classMend), emptyList())
        var asked: LayoutPlan? = null
        val decided = filled.thenStoried(
            { plan, _ ->
                asked = plan.plan
                FilledPlan(plan, emptyList(), listOf(Mend(null, MendKind.FILL, "The story sets its photograph so that the product stands whole below the band the apps cover.")), emptyList())
            },
            meter,
            was.layouts.tall
        )

        assertEquals(listOf(null, null, null, null), listOf(asked?.storyRows, asked?.storyCrop, asked?.storyLogoScale, asked?.takeIf { it.storyAtFoot || it.storyAtTop }), "the law reads the plan with its story fields reset")
        assertEquals(listOf(classMend.sentence, "The story sets its photograph so that the product stands whole below the band the apps cover."), decided.mends.map { it.sentence }, "the words' story mend is replaced, the class's kept")
    }

    @Test
    fun `a clearing that left the tall class's window as it was leaves the fill as it is`() {
        val plan = plans.first()
        val filled = FilledPlan(accepted(plan.copy(storyRows = 6)), emptyList(), listOf(storyMend), emptyList())
        val decided = filled.thenStoried({ _, _ -> error("the law is not asked") }, meter, plan.layouts.tall)

        assertSame(filled, decided)
        assertTrue(decided.mends.contains(storyMend))
    }
}
