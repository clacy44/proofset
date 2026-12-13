package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.fit.enlargeToSizeFloor
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.mend.MendedPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.design.model.LayoutAnswerFile
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.unsplit
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

private const val WORKED_ARCH = "src/main/resources/layouts/worked/arch.json"

/** The sentence that tells the writer what the first pictures of a repair request are. */
private const val RENDERED_OPENING = "pictures sent with this request are your previous answer as the studio corrected and drew it"

/**
 * What the writer sees of its own refused answer: the repair request after a plan that compiled carries the drawings of
 * the shapes the faults name, then the campaign's photographs, and says what they are; an answer that is no plan, and a
 * request that sends no photograph, carry no drawing. The provider is scripted: nothing can call out.
 */
@Tag("slow")
class RepairRenderTest {
    @TempDir
    lateinit var dir: Path

    private fun worked(): LayoutPlan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(Files.readString(Path.of(WORKED_ARCH)))).value

    /**
     * The worked arch plan with its tall window under the size floor and its portrait window cut by the artboard's edge:
     * a plan that compiles and is refused at the picture stage in the tall and the portrait shapes.
     */
    private fun refusedInTallAndPortrait(): String {
        val plan = worked()
        val tall = plan.layouts.tall
        val portrait = plan.layouts.portrait
        val tooSmall = plan.copy(layouts = plan.layouts.copy(tall = tall.copy(picture = checkNotNull(tall.picture).copy(area = Area(5, 9, 3, 2)))))

        return encodePlan(
            tooSmall.copy(layouts = tooSmall.layouts.copy(portrait = portrait.copy(picture = checkNotNull(portrait.picture).copy(area = Area(10, 6, 2, 6)))))
        )
    }

    /**
     * The loop's corrections with the picture correction that grows a window under the size floor, as
     * [enlargeToSizeFloor] does, told as a correction (the corrections of LayoutVarietyTest), so that the tall window is
     * mended and the portrait window that is cut is what the plan is refused for.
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

    private fun answerFile(app: StudioApp, job: Job, attempt: Int): LayoutAnswerFile = studioJson.decodeFromString(
        LayoutAnswerFile.serializer(),
        Files.readString(app.workspace.root.resolve("layouts/answers/${job.id}-1-$attempt.json"))
    )

    private fun everythingKept(app: StudioApp, job: Job): List<Pair<String, String>> {
        val files = listOf("jobs", "layouts").flatMap { folder ->
            val root = app.workspace.root.resolve(folder)

            if (Files.isDirectory(root)) Files.walk(root).use { walk -> walk.filter { Files.isRegularFile(it) }.toList() } else emptyList()
        }.map { it.toString() to Files.readString(it) }

        return files + ("the job" to studioJson.encodeToString(Job.serializer(), job))
    }

    @Test
    fun `a plan refused at the picture stage is repaired with the drawings of the shapes it names, then the photographs, and the request says what they are`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> modelReply(refusedInTallAndPortrait()) }
        val app = layoutApp(dir, scripted)
        app.layoutDesign.corrections = enlarging()
        app.unsplit()
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))

        assertEquals("picture", job.events("layoutRefused").first().data!!.getValue("stage").jsonPrimitive.content)
        val photographs = scripted.pictures[0].size
        assertTrue(photographs > 0, "positive control: the first request carries the campaign's photographs")
        val repair = answerFile(app, job, 2)
        assertEquals(listOf("render 1: Half-page 300x600", "render 2: Portrait social 1080x1350"), repair.pictures.take(2))
        assertEquals(2 + photographs, repair.pictures.size)
        assertEquals(2 + photographs, scripted.pictures[1].size)
        assertTrue(scripted.pictures[1].drop(2).zip(scripted.pictures[0]).all { (sent, first) -> sent.bytes.contentEquals(first.bytes) }, "the photographs follow the renders as before")
        assertTrue(scripted.pictures[1].take(2).all { render -> scripted.pictures[0].none { it.bytes.contentEquals(render.bytes) } }, "the renders are not the photographs")
        val text = scripted.inputs[1]
        val paragraph =
            "The first 2 pictures sent with this request are your previous answer as the studio corrected and drew it: picture 1 is the tall shape at Half-page 300x600, picture 2 the portrait shape at Portrait social 1080x1350. " +
                "Gray boxes stand in for the logo and for words this request does not send; they are not faults. " +
                "The pictures after them are the campaign's photographs, as in the first request. " +
                "Look at the drawings before you mend: they show the faults named below."
        assertTrue("\n$paragraph\n" in text, text)
        assertTrue(text.indexOf(paragraph) < text.indexOf("Rewrite only these shapes:") || text.indexOf(paragraph) < text.indexOf("Rewrite these shapes:"), "the paragraph comes before the faults")
        assertEquals(text, repair.userPrompt)
        assertNull(job.events("providerCall").first { it.data?.get("kind")?.jsonPrimitive?.content == "compose" }.data!!["renderMs"], "the first request draws nothing")
        assertNotNull(job.events("providerCall").first { it.data?.get("kind")?.jsonPrimitive?.content == "repair" }.data!!["renderMs"], "the repair tells the time of its drawings")
    }

    @Test
    fun `an answer that is no plan is repaired with the photographs only and no paragraph`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> modelReply("not a plan") }
        val app = layoutApp(dir, scripted)
        app.layoutDesign.corrections = enlarging()
        app.unsplit()
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))

        assertEquals(4, scripted.calls.get())
        assertTrue(scripted.pictures[0].isNotEmpty(), "positive control: the photographs are sent")
        assertEquals(scripted.pictures[0].size, scripted.pictures[1].size)
        assertFalse(RENDERED_OPENING in scripted.inputs[1], scripted.inputs[1])
        assertTrue(answerFile(app, job, 2).pictures.none { it.startsWith("render") })
        assertTrue(job.events("providerCall").none { it.data?.get("renderMs") != null })
    }

    @Test
    fun `with the photographs off the repair carries no drawing and no paragraph`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> modelReply(refusedInTallAndPortrait()) }
        val app = layoutApp(dir, scripted, extra = mapOf("GEMINI_LAYOUT_PICTURE" to "off"))
        app.layoutDesign.corrections = enlarging()
        app.unsplit()
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))

        assertEquals("picture", job.events("layoutRefused").first().data!!.getValue("stage").jsonPrimitive.content, "positive control: the plan was refused at the picture stage")
        assertEquals(4, scripted.calls.get())
        assertTrue(scripted.pictures.all { it.isEmpty() })
        assertFalse(RENDERED_OPENING in scripted.inputs[1], scripted.inputs[1])
        assertTrue(job.events("providerCall").none { it.data?.get("renderMs") != null })
    }

    @Test
    fun `no byte or Base64 text of a drawing is in any event, answer file or layout file of a job that drew`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> modelReply(refusedInTallAndPortrait()) }
        val app = layoutApp(dir, scripted)
        app.layoutDesign.corrections = enlarging()
        app.unsplit()
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))

        val drawings = scripted.pictures[1].take(2).map { it.bytes }
        assertEquals(2, drawings.size, "positive control: the repair carried two drawings")
        val encoded = drawings.map { Base64.getEncoder().encodeToString(it) }
        assertTrue(encoded.all { it.length > 1000 }, "the drawings are real pictures")
        val forbidden = encoded.flatMap { listOf(it, it.take(64), it.take(200)) } + "iVBORw0KGgo"
        val kept = everythingKept(app, job)
        assertTrue(kept.size >= 6, kept.map { it.first }.toString())

        for ((name, text) in kept)
            for (piece in forbidden)
                assertFalse(piece in text, "$name holds ${piece.take(40)}")
    }
}
