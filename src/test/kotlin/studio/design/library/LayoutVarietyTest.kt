package io.github.clacy44.creative.studio.design.library

import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.fit.enlargeToSizeFloor
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.mend.MendedPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.design.layout.Corrections
import io.github.clacy44.creative.studio.design.layout.LAST_CALL_LANDING
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import io.github.clacy44.creative.studio.design.layout.events
import io.github.clacy44.creative.studio.design.layout.layoutApp
import io.github.clacy44.creative.studio.design.layout.modelReply
import io.github.clacy44.creative.studio.design.layout.noAiry
import io.github.clacy44.creative.studio.design.layout.noFill
import io.github.clacy44.creative.studio.design.layout.noSmallHeadline
import io.github.clacy44.creative.studio.design.layout.noStance
import io.github.clacy44.creative.studio.design.layout.number
import io.github.clacy44.creative.studio.design.layout.problems
import io.github.clacy44.creative.studio.design.layout.startLayouts
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.unsplit
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * Three designs that differ, and what the studio does with an answer that does not: the ground a candidate is asked for
 * is checked, a product drawn under the size floor is enlarged by the studio and not sent back (here the window is
 * corrected by [enlargeToSizeFloor], put in the place of the loop's picture correction, so that these tests do not
 * depend on which correction the studio ships), and the families of one request are not the families of the last. Every
 * answer here is written by the test; no model is asked.
 */
@Tag("slow")
class LayoutVarietyTest {
    @TempDir
    lateinit var dir: Path

    private fun plan(file: String): LayoutPlan = assertIs<PlanResult.Ok<LayoutPlan>>(
        decodePlan(Files.readString(Path.of(file)))
    ).value

    private fun LayoutPlan.tall(change: (ShapeLayout) -> ShapeLayout) = copy(
        layouts = layouts.copy(tall = change(layouts.tall))
    )

    private fun LayoutPlan.portrait(change: (ShapeLayout) -> ShapeLayout) = copy(
        layouts = layouts.copy(portrait = change(layouts.portrait))
    )

    // The worked arch plan's tall window at 3 by 2 cells: the tall shape is the half-page alone since the story is laid
    // out as a square size (StoryFrame.kt), which draws the worked window with one cell in above the floor; this one is
    // under it, and it is still a plan the written rules let through.
    private fun LayoutPlan.shrinkTall() = tall { it.copy(picture = checkNotNull(it.picture).copy(area = Area(5, 9, 3, 2))) }

    /**
     * The studio's worked arch plan, which candidate 1 of the first request (arch, windowed) may answer, with its tall
     * window drawn smaller than the size floor lets.
     */
    private val tooSmall: LayoutPlan get() = plan(WORKED_ARCH).shrinkTall()

    /**
     * The loop's corrections with the picture correction that grows a window under the size floor, as
     * [enlargeToSizeFloor] does, told as a correction.
     */
    private fun enlarging() = Corrections(
        pictures = { accepted, formats, content, tokens, fonts, pictures ->
            enlargeToSizeFloor(accepted, formats, content, tokens, fonts, pictures)?.let { made ->
                MendedPlan(
                    made.accepted,
                    made.growth.map { Mend(it.shape, MendKind.WINDOW_SIZE, "${it.shape.word}: the picture window was made larger, from ${it.cellsBefore} to ${it.cellsAfter} cells, to meet the size floor.") }
                )
            }
        },
        fill = noFill, airy = noAiry, smallHeadline = noSmallHeadline, stance = noStance
    )

    private fun answerFile(app: StudioApp, job: Job): JsonObject =
        studioJson.parseToJsonElement(
            Files.readString(app.workspace.root.resolve("layouts/answers/${job.id}-1-1.json"))
        ).jsonObject

    @Test
    fun `an answer whose only fault is a product under the size floor is enlarged by the studio, judged again and saved with no second request, and the job says so`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> modelReply(encodePlan(tooSmall)) }
        val app = layoutApp(dir, scripted)
        app.layoutDesign.corrections = enlarging()
        app.unsplit()
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(1, scripted.calls.get(), "one request and no repair")
        assertEquals(1, job.events("providerCall").size)
        assertTrue(job.events("layoutRefused").isEmpty(), job.events("layoutRefused").map { it.problems() }.toString())
        val enlarged = job.events("layoutMended").single()
        val sentence = "tall: the picture window was made larger, from 6 to 20 cells, to meet the size floor."
        assertEquals("Layout 1: the studio corrected the answer before judging it. $sentence", enlarged.message)
        assertEquals(1, enlarged.number("index"))
        assertEquals(1, enlarged.number("attempt"))
        assertEquals(listOf(sentence), enlarged.data!!.getValue("sentences").jsonArray.map { it.jsonPrimitive.content })
        val mend = enlarged.data.getValue("mends").jsonArray.single().jsonObject
        assertEquals("tall", mend.getValue("shape").jsonPrimitive.content)
        assertEquals("windowSize", mend.getValue("kind").jsonPrimitive.content)
        assertEquals(sentence, mend.getValue("sentence").jsonPrimitive.content)
        val saved = job.events("layoutSaved").single()
        assertEquals(1, saved.number("attempts"))
        assertTrue(
            job.events.indexOf(enlarged) < job.events.indexOf(saved),
            "the correction is told before the layout is saved"
        )
        assertEquals(saved.data!!.getValue("layoutId").jsonPrimitive.content, enlarged.data.getValue("layoutId").jsonPrimitive.content)
        // What is stored is the larger window, with zoom and focus fitted to it; the answer file says it was accepted
        // at its first call.
        val found = app.layouts.lookup(saved.data.getValue("layoutId").jsonPrimitive.content) as LayoutLookup.Found
        assertEquals(Area(4, 8, 5, 4), checkNotNull(found.accepted.plan.layouts.tall.picture).area)
        assertEquals("accepted", answerFile(app, job).getValue("outcome").jsonPrimitive.content)
        assertEquals(1, job.events("layoutSaved").size)
    }

    @Test
    fun `an answer under the size floor in one shape and cut in another is refused as it was, with no layoutMended event, and asked for again with the reasons`() = testApplication {
        val mixed = tooSmall.portrait { it.copy(picture = checkNotNull(it.picture).copy(area = Area(10, 6, 2, 6))) }
        val scripted = ScriptedGemini { _, _, _ -> modelReply(encodePlan(mixed)) }
        val app = layoutApp(dir, scripted)
        app.layoutDesign.corrections = enlarging()
        app.unsplit()
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals(4, scripted.calls.get(), "one request and three repairs")
        assertTrue(job.events("layoutMended").isEmpty())
        assertTrue(job.events("layoutSaved").isEmpty())
        assertEquals(
            List(4) { "picture" },
            job.events("layoutRefused").map { it.data!!.getValue("stage").jsonPrimitive.content }
        )
        assertTrue(
            job.events("layoutRefused").first().problems().any { "portrait picture" in it && "cut" in it },
            job.events("layoutRefused").first().problems().toString()
        )
    }

    @Test
    fun `an answer that the studio would enlarge into the layout it revises is refused at the picture stage as it was written, with no layoutMended event and nothing saved`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> modelReply(encodePlan(tooSmall)) }
        val app = layoutApp(dir, scripted)
        app.layoutDesign.corrections = enlarging()
        app.unsplit()
        application { studioModule(app) }
        // The first job enlarges the answer and saves it; the plan that is stored is the enlarged one.
        val first = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, first.status, first.error)
        val sourceId = first.events("layoutSaved").single().data!!.getValue("layoutId").jsonPrimitive.content
        assertEquals(1, first.events("layoutMended").size)
        val callsBefore = scripted.calls.get()
        // A revision of that layout is answered with the same small plan. Enlarged, it is the source again, and the
        // check that refuses a plan that equals its source runs on it too.
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"fromLayoutId\":\"$sourceId\",\"direction\":\"calmer\"}"))
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals(4, scripted.calls.get() - callsBefore, "one request and three repairs")
        assertTrue(
            job.events("layoutMended").isEmpty(),
            "no larger plan is told of: the plan as written is the one that is refused"
        )
        assertTrue(job.events("layoutSaved").isEmpty())
        assertEquals(
            List(4) { "picture" },
            job.events("layoutRefused").map { it.data!!.getValue("stage").jsonPrimitive.content }
        )
        assertTrue(
            job.events("layoutRefused").first().problems().any { "make the window larger" in it },
            job.events("layoutRefused").first().problems().toString()
        )
    }

    @Test
    fun `an answer whose window has no room to grow is refused for the size floor as it was`() = testApplication {
        // The arch answer of the live batch, whose tall window was under the floor of the story, is not under the floor
        // of the half-page once the fit has set zoom and focus. The same answer with its tall window 3 by 2 cells at
        // the top, the words directly below it from row 2 across the whole width, the badge on its left and the button
        // on its right has no room to grow, which is what this test is about.
        val noRoom = plan(LIVE_ARCH).tall {
            it.copy(
                picture = checkNotNull(it.picture).copy(area = Area(4, 0, 3, 2)),
                text = it.text.copy(area = Area(0, 2, 12, 5)),
                badge = checkNotNull(it.badge).copy(area = Area(0, 0, 4, 2)),
                button = it.button.copy(area = Area(7, 0, 5, 2)),
                panels = emptyList()
            )
        }
        val scripted = ScriptedGemini { _, _, _ -> modelReply(encodePlan(noRoom)) }
        val app = layoutApp(dir, scripted)
        app.layoutDesign.corrections = enlarging()
        app.unsplit()
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(4, scripted.calls.get())
        assertTrue(job.events("layoutMended").isEmpty())
        assertTrue(
            job.events("layoutRefused").first().problems().any { "make the window larger" in it },
            job.events("layoutRefused").first().problems().toString()
        )
    }

    @Test
    fun `an answer of the right family that leaves its ground is refused at the concept stage with the sentence that names the ground, and the repair says it`() = testApplication {
        // Candidate 1 of the first request is an arch design on the windowed ground: the photograph in a window with a
        // mask. This answer has no mask in square, portrait or landscape.
        val plain = plan(WORKED_ARCH).let { worked ->
            val unmasked = { layout: ShapeLayout -> layout.copy(picture = layout.picture?.copy(mask = PictureMask.NONE)) }
            worked.copy(
                layouts = worked.layouts.copy(
                    portrait = unmasked(worked.layouts.portrait),
                    square = unmasked(worked.layouts.square),
                    landscape = unmasked(worked.layouts.landscape)
                )
            )
        }
        val scripted = ScriptedGemini { _, _, _ -> modelReply(encodePlan(plain)) }
        val app = layoutApp(dir, scripted)
        app.unsplit()
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        val refusal = job.events("layoutRefused").first()
        assertEquals("concept", refusal.data!!.getValue("stage").jsonPrimitive.content)
        val sentence = "ground: this candidate's ground is windowed; the photograph needs a window with a mask of arch, archOutlined, circle, circleOutlined, ellipse, framed"
        assertEquals(
            listOf("portrait", "square", "landscape").sorted(),
            refusal.problems().asSequence().filter { sentence in it }.map { it.substringBefore(" ") }.sorted().toList(),
            refusal.problems().toString()
        )
        assertEquals("refusedByConcept", answerFile(app, job).getValue("outcome").jsonPrimitive.content)
        assertTrue(scripted.inputs[1].contains(sentence), "the repair says why")
        assertTrue(job.events("layoutSaved").isEmpty())
    }

    @Test
    fun `the next request of a campaign asks no candidate for the family that the candidate with its number was asked for in the last`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> modelReply("not a plan") }
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val rounds = (0..3).map { app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":3}")) }
        val families = rounds.map { job -> job.events("candidateStarted").sortedBy { it.number("index") }.map { it.data!!.getValue("family").jsonPrimitive.content } }

        for ((round, now) in families.drop(1).withIndex()) {
            assertEquals(3, now.toSet().size, "three different families in round ${round + 1}: $now")

            for (slot in 0..2)
                assertTrue(
                    families[round][slot] != now[slot],
                    "candidate ${slot + 1} of round ${round + 1} repeats ${now[slot]}: $families"
                )
        }

        assertFalse(families.distinct().size < 4, "no round is the round before it: $families")
    }

    @Test
    fun `a production asks until its budget and lets a call on its way land for 30 seconds when nothing has passed, and a studio is built with that landing`() = testApplication {
        assertEquals(30, LAST_CALL_LANDING.inWholeSeconds)
        val app = layoutApp(dir, ScriptedGemini { _, _, _ -> modelReply("not a plan") })
        assertEquals(LAST_CALL_LANDING, app.layoutDesign.designLanding)
    }
}

private const val WORKED_ARCH = "src/main/resources/layouts/worked/arch.json"
private const val LIVE_ARCH = "src/test/resources/layout-live-batch/live-batch-arch-product-too-small-in-tall-and-portrait.json"
