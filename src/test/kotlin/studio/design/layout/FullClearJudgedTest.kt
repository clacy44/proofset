package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.concept.cellsFor
import io.github.clacy44.creative.pipeline.template.plan.concept.directionOfCell
import io.github.clacy44.creative.pipeline.template.plan.concept.lightRolesOf
import io.github.clacy44.creative.pipeline.template.plan.direct.codec.encodeDirected
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord
import io.github.clacy44.creative.pipeline.template.plan.fill.FilledPlan
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioTestApplication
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

/** The campaign of the seeded Larkwell brand whose photographs are scenes (the can is located by the scripted locator). */
private const val LARKWELL = "summer-refresh"

/** The sentence of the clearing's mend (FullClearing.kt), as the job tells it. */
private const val CLEARED = "so that the product stands clear of"

/**
 * The full photograph that the studio clears on the judged path: a direction whose arrangement is a full photograph with a scrim,
 * written for a scene whose product was located, is saved at the first answer, with one request, because the studio sets the
 * photograph clear of the words before the picture rules read the plan. With the clearing switched off the same request is refused for
 * the scrim over the product.
 */
@Tag("slow")
class FullClearJudgedTest {
    @TempDir
    lateinit var dir: Path

    /** The direction a model would write for the first candidate of the first request whose cell is a full photograph. */
    private suspend fun fullAnswerFor(app: StudioApp, campaign: String): Triple<Style, Density, DirectedAnswer> {
        val light = lightRolesOf(app.renderContexts.forBrand(app.campaigns.require(campaign).brandId).tokens)

        for (style in Style.entries)
            for (density in Density.entries) {
                // The photographs are scenes whose product is located, so the studio casts them untoned (a located product is never toned): the cell is read the same way.
                val cell = cellsFor(1, style, density, 0, emptySet(), light, toned = false).single().cell
                val direction = directionOfCell(style, density, cell, light)

                if (direction.arrangement == Arrangement.FULL)
                    return Triple(style, density, DirectedAnswer("Full Frame", "The photograph fills the frame under a scrim.", direction))
            }

        error("no style and density of ${campaign} has a full photograph for its first cell")
    }

    private fun StudioApp.clearingOff() {
        val corrections = layoutDesign.corrections
        layoutDesign.corrections = Corrections(
            plan = corrections.plan,
            pictures = corrections.pictures,
            fill = corrections.fill,
            airy = corrections.airy,
            smallHeadline = corrections.smallHeadline,
            stance = corrections.stance,
            lawWords = corrections.lawWords,
            fullClear = { accepted, _, _, _, _, _ -> FilledPlan(accepted, emptyList(), emptyList(), emptyList()) }
        )
    }

    private suspend fun StudioTestApplication.asked(app: StudioApp, scripted: ScriptedGemini, campaign: String, written: Triple<Style, Density, DirectedAnswer>): Job {
        val (style, density, _) = written
        application { studioModule(app) }

        return app.awaitJob(client.startLayouts(campaign, "{\"count\":1,\"style\":\"${style.directionWord()}\",\"density\":\"${density.directionWord()}\"}"))
    }

    private fun Job.clearedSentences(): List<String> = events("layoutMended")
        .flatMap { it.data!!.getValue("mends").jsonArray.map { mend -> mend.jsonObject } }
        .filter { it.getValue("kind").jsonPrimitive.content == "fill" }
        .map { it.getValue("sentence").jsonPrimitive.content }
        .filter { CLEARED in it }

    private suspend fun StudioTestApplication.savedAtFirstAnswer(app: StudioApp, scripted: ScriptedGemini, campaign: String, written: Triple<Style, Density, DirectedAnswer>) {
        val job = asked(app, scripted, campaign, written)
        val refusals = job.events("layoutRefused").joinToString { it.data.toString() }
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error + refusals)
        assertEquals(1, scripted.calls.get(), "one request, and no repair: " + refusals)

        val saved = job.events("layoutSaved").single()
        assertEquals(1, saved.number("attempts"))
        assertTrue(job.clearedSentences().isNotEmpty(), "the clearing is told as a mend of the job: " + job.events("layoutMended"))
        assertTrue(app.layouts.lookup(saved.data!!.getValue("layoutId").jsonPrimitive.content) is LayoutLookup.Found)
    }

    private suspend fun StudioTestApplication.refusedWithoutClearing(app: StudioApp, scripted: ScriptedGemini, campaign: String, written: Triple<Style, Density, DirectedAnswer>) {
        app.clearingOff()
        val job = asked(app, scripted, campaign, written)
        val sentences = job.events("layoutRefused").flatMap { it.data!!.getValue("problems").jsonArray.map { problem -> problem.jsonPrimitive.content } }
        assertEquals(JobStatus.FAILED, job.status)
        assertTrue(scripted.calls.get() > 1, "the refusal is repaired by the model, which the scrim is not its fault")
        assertTrue(sentences.any { " covers " in it && "of product" in it }, "refused for what covers the product: " + sentences)
    }

    @Test
    fun `a full photograph over a located product is saved at the first answer`() = testApplication {
        var written: DirectedAnswer? = null
        val scripted = ScriptedGemini { _, _, _ -> modelReply(encodeDirected(checkNotNull(written))) }
        val app = locateApp(dir, scripted, seededLocate(), extra = mapOf(LAYOUT_PATH_SETTING to "directed"))
        val answer = fullAnswerFor(app, LARKWELL)
        written = answer.third
        savedAtFirstAnswer(app, scripted, LARKWELL, answer)
    }

    @Test
    fun `the same answer over a located product is refused when the clearing is off`() = testApplication {
        var written: DirectedAnswer? = null
        val scripted = ScriptedGemini { _, _, _ -> modelReply(encodeDirected(checkNotNull(written))) }
        val app = locateApp(dir, scripted, seededLocate(), extra = mapOf(LAYOUT_PATH_SETTING to "directed"))
        val answer = fullAnswerFor(app, LARKWELL)
        written = answer.third
        refusedWithoutClearing(app, scripted, LARKWELL, answer)
    }
}
