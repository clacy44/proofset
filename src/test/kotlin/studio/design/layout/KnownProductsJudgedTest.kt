package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.concept.cellsFor
import io.github.clacy44.creative.pipeline.template.plan.concept.directionOfCell
import io.github.clacy44.creative.pipeline.template.plan.concept.lightRolesOf
import io.github.clacy44.creative.pipeline.template.plan.direct.codec.encodeDirected
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord
import io.github.clacy44.creative.pipeline.template.plan.fit.FittedPlan
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.fill.FilledPlan
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsMeter
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsReading
import io.github.clacy44.creative.pipeline.template.plan.fit.fitLawWords
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioTestApplication
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** The campaign of the seeded Larkwell brand: its photographs are scenes, and the scripted locator says where the products are. */
private const val LARKWELL = "summer-refresh"

/** The sentence of the relay's mend, as the job tells it. */
private const val RELAID = "so that the whole product shows"

/**
 * The relay of the picture's window on the judged path: a directed answer over two scenes whose located products are wide (half of the
 * photograph's width, which a skyscraper's window at the rows the laws give it cannot show) is saved at the first answer, with one
 * request, because the studio lays the window anew before the picture rules read the plan. At the story the layout itself seats the
 * plated logo clear of the product, so no mend of the logo is told. With the fit of the windows switched off the same request is
 * refused for the product that is cut.
 */
@Tag("slow")
class KnownProductsJudgedTest {
    @TempDir
    lateinit var dir: Path

    /** Both products stand in the middle of their photographs and are half as wide as the photograph (box_2d in thousandths). */
    private fun wideBoxes() = ScriptedGemini { _, _, _ -> locateFound(560, 250, 760, 750) }

    /** The direction a model would write for the first candidate of the first request whose cell is not a full photograph. */
    private suspend fun answerFor(app: StudioApp): Triple<Style, Density, DirectedAnswer> {
        val light = lightRolesOf(app.renderContexts.forBrand(app.campaigns.require(LARKWELL).brandId).tokens)

        for (style in Style.entries)
            for (density in Density.entries) {
                val cell = cellsFor(1, style, density, 0, emptySet(), light).single().cell
                val direction = directionOfCell(style, density, cell, light)

                if (direction.arrangement != Arrangement.FULL)
                    return Triple(style, density, DirectedAnswer("Wide Window", "The photograph sits in a window.", direction))
            }

        error("no style and density has a window for its first cell")
    }

    /**
     * The fit of the windows switched off, and the picture mends with it: a mend of the pictures returns the plan fitted again by the
     * engine's own fit (PictureJob.fitted), which lays the windows anew whatever the fit correction says, so a mend that has nothing to
     * do with the windows would save the job here.
     */
    private fun StudioApp.fitOff() {
        val corrections = layoutDesign.corrections
        layoutDesign.corrections = Corrections(
            plan = corrections.plan,
            pictures = { _, _, _, _, _, _ -> null },
            fill = corrections.fill,
            airy = corrections.airy,
            smallHeadline = corrections.smallHeadline,
            stance = corrections.stance,
            lawWords = corrections.lawWords,
            fullClear = corrections.fullClear,
            fit = { accepted, _, _, _, _, _ -> FittedPlan(accepted, emptyList(), emptyList()) }
        )
    }

    /**
     * The fill of the words with no story's law: the story's law mends the logo's plate over a product at the story by an exact anchor, so without it the story stands as the plan has it
     * and only the layout's own seating of the logo keeps the plate off the product. The classes' cells are the real fit's.
     */
    private fun StudioApp.withoutStoryLaw() {
        val corrections = layoutDesign.corrections
        layoutDesign.corrections = Corrections(
            plan = corrections.plan,
            pictures = corrections.pictures,
            fill = corrections.fill,
            airy = corrections.airy,
            smallHeadline = corrections.smallHeadline,
            stance = corrections.stance,
            lawWords = { accepted, meter ->
                // Only the story's own reading is taken away: the classes' fit reads what it always read.
                val withoutStory = object : WordsMeter by meter {
                    override fun readStory(template: Template): List<WordsReading> = emptyList()
                }

                fitLawWords(accepted, withoutStory).asFilled()
            },
            lawStory = { accepted, _ -> FilledPlan(accepted, emptyList(), emptyList(), emptyList()) },
            fullClear = corrections.fullClear,
            fit = corrections.fit
        )
    }

    private suspend fun StudioTestApplication.asked(app: StudioApp, written: Triple<Style, Density, DirectedAnswer>): Job {
        val (style, density, _) = written
        application { studioModule(app) }

        val body = "{\"count\":1,\"style\":\"${style.directionWord()}\",\"density\":\"${density.directionWord()}\"}"

        return app.awaitJob(client.startLayouts(LARKWELL, body))
    }

    @Test
    fun `an answer whose wide products a window cuts is saved at the first answer, with the relay told`() = testApplication {
        var written: DirectedAnswer? = null
        val scripted = ScriptedGemini { _, _, _ -> modelReply(encodeDirected(checkNotNull(written))) }
        val app = locateApp(dir, scripted, wideBoxes(), extra = mapOf(LAYOUT_PATH_SETTING to "directed"))
        val answer = answerFor(app)
        written = answer.third
        val job = asked(app, answer)
        val refusals = job.events("layoutRefused").joinToString { it.data.toString() }
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error + refusals)
        assertEquals(1, scripted.calls.get(), "one request, and no repair: " + refusals)
        assertEquals(1, job.events("layoutSaved").single().number("attempts"))

        val told = job.events("layoutMended")
            .flatMap { it.data!!.getValue("mends").jsonArray.map { mend -> mend.jsonObject } }
            .filter { it.getValue("kind").jsonPrimitive.content == "windowCut" }
            .map { it.getValue("sentence").jsonPrimitive.content }
        assertTrue(told.any { RELAID in it }, "the relay is told as a mend of the job: " + told)
    }

    @Test
    fun `the layout seats the plated logo clear of the product at the story, and the job is saved with no mend of the logo`() = testApplication {
        var written: DirectedAnswer? = null
        val scripted = ScriptedGemini { _, _, _ -> modelReply(encodeDirected(checkNotNull(written))) }
        val app = locateApp(dir, scripted, wideBoxes(), extra = mapOf(LAYOUT_PATH_SETTING to "directed"))
        val answer = answerFor(app)
        written = answer.third
        // Without the story's law nothing but the layout's own seating of the logo keeps the plate off the product at the story.
        app.withoutStoryLaw()
        val job = asked(app, answer)
        val refusals = job.events("layoutRefused").joinToString { it.data.toString() }
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error + refusals)
        assertEquals(1, scripted.calls.get(), "one request, and no repair: " + refusals)

        val mends = job.events("layoutMended")
            .flatMap { it.data!!.getValue("mends").jsonArray.map { mend -> mend.jsonObject } }
            .map { it.getValue("kind").jsonPrimitive.content }
        assertTrue("logoMoved" !in mends, "no mend of the logo is told: " + mends)

        val saved = job.events("layoutSaved").single().data!!.getValue("layoutId").jsonPrimitive.content
        val plan = assertIs<LayoutLookup.Found>(app.layouts.lookup(saved)).accepted.plan
        assertEquals(LogoCorner.TOP_LEFT, checkNotNull(plan.layouts[AspectClass.TALL]).logo.place, "the story's logo stands at the corner the laws give it, moved by no mend")
    }

    @Test
    fun `the same answer is refused for the product that is cut when the fit of the windows is off`() = testApplication {
        var written: DirectedAnswer? = null
        val scripted = ScriptedGemini { _, _, _ -> modelReply(encodeDirected(checkNotNull(written))) }
        val app = locateApp(dir, scripted, wideBoxes(), extra = mapOf(LAYOUT_PATH_SETTING to "directed"))
        val answer = answerFor(app)
        written = answer.third
        app.fitOff()
        val job = asked(app, answer)
        val sentences = job.events("layoutRefused")
            .flatMap { it.data!!.getValue("problems").jsonArray.map { problem -> problem.jsonPrimitive.content } }

        assertEquals(JobStatus.FAILED, job.status)
        assertTrue(scripted.calls.get() > 1, "the refusal is asked again")
        assertTrue(sentences.any { " is cut at " in it && "product" in it }, "refused for a product that is cut: " + sentences)
    }
}
