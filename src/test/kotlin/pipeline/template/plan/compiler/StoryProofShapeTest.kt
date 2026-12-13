package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLogo
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofCampaign
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofFault
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

/**
 * The shape a fault at the story is filed under (PlanProof.kt asks the template for the class of a size, as the engine
 * does): the story of a plan expanded from an art direction is built as a tall size, the story of a plan with no direction
 * as the square size that remains inside the covered bands.
 */
@Tag("slow")
class StoryProofShapeTest {
    private val story = builtInFormats().first { it.id == "story" }

    /** The campaign of the second example brand whose legal line is required, so that a logo over it is a fault, not a note. */
    private val required: ProofCampaign = proofCampaignOf(larkwell).let { base ->
        val copy = base.copy.mapValues { it.value.copy(legalRequired = true) }

        ProofCampaign(base.tokens, base.fonts, base.locales, base.customFormats, copy)
    }

    private fun storyFaultsIn(plan: LayoutPlan): List<ProofFault> = runBlocking {
        proveTemplate(compiled(plan), required).faults.filter { it.sentence.startsWith("${story.name} ${story.width}") }
    }

    private fun storyFaultsOf(plan: LayoutPlan, shape: AspectClass): List<ProofFault> =
        storyFaultsIn(plan.withShape(shape) { it.copy(logo = PlanLogo(LogoCorner.BOTTOM_LEFT, LogoSize.LARGE)) })

    @Test
    fun `a fault at the story of a directed plan is filed under tall`() {
        val plan = expandedPlanOf(referenceDirections.first())

        // The legal line of an upright size follows the button, so a logo no longer lies over it and no placement of the logo is a fault at the story
        // of this plan: the fault is made with the words' column three cells wide, which the headline's longest word is wider than (the plan rules
        // refuse such a column and are not asked here: the proof is).
        val narrow = plan.withShape(AspectClass.TALL) { it.copy(text = it.text.copy(area = it.text.area.copy(w = 3))) }
        val faults = storyFaultsIn(narrow)

        assertEquals(emptyList<ProofFault>(), storyFaultsIn(plan), "the same plan with its own words' column has no fault at the story")
        assertTrue(faults.isNotEmpty(), "a word of the headline wider than the words' column is a fault at the story")
        assertEquals(setOf<AspectClass?>(AspectClass.TALL), faults.map { it.shape }.toSet())
        assertTrue(faults.all { "(tall, " in it.sentence }, faults.toString())
    }

    @Test
    fun `a fault at the story of a plan with no direction is filed under square`() {
        assertNull(basePlan.direction)

        val faults = storyFaultsOf(basePlan, AspectClass.SQUARE)

        assertTrue(faults.isNotEmpty(), "the logo over the legal line is a fault at the story")
        assertEquals(setOf<AspectClass?>(AspectClass.SQUARE), faults.map { it.shape }.toSet())
        assertTrue(faults.all { "(square, " in it.sentence }, faults.toString())
    }
}
