package io.github.clacy44.creative.pipeline.template.plan.codec

import io.github.clacy44.creative.pipeline.generate.gemini.geminiPlanSchema
import io.github.clacy44.creative.pipeline.generate.openai.openAiPlanSchema
import io.github.clacy44.creative.pipeline.template.plan.compiler.goodPlanFiles
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.storyShapeOf
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.prompt.PROMPT_VERSION
import io.github.clacy44.creative.pipeline.template.plan.prompt.planSystemPrompt
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_STORY_ROWS
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The story's photograph rows (LayoutPlan.storyRows): a stored plan may carry them, a plan that does not carry them
 * keeps its bytes, and a model's plain answer neither carries them nor is asked for them.
 */
class PlanStoryRowsCodecTest {
    private val plain: LayoutPlan = readPlan(goodPlanFiles.first())
    private val plainKeys = "name, idea, type, layouts, headlineAccent, typeSet, banners, angle"

    @Test
    fun `a plan without story rows is written without the key, so a stored plan keeps its bytes and its digest`() {
        assertEquals(null, plain.storyRows)
        assertFalse("storyRows" in encodePlan(plain))
        assertEquals(encodePlan(plain), encodePlan(plain.copy(storyRows = null)))
    }

    @Test
    fun `a stored plan with story rows is read back as it was and written again as it was written`() {
        val stored = plain.copy(storyRows = 6)
        val written = encodePlan(stored)

        assertTrue("\"storyRows\":6" in written, written.takeLast(60))

        val read = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(written, PlanForm.STORED)).value
        assertEquals(stored, read)
        assertEquals(written, encodePlan(read))
    }

    @Test
    fun `a plain answer that holds the key is refused as an unknown key and the sentence leaves it out of the keys`() {
        val written = encodePlan(plain.copy(storyRows = 5))
        val refused = assertIs<PlanResult.Refused>(decodePlan(written))

        assertEquals(listOf("Not valid layout data: the top level has the key \"storyRows\", which is not one of: $plainKeys."), refused.problems)
    }

    @Test
    fun `a stored plan with nought story rows is read back as it was, written as it was, and compiles a template with no story`() {
        val stored = plain.copy(storyRows = 0)
        val written = encodePlan(stored)

        assertTrue("\"storyRows\":0" in written, written.takeLast(60))
        assertEquals(stored, assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(written, PlanForm.STORED)).value)
        assertEquals(null, storyShapeOf(stored.layouts.tall, stored.storyRows))
    }

    @Test
    fun `the rules allow nought to six rows and refuse any other count`() {
        for (rows in 0..MAX_STORY_ROWS)
            assertEquals(emptyList(), checkPlan(plain.copy(storyRows = rows)), "rows $rows")

        for (rows in listOf(-1, MAX_STORY_ROWS + 1))
            assertEquals(listOf("storyRows: $rows is not allowed; use 0 to $MAX_STORY_ROWS"), checkPlan(plain.copy(storyRows = rows)), "rows $rows")
    }

    @Test
    fun `no schema and no prompt of a plain plan request states the key, and the prompt keeps its version`() {
        for (text in listOf(planSchemaText, geminiPlanSchema().toString(), openAiPlanSchema().toString(), planSystemPrompt()))
            assertFalse("storyrows" in text.lowercase(), text.take(80))

        assertEquals(23, PROMPT_VERSION)
    }
}
