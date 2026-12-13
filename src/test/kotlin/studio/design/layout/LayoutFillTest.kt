package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.fill.FilledPlan
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsMeter
import io.github.clacy44.creative.pipeline.template.plan.fit.acceptedOrNull
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * The fill rail in the designer (PlanFill.kt, LayoutDesign.kt): an answer is filled before its pictures are judged and
 * the shapes it filled are told as mends, a fill that adds a fault is not kept, and a shape that still leaves more than
 * 30 percent of its grid in no area is refused with a sentence that says which rows are empty. Every answer is the
 * recorded good arch; no model is asked.
 */
@Tag("slow")
class LayoutFillTest {
    @TempDir
    lateinit var dir: Path

    private val goodArch: LayoutPlan get() = (decodePlan(recordedText("good-arch-golden")) as PlanResult.Ok<LayoutPlan>).value

    private fun storedPlan(app: StudioApp, job: Job): LayoutPlan =
        (app.layouts.lookup(job.events("layoutSaved").single().data!!.getValue("layoutId").jsonPrimitive.content) as LayoutLookup.Found).accepted.plan

    @Test
    fun `an answer with free room is filled, saved with no second request, and the job tells each shape the studio filled`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> modelReply(encodePlan(goodArch)) }
        val app = layoutApp(dir, scripted)
        app.layoutDesign.corrections = Corrections().withoutSmallHeadline().withoutStances()
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(1, scripted.calls.get(), "one request and no repair")
        assertTrue(job.events("layoutRefused").isEmpty(), job.events("layoutRefused").map { it.problems() }.toString())
        val mended = job.events("layoutMended").single()
        val mends = mended.data!!.getValue("mends").jsonArray.map { it.jsonObject }
        assertTrue(
            mends.isNotEmpty() && mends.all { it.getValue("kind").jsonPrimitive.content == "fill" },
            mends.toString()
        )
        assertTrue(
            mends.all { it
                .getValue("sentence")
                .jsonPrimitive.content
                .startsWith(it.getValue("shape").jsonPrimitive.content + ": the studio filled the free room") },
            mends.toString()
        )
        val stored = storedPlan(app, job)
        assertEquals(emptyList(), checkPlan(stored))
        val before = goodArch.layouts.tall
        val after = stored.layouts.tall
        assertEquals(
            checkNotNull(before.picture).area,
            checkNotNull(after.picture).area,
            "the tall window stands in front of a sun and its halo, which are devices, and is not grown over them"
        )
    }

    @Test
    fun `a shape that still leaves more than 30 percent of its grid in no area is refused with the airy sentence, and the repair asks for the rows to be given away`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> modelReply(encodePlan(goodArch)) }
        val app = layoutApp(dir, scripted)
        // The fill switched off, so that the recorded answer reaches the airy check as it was written.
        app.layoutDesign.corrections = Corrections(fill = noFill, stance = noStance)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status)
        val first = job.events("layoutRefused").first()
        assertEquals("picture", first.data!!.getValue("stage").jsonPrimitive.content)
        val airy = first.problems().filter { "of the grid holds nothing" in it }
        assertTrue(airy.isNotEmpty(), first.problems().toString())
        assertTrue(airy.all { sentence -> AspectClass.entries.any { sentence.startsWith(it.word + ": ") } && sentence.endsWith("give them to the picture or the words.") }, airy.toString())
    }

    private val smallSentence = "square: the headline is set at 6.8% of the short side at the story size, and this copy can be set at 10.0%; make the words area at least 7 columns wide and 6 rows high, by putting the picture above, below or behind the words (on a panel) instead of beside them in a narrow column."

    @Test
    fun `a small headline is a picture fault, refused with its sentence, and the repair carries the sentence`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> modelReply(encodePlan(goodArch)) }
        val app = layoutApp(dir, scripted)
        app.layoutDesign.corrections = Corrections(
            fill = noFill,
            airy = noAiry,
            smallHeadline = { _, _ -> listOf(smallSentence) },
            stance = noStance
        )
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status)
        val first = job.events("layoutRefused").first()
        assertEquals("picture", first.data!!.getValue("stage").jsonPrimitive.content)
        assertEquals(listOf(smallSentence), first.problems().filter { "the headline is set at" in it })
        assertTrue(
            scripted.inputs.drop(1).all { isRepair(it) && smallSentence in it },
            "every repair carries the sentence"
        )
    }

    @Test
    fun `with the small-headline check switched off the same answer is not refused for it`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> modelReply(encodePlan(goodArch)) }
        val app = layoutApp(dir, scripted)
        app.layoutDesign.corrections = Corrections(fill = noFill, airy = noAiry, stance = noStance).withoutSmallHeadline()
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(1, scripted.calls.get(), "one request and no repair")
    }

    @Test
    fun `the real check measures the recorded answer, and what it says is a sentence of the check`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> modelReply(encodePlan(goodArch)) }
        val app = layoutApp(dir, scripted)
        app.layoutDesign.corrections = Corrections(fill = noFill, airy = noAiry, stance = noStance)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        val said = job.events("layoutRefused").flatMap { it.problems() }.filter { "the headline is set at" in it }
        assertTrue(said.all { sentence -> AspectClass.entries.any { sentence.startsWith(it.word + ": ") } && sentence.endsWith("instead of beside them in a narrow column.") }, said.toString())
        assertEquals(said.isEmpty(), job.status == JobStatus.SUCCEEDED, "a refusal for the headline is the only way this answer fails: ${job.status} ${job.error} $said")
    }

    @Test
    fun `a fill that adds a fault the answer did not have is not kept, and the answer is judged as the model wrote it`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> modelReply(encodePlan(goodArch)) }
        val app = layoutApp(dir, scripted)
        // A fill that draws the tall window (the half-page, since the story is a square size) smaller than the size
        // floor lets, which is a fault of the picture rules that the answer did not have.
        val shrinking: (AcceptedPlan, WordsMeter?) -> FilledPlan = { accepted, _ ->
            val layout = accepted.plan.layouts.tall
            val picture = checkNotNull(layout.picture)
            val smaller = picture.copy(area = Area(4, 9, 3, 2))
            val plan = accepted.plan.copy(layouts = accepted.plan.layouts.copy(tall = layout.copy(picture = smaller)))
            FilledPlan(
                acceptedOrNull(plan, accepted) ?: accepted,
                listOf(AspectClass.TALL),
                listOf(Mend(AspectClass.TALL, MendKind.FILL, "tall: the studio filled the free room.")),
                emptyList()
            )
        }
        app.layoutDesign.corrections = Corrections(fill = shrinking, airy = noAiry, smallHeadline = noSmallHeadline, stance = noStance)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertTrue(job.events("layoutMended").isEmpty(), "the fill was not kept, so nothing is told")
        assertEquals(goodArch.layouts.tall.picture?.area, storedPlan(app, job).layouts.tall.picture?.area)
    }
}
