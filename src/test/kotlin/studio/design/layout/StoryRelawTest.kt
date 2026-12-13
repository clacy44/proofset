package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.fill.FilledPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.FittedPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.wordsCases
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * The story's law decided again, through the judgment of a fill itself ([filledJudgment]), wherever the tall class's photograph is drawn with another pair than the one the law read: after the clearing of
 * the full photographs gave the tall class another window, and after the picture stage's fit gave it another focus and zoom. A law that is not asked again leaves a story that was judged for a picture that is
 * not the one drawn; each test fails when the call that asks it again is taken out.
 */
@Tag("slow")
class StoryRelawTest {
    @TempDir
    lateinit var dir: Path

    private val case = wordsCases().first { it.brand.id == "migasol" }

    private fun accepted(plan: LayoutPlan) = AcceptedPlan(plan, assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "story-relaw")).value)

    /** [plan] with the tall class's photograph set on another focus. */
    private fun refocused(plan: LayoutPlan, focus: PictureFocus): LayoutPlan {
        val tall = plan.layouts.tall
        val picture = checkNotNull(tall.picture) { "the tall class has a photograph" }

        return plan.copy(layouts = plan.layouts.copy(tall = tall.copy(picture = picture.copy(focus = focus))))
    }

    /** A focus the plan's tall photograph does not have. */
    private fun otherFocus(plan: LayoutPlan): PictureFocus = if (plan.layouts.tall.picture?.focus == PictureFocus.RIGHT) PictureFocus.LEFT else PictureFocus.RIGHT

    private fun fakeFill(accepted: AcceptedPlan, sentence: String) = FilledPlan(accepted, listOf(AspectClass.TALL), listOf(Mend(AspectClass.TALL, MendKind.FILL, sentence)), emptyList())

    @Test
    fun `a clearing that gives the tall class another window has the story's law asked again by the judgment of the fill, and its mend stands in place of the words' story mend`() = runBlocking {
        val app = layoutApp(dir, ScriptedGemini { _, _, _ -> modelReply("") })
        val judging = app.judgingOf(case.brand.tokens, case.copy, case.pictures)
        val cleared = accepted(refocused(case.given.plan, otherFocus(case.given.plan)))
        val asked = mutableListOf<AcceptedPlan>()

        judging.design.corrections = Corrections(
            lawWords = { words, _ -> fakeFill(words, "A fake fill.") },
            lawStory = { plan, _ ->
                asked += plan

                FilledPlan(plan, emptyList(), listOf(Mend(null, MendKind.FILL, "A fake story.")), emptyList())
            },
            fullClear = { _, _, _, _, _, _ -> fakeFill(cleared, "A fake clearing.") }
        )

        val judgment = filledJudgment(judging.design, judging.plan, case.given, judging.look, null, emptyList(), true)

        assertTrue(asked.isNotEmpty(), "the law is asked again for the window the clearing gave")
        assertEquals(cleared.plan.layouts.tall.picture, asked.first().plan.layouts.tall.picture, "the law reads the plan as it is drawn")

        if (judgment != null)
            assertTrue("A fake story." in judgment.mends.map { mend -> mend.sentence }, "the law's own mend is told")

        Unit
    }

    @Test
    fun `a fit that gives the tall class another focus after the law has run has the story's law asked again on the plan as it is drawn`() = runBlocking {
        val app = layoutApp(dir, ScriptedGemini { _, _, _ -> modelReply("") })
        val judging = app.judgingOf(case.brand.tokens, case.copy, case.pictures)
        val asked = mutableListOf<AcceptedPlan>()
        var fittedPicture = case.given.plan.layouts.tall.picture

        judging.design.corrections = Corrections(
            lawWords = { words, _ -> fakeFill(words, "A fake fill.") },
            lawStory = { plan, _ ->
                asked += plan

                FilledPlan(plan, emptyList(), listOf(Mend(null, MendKind.FILL, "A fake story.")), emptyList())
            },
            fullClear = { plan, _, _, _, _, _ -> FilledPlan(plan, emptyList(), emptyList(), emptyList()) },
            fit = { plan, formats, content, tokens, fonts, facts ->
                val real = fitPlan(plan, formats, content, tokens, fonts, facts)
                val moved = accepted(refocused(real.accepted.plan, otherFocus(case.given.plan)))
                fittedPicture = moved.plan.layouts.tall.picture

                FittedPlan(moved, real.shapes, real.mends)
            }
        )

        filledJudgment(judging.design, judging.plan, case.given, judging.look, null, emptyList(), true)

        assertNotNull(fittedPicture)
        assertTrue(asked.any { it.plan.layouts.tall.picture == fittedPicture }, "the law is asked again for the pair the fit gave the tall class")
    }
}
