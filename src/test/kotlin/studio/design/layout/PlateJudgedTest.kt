package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.concept.cellsFor
import io.github.clacy44.creative.pipeline.template.plan.concept.directionOfCell
import io.github.clacy44.creative.pipeline.template.plan.concept.lightRolesOf
import io.github.clacy44.creative.pipeline.template.plan.direct.codec.encodeDirected
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioTestApplication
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

/** The campaign of the seeded Larkwell brand: its photographs are scenes, and the scripted locator says where the product is. */
private const val LARKWELL = "summer-refresh"

/** The sentence of the picture rules for a plate across the window's edge. */
private const val ACROSS = "it lies across the window's"

/**
 * A plate across the edge of a window on the judged path: the product lies in the middle of its photograph and is tall (57 percent
 * of its height), so the studio's relay narrows the portrait's window and the logo's plate lies across the window's edge. The answer is
 * saved at the first request, with the plate mended as the studio's own step and told as a mend; with the picture mends off the same
 * answer is refused for the plate, in the sentence of the rule.
 */
@Tag("slow")
class PlateJudgedTest {
    @TempDir
    lateinit var dir: Path

    private fun tallBox() = ScriptedGemini { _, _, _ -> locateFound(254, 410, 825, 589) }

    private suspend fun answerFor(app: StudioApp): DirectedAnswer {
        val light = lightRolesOf(app.renderContexts.forBrand(app.campaigns.require(LARKWELL).brandId).tokens)
        val cell = cellsFor(1, Style.EDITORIAL, Density.QUIET, 0, emptySet(), light).single().cell

        return DirectedAnswer("Edge", "The photograph sits in a window.", directionOfCell(Style.EDITORIAL, Density.QUIET, cell, light))
    }

    private fun StudioApp.picturesOff() {
        val own = layoutDesign.corrections
        layoutDesign.corrections = Corrections(
            plan = own.plan,
            pictures = { _, _, _, _, _, _ -> null },
            fill = own.fill,
            airy = own.airy,
            smallHeadline = own.smallHeadline,
            stance = own.stance,
            lawWords = own.lawWords,
            fullClear = own.fullClear
        )
    }

    private suspend fun StudioTestApplication.asked(app: StudioApp): Job {
        application { studioModule(app) }

        return app.awaitJob(client.startLayouts(LARKWELL, "{\"count\":1,\"style\":\"${Style.EDITORIAL.directionWord()}\",\"density\":\"${Density.QUIET.directionWord()}\"}"))
    }

    private fun Job.refusals(): List<String> = events("layoutRefused")
        .flatMap { it.data!!.getValue("problems").jsonArray.map { problem -> problem.jsonPrimitive.content } }

    @Test
    fun `an answer whose narrowed window has the logo's plate across its edge is saved at the first answer, the plate mended and told`() = testApplication {
        var written: DirectedAnswer? = null
        val scripted = ScriptedGemini { _, _, _ -> modelReply(encodeDirected(checkNotNull(written))) }
        val app = locateApp(dir, scripted, tallBox(), extra = mapOf(LAYOUT_PATH_SETTING to "directed"))
        written = answerFor(app)
        val job = asked(app)

        assertEquals(JobStatus.SUCCEEDED, job.status, job.error + job.refusals())
        assertEquals(1, scripted.calls.get(), "one request, and no repair: " + job.refusals())
        assertEquals(1, job.events("layoutSaved").single().number("attempts"))

        val told = job.events("layoutMended")
            .flatMap { it.data!!.getValue("mends").jsonArray.map { mend -> mend.jsonObject } }
            .filter { it.getValue("kind").jsonPrimitive.content in setOf("logoMoved", "windowSize") }
            .map { it.getValue("shape").jsonPrimitive.content to it.getValue("sentence").jsonPrimitive.content }
        assertTrue(told.any { (shape, sentence) -> shape == "portrait" && "plate" in sentence }, "the plate's mend is told: " + told)
    }

    @Test
    fun `the same answer is refused for the plate across the window's edge when the studio's picture mends are off`() = testApplication {
        var written: DirectedAnswer? = null
        val scripted = ScriptedGemini { _, _, _ -> modelReply(encodeDirected(checkNotNull(written))) }
        val app = locateApp(dir, scripted, tallBox(), extra = mapOf(LAYOUT_PATH_SETTING to "directed"))
        written = answerFor(app)
        app.picturesOff()
        val job = asked(app)

        assertEquals(JobStatus.FAILED, job.status)
        assertTrue(scripted.calls.get() > 1, "the refusal is asked again")
        assertTrue(job.refusals().any { "logo plate (" in it && ACROSS in it }, "refused for the plate: " + job.refusals())
    }
}
