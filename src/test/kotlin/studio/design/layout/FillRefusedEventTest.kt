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
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** The job's log of a fill that the guard turned away: one event with the reason in plain words, and none for a fill that is kept. */
@Tag("slow")
class FillRefusedEventTest {
    @TempDir
    lateinit var dir: Path

    private val case = wordsCases().first { it.name == "ref-3-flash migasol photograph" }

    private fun accepted(plan: LayoutPlan): AcceptedPlan {
        val template = (compilePlan(plan, "fill-refused") as PlanResult.Ok<Template>).value

        return AcceptedPlan(plan, template)
    }

    /** [plan] in the kicker type set, which leaves the eyebrow out of the large mobile banner. */
    private fun kicked(plan: LayoutPlan): AcceptedPlan = accepted(plan.copy(typeSet = TypeSet.KICKER))

    /**
     * The judge's fill is a plan with the story's logo drawn smaller. The picture judging of the filled plan, or of every plan when
     * [alike] is true, leaves the eyebrow out of the large mobile banner: the plan as it was keeps it, unless the judging does it to both.
     */
    private fun fakes(judging: StoryJudging, alike: Boolean) {
        val storied = accepted(case.given.plan.copy(storyLogoScale = 0.8))
        val filled = FilledPlan(storied, listOf(AspectClass.TALL), listOf(Mend(null, MendKind.FILL, "A fake fill.")), emptyList())

        judging.design.corrections = Corrections(
            lawWords = { _, _ -> filled },
            lawStory = { _, _ -> filled },
            fullClear = { plan, _, _, _, _, _ -> FilledPlan(plan, emptyList(), emptyList(), emptyList()) },
            fit = { plan, formats, content, tokens, fonts, facts ->
                val real = fitPlan(plan, formats, content, tokens, fonts, facts)
                val drops = alike || real.accepted.plan.storyLogoScale != null

                FittedPlan(if (drops) kicked(real.accepted.plan) else real.accepted, real.shapes, real.mends)
            }
        )
    }

    private suspend fun judge(judging: StoryJudging, id: String): Judged =
        judging.design.judge.judgePlan(judging.jobContext, judging.plan, 0, id, case.given.plan, emptyList(), null, judging.look, true)

    private fun refusedEvents(judging: StoryJudging) = judging.live.snapshot().events.filter { it.type == "layoutFillRefused" }

    @Test
    fun `a fill the guard turns away is told once in the job's log with its first reason`() = runBlocking {
        val app = layoutApp(dir, ScriptedGemini { _, _, _ -> modelReply("") })
        val judging = app.judgingOf(case.brand.tokens, case.copy, case.pictures)
        fakes(judging, alike = false)

        val judged = judge(judging, "fill-refused")
        val events = refusedEvents(judging)
        val reason = "it would leave out the eyebrow at the large mobile banner"

        assertTrue("A fake fill." !in judged.mends.map { it.sentence }, "positive control: the fill is not in the judged plan")
        assertEquals(1, events.size, "one event: ${events.map { it.message }}")
        val sentence = "The studio's fill of ${case.given.plan.name} was not taken, so the layout stays as first written: $reason."

        assertEquals(sentence, events.single().message)
    }

    @Test
    fun `a fill that is kept tells no refusal`() = runBlocking {
        val app = layoutApp(dir, ScriptedGemini { _, _, _ -> modelReply("") })
        val judging = app.judgingOf(case.brand.tokens, case.copy, case.pictures)
        fakes(judging, alike = true)

        val judged = judge(judging, "fill-kept")

        assertTrue("A fake fill." in judged.mends.map { it.sentence }, "positive control: the fill is in the judged plan")
        assertEquals(emptyList(), refusedEvents(judging).map { it.message })
    }
}
