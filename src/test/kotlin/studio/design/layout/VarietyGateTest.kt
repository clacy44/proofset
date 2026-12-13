package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.word
import io.github.clacy44.creative.pipeline.template.plan.concept.wordsOfMotif
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.unsplit
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * The variety gate of a request: an answer is mended to its candidate's stance, refused
 * when the picture is not where the stance puts it or the motif is not drawn, and refused when it looks like a design made
 * earlier for the campaign, once, and saved as alike when it still does. Every answer is built from the stance of the
 * candidate that asks ([adaptedTo]) and changes one thing; no model is asked.
 */
@Tag("slow")
class VarietyGateTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `an answer that follows its candidate's stance passes, is mended to the stance and the job says so`() = testApplication {
        val scripted = ScriptedGemini { _, input, _ -> answerOf(adaptedTo(recordedPlanOf(conceptOf(input)), input)) }
        val app = layoutApp(dir, scripted, stances = true)
        app.unsplit()
        application { studioModule(app) }

        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))

        assertEquals(JobStatus.SUCCEEDED, job.status, whyNot(job))
        assertEquals(1, scripted.calls.get(), job.events("layoutRefused").map { it.problems() }.toString())
        val mended = job.events("layoutMended").single()
        val kinds = mended.data!!.getValue("mends").jsonArray.map { it.jsonObject.getValue("kind").jsonPrimitive.content }

        assertTrue("variety" in kinds, kinds.toString())
        assertTrue(mended.data.getValue("sentences").jsonArray.any { "as this candidate's concept asks" in it.jsonPrimitive.content })
        assertEquals(false, job.events("layoutSaved").single().data!!.getValue("alikeEarlier").jsonPrimitive.boolean)
    }

    @Test
    fun `an answer that puts the picture elsewhere than the stance is refused with the place sentence, and the repair carries it`() = testApplication {
        val repairs = AtomicReference<String>()
        val scripted = ScriptedGemini { _, input, _ ->
            val right = adaptedTo(recordedPlanOf(conceptOf(input)), input)

            if (isRepair(input)) {
                repairs.set(input)
                answerOf(right)
            } else
                answerOf(right.copy(layouts = right.layouts.with(AspectClass.SQUARE, right.layouts.square.mirrored(across = true))))
        }
        val app = layoutApp(dir, scripted, stances = true)
        app.unsplit()
        application { studioModule(app) }

        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))

        assertEquals(JobStatus.SUCCEEDED, job.status, whyNot(job))
        assertEquals(2, scripted.calls.get())
        val refused = job.events("layoutRefused").single()
        val sentence = refused.problems().single { it.startsWith("square layout: this candidate's picture is ") }

        assertEquals("concept", refused.data!!.getValue("stage").jsonPrimitive.content)
        assertTrue("(its position)" in sentence, sentence)
        assertTrue(sentence in repairs.get(), "the repair says it")
    }

    @Test
    fun `an answer that draws none of its motif's panels is refused with the motif sentence`() = testApplication {
        val scripted = ScriptedGemini { _, input, _ ->
            val right = adaptedTo(recordedPlanOf(conceptOf(input)), input)
            val words = wordsOfMotif(motifOfInput(input)).toSet()
            val bare = planShapes.fold(right.layouts) { all, shape ->
                all.with(shape, all.of(shape).let { it.copy(panels = it.panels.filter { panel -> panel.shape.word !in words }) })
            }

            answerOf(if (isRepair(input)) right else right.copy(layouts = bare))
        }
        val app = layoutApp(dir, scripted, stances = true)
        app.unsplit()
        application { studioModule(app) }

        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))

        assertEquals(JobStatus.SUCCEEDED, job.status, whyNot(job))
        val refused = job.events("layoutRefused").single()

        assertTrue(refused.problems().all { " motif: this candidate's motif is " in it }, refused.problems().toString())
        assertEquals(3, refused.problems().size)
    }

    @Test
    fun `a plan alike a design made earlier for the campaign is asked once to differ, and saved as alike when it still is, and the first to pass is never refused`() = testApplication {
        val repairs = AtomicReference<String>()
        val scripted = ScriptedGemini { _, input, _ ->
            if (isRepair(input))
                repairs.set(input)

            stanceAnswer(input)
        }
        val app = layoutApp(dir, scripted, stances = true)
        app.unsplit()
        application { studioModule(app) }

        val first = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))

        assertEquals(JobStatus.SUCCEEDED, first.status, whyNot(first))
        assertTrue(first.events("layoutRefused").isEmpty(), "the first candidate to pass is not refused for likeness: " + whyNot(first))
        val saved = first.events("layoutSaved").single()

        assertFalse(saved.data!!.getValue("alikeEarlier").jsonPrimitive.boolean)

        val twin = app.twinCampaign()
        app.madeFor(saved.data.getValue("layoutId").jsonPrimitive.content, twin)
        val calls = scripted.calls.get()
        val later = app.awaitJob(client.startLayouts(twin, "{\"count\":1}"))

        assertEquals(JobStatus.SUCCEEDED, later.status, whyNot(later))
        val refused = later.events("layoutRefused").single()

        assertEquals("concept", refused.data!!.getValue("stage").jsonPrimitive.content)
        assertTrue(refused.problems().all { "it looks like a design already made for this campaign" in it }, refused.problems().toString())
        assertTrue(refused.problems().first() in repairs.get(), "the repair carries the sentence")
        assertEquals(2, scripted.calls.get() - calls, "one answer and the one repair")
        val kept = later.events("layoutSaved").single()

        assertEquals(2, kept.number("attempts"))
        assertTrue(kept.data!!.getValue("alikeEarlier").jsonPrimitive.boolean, "the design that stayed alike is saved, never lost")
    }
}
