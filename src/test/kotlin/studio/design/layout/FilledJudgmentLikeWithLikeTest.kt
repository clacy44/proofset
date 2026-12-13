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
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * The guard of a fill ([filledJudgment]) holds the filled plan, after the picture judging, against the plan as it was after the same
 * judging: a line that the judging leaves out of a size is left out of both, so the fill is not refused for it, and the story's fields
 * that the fill carries are kept.
 */
@Tag("slow")
class FilledJudgmentLikeWithLikeTest {
    @TempDir
    lateinit var dir: Path

    private val case = wordsCases().first { it.name == "ref-3-flash migasol photograph" }

    /** The line the picture judging leaves out of a size that is not the story, which the plan as written keeps. */
    private val judgedAway = "large-mobile-banner left out eyebrow"

    private fun accepted(plan: LayoutPlan): AcceptedPlan {
        val template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "like-with-like")).value

        return AcceptedPlan(plan, template)
    }

    /**
     * [plan] as the picture judging of this test leaves it: in the kicker type set, which leaves the eyebrow
     * out of the large mobile banner.
     */
    private fun judgedAs(plan: LayoutPlan): AcceptedPlan = accepted(plan.copy(typeSet = TypeSet.KICKER))

    @Test
    fun `a line the judging leaves out of a size is left out of the plan as it was too, so the fill is kept`() = runBlocking {
        val app = layoutApp(dir, ScriptedGemini { _, _, _ -> modelReply("") })
        val judging = app.judgingOf(case.brand.tokens, case.copy, case.pictures)
        val storied = accepted(case.given.plan.copy(storyLogoScale = 0.8))
        val format = judging.formats.first { it.id == "large-mobile-banner" }

        judging.design.corrections = Corrections(
            lawWords = { _, _ ->
                FilledPlan(storied, listOf(AspectClass.TALL), listOf(Mend(null, MendKind.FILL, "A fake story.")), emptyList())
            },
            lawStory = { plan, _ ->
                val storied = accepted(plan.plan.copy(storyLogoScale = 0.8))

                FilledPlan(storied, emptyList(), listOf(Mend(null, MendKind.FILL, "A fake story.")), emptyList())
            },
            fullClear = { plan, _, _, _, _, _ -> FilledPlan(plan, emptyList(), emptyList(), emptyList()) },
            fit = { plan, formats, content, tokens, fonts, facts ->
                val real = fitPlan(plan, formats, content, tokens, fonts, facts)

                FittedPlan(judgedAs(real.accepted.plan), real.shapes, real.mends)
            }
        )

        val written = leftOutOf(case.given.template, listOf(format), judging.plan)
        val judged = leftOutOf(judgedAs(case.given.plan).template, listOf(format), judging.plan)

        assertFalse(judgedAway in written, "positive control: the plan as written keeps the line")
        assertTrue(judgedAway in judged, "positive control: the judging leaves the line out")

        val kept = assertNotNull(
            filledJudgment(judging.design, judging.plan, case.given, judging.look, null, emptyList(), true),
            "the fill is kept: the line is left out of the plan as it was after the same judging"
        )

        assertEquals(0.8, kept.judgment.accepted.plan.storyLogoScale, "the story's field is kept")
        assertTrue("A fake story." in kept.mends.map { it.sentence }, "the fill's mend is told")
    }
}
