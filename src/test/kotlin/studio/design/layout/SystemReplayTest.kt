package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.concept.conceptsFor
import io.github.clacy44.creative.pipeline.template.plan.concept.systemSpecs
import io.github.clacy44.creative.pipeline.template.plan.mend.with
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.systemPlan
import io.github.clacy44.creative.pipeline.template.plan.systemPlanIds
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
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * A job whose candidate carries a design system, answered by a scripted writer: the system's signature is checked,
 * repaired, and a copy of its plan is no new design.
 */
@Tag("slow")
class SystemReplayTest {
    @TempDir
    lateinit var dir: Path

    private val flash = checkNotNull(systemPlan("flash-script"))

    /** [flash] with [change] applied to the layout of every shape. */
    private fun everyShape(plan: LayoutPlan, change: (ShapeLayout) -> ShapeLayout): LayoutPlan =
        plan.copy(layouts = planShapes.fold(plan.layouts) { layouts, shape -> layouts.with(shape, change(checkNotNull(layouts[shape]))) })

    /** The system's plan with its devices (the brush and the band) taken out of every shape and a name of its own. */
    private val devicesMissing = everyShape(flash.copy(name = "Script Without Marks")) { it.copy(panels = it.panels.filter { panel -> panel.shape.name != "BRUSH" && panel.shape.name != "BAND_UP" }) }

    /**
     * The system's plan adapted a little, as the model is asked to: the strokes lighter, in every shape. Everything
     * else is read from the system file as it is, so that the file passes the picture rules on its own
     * (SystemPicturesTest) and this adaptation differs from it only in the strokes' opacity: it is no copy of the file
     * (the digest differs), and every device, the type set and the colors are the system's.
     */
    private val adapted = flash.copy(name = "Script Adapted").let { base ->
        everyShape(base) { layout -> layout.copy(panels = layout.panels.map { if (it.shape.name == "BRUSH") it.copy(opacity = 80) else it }) }
    }

    private fun Job.refusals() = events("layoutRefused")

    private fun replyFor(plan: LayoutPlan) = modelReply(encodePlan(plan))

    /**
     * Candidate 1 (an arch) is answered with the recorded good arch; candidate 2 (the diagonal that carries the script
     * system) with [first] and then, for the repair, [second].
     */
    private fun scripted(first: LayoutPlan, second: LayoutPlan) = ScriptedGemini { _, input, _ ->
        when {
            candidateOf(input) == 1 -> goodAnswerFor(input)
            !isRepair(input) -> replyFor(first)
            else -> replyFor(second)
        }
    }

    private fun savedPlan(app: StudioApp, id: String): LayoutPlan = (app.layouts.lookup(id) as LayoutLookup.Found).accepted.plan

    @Test
    fun `a diagonal candidate that leaves out the devices of its system is refused with the signature sentence, and the adapted system plan is accepted and saved`() = testApplication {
        val scripted = scripted(devicesMissing, adapted)
        val app = layoutApp(dir, scripted, designSystems = listOf("flash-script"))
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":2}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)

        val started = job.events("candidateStarted")
        assertEquals(
            listOf(null, "flash-script"),
            started.sortedBy { it.number("index") }.map { it.data!!["system"]?.jsonPrimitive?.content },
            "only the diagonal candidate is told as a system"
        )
        assertEquals(
            "flash-script-2",
            started.single { it.number("index") == 2 }.data!!.getValue("concept").jsonPrimitive.content,
            "the system and the position"
        )
        assertTrue(
            started
                .single { it.number("index") == 2 }
                .message
                .startsWith("Layout 2 is the flash-script system on a diagonal design with the words on accent."),
            started.toString()
        )

        val signature = "system flash-script: this candidate is the \"flash-script\" system and the answer is missing its devices; use 1 of bandUp, brush in square, portrait and landscape, as in the system's plan."
        assertEquals(1, job.refusals().size, job.refusals().joinToString("\n") { it.data.toString() })
        val refusal = job.refusals().single()
        assertTrue(signature in refusal.problems(), refusal.problems().toString())
        val inputs = scripted.inputs.filter { candidateOf(it) == 2 }
        assertEquals(2, inputs.size)
        assertTrue(
            "system: \"flash-script\" (" in inputs[0] && "The studio's \"flash-script\" system, as a plan" in inputs[0],
            inputs[0]
        )
        assertTrue("1. $signature" in inputs[1] || signature in inputs[1], "the repair carries the sentence")

        val saved = job.events("layoutSaved").map { it.data!!.getValue("layoutId").jsonPrimitive.content }
        assertEquals(2, saved.size)
        val made = saved.map { savedPlan(app, it) }
        val diagonal = made.single { it.type == PlanType.DIAGONAL }
        assertEquals(TypeSet.SCRIPT, diagonal.typeSet)
        assertNotEquals(flash.layouts, diagonal.layouts, "it is an adaptation, not the system's plan")
        assertEquals(
            flash.layouts.landscape.panels.map { it.shape },
            diagonal.layouts.landscape.panels.map { it.shape },
            "the devices are the system's"
        )
    }

    @Test
    fun `a verbatim copy of the system plan is refused as the same design, whatever its name, and the adapted plan is then saved`() = testApplication {
        val scripted = scripted(flash.copy(name = "Flash Script Again", idea = "Another idea of the same plan."), adapted)
        val app = layoutApp(dir, scripted, designSystems = listOf("flash-script"))
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":2}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(1, job.refusals().size, job.refusals().joinToString("\n") { it.data.toString() })
        val refusal = job.refusals().single()
        assertEquals("rules", refusal.data!!.getValue("stage").jsonPrimitive.content)
        assertEquals(listOf("The model returned the studio's own design."), refusal.problems())
        assertEquals(2, job.events("layoutSaved").size)
    }

    @Test
    fun `a pack shot's job carries the systems its trial cleared on the photograph, with the tone of the red system dropped`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> okRecorded("not-json") }
        val app = layoutApp(dir, scripted, designSystems = systemPlanIds)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":3}"))
        val started = job.events("candidateStarted").sortedBy { it.number("index") }

        assertEquals(
            listOf(null, "red-geometric", "calm-round"),
            started.map { it.data!!["system"]?.jsonPrimitive?.content },
            "the arch has no system; the diagonal takes the red system, whose tone a pack shot drops, and the orbit the round one"
        )

        val red = scripted.inputs.first { candidateOf(it) == 2 }

        assertTrue("system: \"red-geometric\" (" in red, red)
        assertTrue("the photograph: tone \"none\" in every shape" in red, "the red system is asked for no tone")
        assertFalse("the photograph tone \"deep\"" in red, "and is not told to keep the tone of its plan")
    }

    @Test
    fun `a studio that offers no system asks for the plain concepts, whatever the plans on file`() = testApplication {
        val scripted = ScriptedGemini { _, input, _ -> goodAnswerFor(input) }
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":2}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertTrue(job.events("candidateStarted").all { it.data!!["system"] == null })
        assertTrue(scripted.inputs.none { "system: \"" in it })
    }

    @Test
    fun `the studio as it runs offers every system of the files`() {
        val app = layoutApp(dir, ScriptedGemini { _, input, _ -> goodAnswerFor(input) }, designSystems = systemPlanIds)
        assertEquals(systemPlanIds, app.designSystems)
        assertEquals(systemPlanIds, app.designSystemSpecs.map { it.id })
        // The look of the seeded campaign is a pack shot: without the trial of the systems on its photograph (SystemTrial.kt,
        // which a job makes) the script system is the one its second candidate carries.
        val context = runBlocking { app.layoutContexts.layoutContext(GOLDEN) }
        val look = runBlocking { app.designPictures.designLook(context, send = false) }
        assertEquals(PictureKind.PACK_SHOT, look.kind)
        assertEquals(
            listOf(null, "flash-script"),
            conceptsFor(2, look.kind, context.proof.tokens, 0, TypeSet.entries, systemSpecs).map { it.system }
        )
    }
}
