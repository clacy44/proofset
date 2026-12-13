package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.generate.gemini.geminiDirectionSchema
import io.github.clacy44.creative.pipeline.generate.gemini.geminiPlanSchema
import io.github.clacy44.creative.pipeline.template.plan.concept.cellsFor
import io.github.clacy44.creative.pipeline.template.plan.concept.directionOfCell
import io.github.clacy44.creative.pipeline.template.plan.concept.lightRolesOf
import io.github.clacy44.creative.pipeline.template.plan.direct.ReferenceDirection
import io.github.clacy44.creative.pipeline.template.plan.mend.CorrectedPlan
import io.github.clacy44.creative.pipeline.template.plan.direct.codec.encodeDirected
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LogoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.directionSystemPrompt
import io.github.clacy44.creative.pipeline.template.plan.prompt.planSystemPrompt
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioTestApplication
import io.github.clacy44.creative.studio.design.look.LookScript
import io.github.clacy44.creative.studio.design.look.lookApp
import io.github.clacy44.creative.studio.design.look.lookNames
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobEvent
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.production.FAKE_KEY
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** The campaign of the second example brand, whose strip at 320x50 still fails with the longest copy as the laws draw it (MigaSol's no longer does: the strip is built in the family's type with a note). */
private const val SUMMER = "summer-refresh"

/** The word an answer file and an event call an art direction. */
private const val DIRECTION = "direction"

/** The line that ends every repair request of a direction. */
private const val RETURN_LINE = "Return the whole corrected direction as one JSON object: name, idea and direction. Keep this candidate's style, density and cell."

/**
 * The job that asks a model for an art direction (LAYOUT_PATH): every answer is scripted over the real Gemini writer, and
 * no call leaves the process.
 */
@Tag("slow")
class LayoutDirectedTest {
    @TempDir
    lateinit var dir: Path

    private fun schemaOf(body: JsonObject): JsonObject = body.getValue("response_format").jsonObject.getValue("schema").jsonObject

    private fun schemaOf(body: String): JsonObject = schemaOf(studioJson.parseToJsonElement(body).jsonObject)

    private fun systemOf(body: String): String =
        studioJson.parseToJsonElement(body).jsonObject.getValue("system_instruction").jsonPrimitive.content

    private fun isDirectionCall(body: JsonObject): Boolean = schemaOf(body) == geminiDirectionSchema()

    /**
     * The direction a model would write for the first candidate of the first job of [app] when the request names [style]
     * and [density]: one that honors the cell the studio assigns it (the reference directions are the examples of a style,
     * not the cells of a request, and a cell fault refuses them).
     */
    private suspend fun answerFor(app: StudioApp, style: Style, density: Density, campaign: String = GOLDEN): DirectedAnswer {
        val light = lightRolesOf(app.renderContexts.forBrand(app.campaigns.require(campaign).brandId).tokens)
        val cell = cellsFor(1, style, density, 0, emptySet(), light).single().cell

        return DirectedAnswer("Warm Morning", "A morning that starts with the product.", directionOfCell(style, density, cell, light))
    }

    /** The style and density of the first request of [campaign] whose first cell is a full photograph with a tone, and the answer that honors it. */
    private suspend fun tintedFullFor(app: StudioApp, campaign: String): Triple<Style, Density, DirectedAnswer> {
        for (style in Style.entries)
            for (density in Density.entries) {
                val answer = answerFor(app, style, density, campaign)
                val photo = answer.direction.photo

                if (answer.direction.arrangement == Arrangement.FULL && photo.tone != PictureTone.NONE)
                    return Triple(style, density, answer)
            }

        error("no style and density of ${campaign} has a full photograph with a tone for its first cell")
    }

    /** The plan saved for the full, toned answer of [campaign], and the sentences of the laws' notes told as mends of the job. */
    private suspend fun StudioTestApplication.savedTintedFull(campaign: String): Pair<LayoutPlan, List<String>> {
        var written: DirectedAnswer? = null
        val scripted = ScriptedGemini { _, _, _ -> modelReply(encodeDirected(checkNotNull(written))) }
        val app = layoutApp(dir, scripted, extra = mapOf(LAYOUT_PATH_SETTING to "directed"))
        val (style, density, answer) = tintedFullFor(app, campaign)
        written = answer
        application { studioModule(app) }
        val body = "{\"count\":1,\"style\":\"${style.directionWord()}\",\"density\":\"${density.directionWord()}\"}"
        val job = app.awaitJob(client.startLayouts(campaign, body))
        val refusals = job.events("layoutRefused").joinToString { it.data.toString() }
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error + refusals)

        val layoutId = job.events("layoutSaved").single().data!!.getValue("layoutId").jsonPrimitive.content
        val found = app.layouts.lookup(layoutId) as LayoutLookup.Found
        val told = job.events("layoutMended")
            .flatMap { it.data!!.getValue("mends").jsonArray.map { mend -> mend.jsonObject } }
            .filter { it.str("kind") == "lawNote" }
            .map { it.str("sentence") }

        return found.accepted.plan to told
    }

    private suspend fun StudioTestApplication.run(app: StudioApp, body: String, campaign: String = GOLDEN): Job {
        application { studioModule(app) }

        return app.awaitJob(client.startLayouts(campaign, body))
    }

    private fun answerFile(app: StudioApp, job: Job, index: Int, attempt: Int): JsonObject =
        studioJson.parseToJsonElement(
            Files.readString(app.workspace.root.resolve("layouts/answers/${job.id}-$index-$attempt.json"))
        ).jsonObject

    /** The text of every request's first call of each candidate: [bodies] and [inputs] of [scripted], by candidate. */
    private fun firstBodies(scripted: ScriptedGemini): Map<Int, String> =
        scripted.bodies.indices.reversed().associate { candidateOf(scripted.inputs[it]) to scripted.bodies[it] }

    private fun keysOf(event: JobEvent): Set<String> = event.data?.keys.orEmpty()

    // The plain path, the way back: the word "plain" and a word that is not understood send what was always sent.

    private suspend fun StudioTestApplication.plainRun(extra: Map<String, String>) {
        val scripted = ScriptedGemini { _, input, _ -> goodAnswerFor(input) }
        val app = layoutApp(dir, scripted, extra = extra)
        val job = run(app, "{\"count\":1}")
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)

        val body = scripted.bodies.single()
        assertEquals(planSystemPrompt(), systemOf(body))
        assertEquals(geminiPlanSchema(), schemaOf(body))
        assertTrue("YOUR CONCEPT" in scripted.inputs.single(), scripted.inputs.single())
        assertFalse("art direction" in scripted.inputs.single())

        assertEquals(
            listOf("stageStarted", "candidateStarted", "providerCall", "stageStarted", "layoutSaved", "stageFinished"),
            job.events.map { it.type }.filter { it != "queued" && it != "started" && it != "finished" },
            job.events.toString()
        )
        assertEquals(setOf("count", "provider", "model", "promptVersion"), keysOf(job.events.first { it.type == "stageStarted" }))
        assertEquals(
            setOf("index", "family", "wordsOn", "concept"),
            keysOf(job.events("candidateStarted").single())
        )
        assertEquals(
            setOf("provider", "model", "purpose", "index", "attempt", "ms", "ok", "kind", "pictures", "thinkingLevel"),
            keysOf(job.events("providerCall").single()).filter { !it.endsWith("Tokens") && it != "replyStatus" }.toSet()
        )
        assertFalse("path" in keysOf(job.events("layoutSaved").single()))

        val file = answerFile(app, job, 1, 1)
        assertFalse("answerKind" in file.keys, file.keys.toString())
        assertEquals("accepted", file.str("outcome"))

        val layoutId = job.events("layoutSaved").single().data!!.getValue("layoutId").jsonPrimitive.content
        val found = app.layouts.lookup(layoutId) as LayoutLookup.Found
        assertNull(found.layout.provenance.path)
        assertNull(found.accepted.plan.direction)
    }

    @Test
    fun `with LAYOUT_PATH plain a candidate is asked for a plan as it always was`() = testApplication {
        plainRun(mapOf(LAYOUT_PATH_SETTING to "plain"))
    }

    @Test
    fun `the word plain, in any case and with spaces, asks for plans too`() = testApplication {
        plainRun(mapOf(LAYOUT_PATH_SETTING to "  PlAiN "))
    }

    @Test
    fun `a word that is not understood asks for plans and nothing new`() = testApplication {
        plainRun(mapOf(LAYOUT_PATH_SETTING to "directly"))
    }

    // The directed path: a direction that honors the candidate's cell is the answer.

    private suspend fun StudioTestApplication.savedDirection(style: Style, density: Density) {
        var answer: DirectedAnswer? = null
        val scripted = ScriptedGemini { _, _, _ -> modelReply(encodeDirected(checkNotNull(answer))) }
        val app = layoutApp(dir, scripted, extra = mapOf(LAYOUT_PATH_SETTING to "directed"))
        val written = answerFor(app, style, density)
        answer = written
        val job = run(app, "{\"count\":1,\"style\":\"${style.directionWord()}\",\"density\":\"${density.directionWord()}\"}")
        val refusals = job.events("layoutRefused").joinToString { it.data.toString() }
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error + refusals)

        val body = scripted.bodies.single()
        assertEquals(directionSystemPrompt(), systemOf(body))
        assertEquals(geminiDirectionSchema(), schemaOf(body))
        assertTrue("CANDIDATE 1 OF 1" in scripted.inputs.single(), scripted.inputs.single())

        val asked = job.events.first { it.type == "stageStarted" }
        assertEquals("directed", asked.data!!.getValue("path").jsonPrimitive.content)
        val started = job.events("candidateStarted").single()
        assertEquals("directed", started.data!!.getValue("path").jsonPrimitive.content)
        assertEquals(style.directionWord(), started.data.getValue("style").jsonPrimitive.content)
        assertEquals(density.directionWord(), started.data.getValue("density").jsonPrimitive.content)
        assertTrue(started.data.getValue("cell").jsonObject.isNotEmpty(), started.data.toString())
        assertTrue(started.message.startsWith("Layout 1 is asked for an art direction: ${style.directionWord()}"), started.message)
        assertEquals(DIRECTION, job.events("providerCall").single().data!!.getValue("answer").jsonPrimitive.content)

        val saved = job.events("layoutSaved").single()
        assertEquals("directed", saved.data!!.getValue("path").jsonPrimitive.content)
        val layoutId = saved.data.getValue("layoutId").jsonPrimitive.content
        val found = app.layouts.lookup(layoutId) as LayoutLookup.Found
        val plan = found.accepted.plan
        val stamped = written.direction.copy(style = style, density = density, system = null)
        assertEquals(stamped, plan.direction, "the stored plan carries the direction with the studio's style and density")
        assertEquals("directed", found.layout.provenance.path)
        assertEquals(style.directionWord(), found.layout.provenance.style)
        assertEquals(density.directionWord(), found.layout.provenance.density)

        val file = answerFile(app, job, 1, 1)
        assertEquals(DIRECTION, file.str("answerKind"))
        assertEquals("accepted", file.str("outcome"))

        // The laws' notes are told as mends of the kind lawNote.
        // A note about a device is told word for word or by the sentence that stands for it where it is not true of every creative of its class.
        val mends = job.events("layoutMended").flatMap { it.data!!.getValue("mends").jsonArray.map { mend -> mend.jsonObject } }
        val told = mends.map { it.str("sentence") }
        val notes = expandDirection(stamped, DirectionCampaign(plan.name, plan.idea, plan.type, PictureKind.PACK_SHOT)).notes.map { it.sentence }
        assertEquals(emptyList(), untoldNotes(notes, told), "the notes of the laws that are not told, of $notes, in $told")
        assertTrue(mends.any { it.str("kind") == "lawNote" }, "the laws' notes are told as mends of the kind lawNote")

        // What is told of the devices is true of what every creative of the campaign draws.
        val checked = checkDeviceSentences(told, drawingsOf(app, app.campaigns.require(GOLDEN), layoutId))
        assertEquals(emptyList(), checked.falseLines, "the device sentences told of the saved design")
    }

    @Test
    fun `a geometric direction in a rich design is saved as a directed design`() = testApplication {
        savedDirection(Style.GEOMETRIC, Density.RICH)
    }

    @Test
    fun `an organic direction in a balanced design is saved as a directed design`() = testApplication {
        savedDirection(Style.ORGANIC, Density.BALANCED)
    }

    @Test
    fun `a bold direction in a rich design is saved as a directed design`() = testApplication {
        savedDirection(Style.BOLD, Density.RICH)
    }

    @Test
    fun `a photo-led direction in a quiet design is saved as a directed design`() = testApplication {
        savedDirection(Style.PHOTO_LED, Density.QUIET)
    }

    @Test
    fun `for a pack shot campaign a full, toned answer is saved with the photograph's tone none and a window that is not the whole artboard in the five roomy classes, and the laws' two notes are told`() = testApplication {
        val (plan, told) = savedTintedFull(GOLDEN)

        for (shape in planShapes) {
            val picture = checkNotNull(plan.layouts[shape]?.picture) { "no photograph in ${shape.name}" }

            assertEquals(PictureTone.NONE, picture.tone, shape.name)
            assertTrue(picture.area.w < GRID || picture.area.h < GRID, "${shape.name}: the photograph is not the whole artboard")
        }

        assertTrue(told.any { "recolor the product" in it }, "the note of the tone is told in ${told}")
        assertTrue(told.any { "the words never lie on it" in it }, "the note of the window is told in ${told}")
    }

    @Test
    fun `for a scene campaign the same full, toned answer is saved as it was, with its tone and no note of a pack shot`() = testApplication {
        val (plan, told) = savedTintedFull("summer-refresh")
        val direction = checkNotNull(plan.direction)

        for (shape in planShapes)
            assertEquals(direction.photo.tone, plan.layouts[shape]?.picture?.tone, shape.name)

        assertTrue(told.none { "recolor the product" in it || "the words never lie on it" in it }, "no note of a pack shot in ${told}")
    }

    // The mixed path and the systems.

    @Test
    fun `a mixed job asks the first two candidates for a direction and the third for a plan`() = testApplication {
        val scripted = ScriptedGemini { _, _, body -> if (isDirectionCall(body)) modelReply("not an art direction") else modelReply("not a plan") }
        val app = layoutApp(dir, scripted, extra = mapOf(LAYOUT_PATH_SETTING to "Mixed"))
        val job = run(app, "{\"count\":3}")

        val first = firstBodies(scripted)
        assertEquals(setOf(1, 2, 3), first.keys)

        for (candidate in listOf(1, 2)) {
            assertEquals(geminiDirectionSchema(), schemaOf(first.getValue(candidate)), "candidate $candidate")
            assertEquals(directionSystemPrompt(), systemOf(first.getValue(candidate)))
        }

        assertEquals(geminiPlanSchema(), schemaOf(first.getValue(3)))
        assertEquals(planSystemPrompt(), systemOf(first.getValue(3)))

        val started = job.events("candidateStarted").associateBy { it.data!!.getValue("index").jsonPrimitive.content.toInt() }
        assertEquals("directed", started.getValue(1).data!!.getValue("path").jsonPrimitive.content)
        assertEquals("directed", started.getValue(2).data!!.getValue("path").jsonPrimitive.content)
        assertFalse("path" in keysOf(started.getValue(3)))
        assertEquals("mixed", job.events.first { it.type == "stageStarted" }.data!!.getValue("path").jsonPrimitive.content)
    }

    @Test
    fun `a directed job asks every candidate for a direction, also one whose concept carries a studio system`() = testApplication {
        val scripted = ScriptedGemini { _, _, body -> if (isDirectionCall(body)) modelReply("not an art direction") else modelReply("not a plan") }
        val app = layoutApp(dir, scripted, extra = mapOf(LAYOUT_PATH_SETTING to "directed"), designSystems = listOf("flash-script"))
        val job = run(app, "{\"count\":3}")

        val first = firstBodies(scripted)
        assertEquals(setOf(1, 2, 3), first.keys)

        for (candidate in 1..3) {
            assertEquals(geminiDirectionSchema(), schemaOf(first.getValue(candidate)), "candidate $candidate")
            assertEquals(directionSystemPrompt(), systemOf(first.getValue(candidate)))
        }

        val started = job.events("candidateStarted").associateBy { it.data!!.getValue("index").jsonPrimitive.content.toInt() }

        for (candidate in 1..3) {
            assertEquals("directed", started.getValue(candidate).data!!.getValue("path").jsonPrimitive.content)
            assertFalse("system" in keysOf(started.getValue(candidate)), "a directed candidate carries no system")
        }
    }

    @Test
    fun `three directed candidates of one job get three different cells and, with no style asked, three different styles in rounds 0 to 3`() = testApplication {
        val app = layoutApp(dir, ScriptedGemini { _, _, _ -> modelReply("unused") })
        val lightRoles = lightRolesOf(app.renderContexts.forBrand("migasol").tokens)

        for (round in 0..3) {
            val cells = cellsFor(3, null, null, round, emptySet(), lightRoles, defaulted = false)
            assertEquals(3, cells.map { it.cell }.toSet().size, "round $round cells")
            assertEquals(3, cells.map { it.style }.toSet().size, "round $round styles")
        }
    }

    // The answers that are no direction.

    @Test
    fun `an answer that is not JSON is asked again with the not-read text and no drawing`() = testApplication {
        var written: DirectedAnswer? = null
        val scripted = ScriptedGemini { call, _, _ ->
            modelReply(if (call == 1) "I would rather talk about the weather." else encodeDirected(checkNotNull(written)))
        }
        val app = layoutApp(dir, scripted, extra = mapOf(LAYOUT_PATH_SETTING to "directed"))
        written = answerFor(app, Style.GEOMETRIC, Density.RICH)
        val job = run(app, "{\"count\":1,\"style\":\"geometric\",\"density\":\"rich\"}")
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)

        val refused = job.events("layoutRefused").single()
        assertEquals("answer", refused.data!!.getValue("stage").jsonPrimitive.content)
        assertEquals(false, refused.data.getValue("final").jsonPrimitive.content.toBoolean())
        assertTrue(job.events("layoutMended").all { it.data!!.getValue("attempt").jsonPrimitive.content == "2" }, "nothing was expanded for the first answer")

        val again = scripted.inputs[1]
        assertTrue("The answer could not be read as an art direction for these reasons:" in again, again)
        assertTrue("Your previous answer:" in again)
        assertTrue(RETURN_LINE in again)
        assertFalse("Return the whole corrected plan as JSON only." in again)
        assertEquals(2, scripted.pictures[1].size, "no drawing goes with the call: only the campaign's two photographs")
        assertEquals("directed", job.events("layoutSaved").single().data!!.getValue("path").jsonPrimitive.content)
        assertEquals(2, job.events("layoutSaved").single().number("attempts"))

        val first = answerFile(app, job, 1, 1)
        assertEquals("refusedAsAnswer", first.str("outcome"))
        assertEquals(DIRECTION, first.str("answerKind"))
        val second = answerFile(app, job, 1, 2)
        assertEquals("repair", second.str("kind"))
        assertEquals(DIRECTION, second.str("answerKind"))
        assertEquals("accepted", second.str("outcome"))
    }

    @Test
    fun `a direction that holds a key is refused at once, and the key is nowhere in the files or the events`() = testApplication {
        var answer: DirectedAnswer? = null
        val scripted = ScriptedGemini { _, _, _ -> modelReply(encodeDirected(checkNotNull(answer))) }
        val app = layoutApp(dir, scripted, extra = mapOf(LAYOUT_PATH_SETTING to "directed"))
        answer = answerFor(app, Style.GEOMETRIC, Density.RICH).let { it.copy(idea = "Do not use $FAKE_KEY here") }
        val job = run(app, "{\"count\":1}")
        assertEquals(JobStatus.FAILED, job.status)

        assertEquals(1, scripted.calls.get(), "an answer that repeats a key is never sent back")
        assertTrue(app.layouts.ids().isEmpty())
        val file = answerFile(app, job, 1, 1)
        assertEquals("refusedAsAnswer", file.str("outcome"))
        assertFalse(FAKE_KEY in file.toString(), "the key is not in the answer file")
        assertFalse(FAKE_KEY in job.events.toString(), "the key is not in the events")
    }

    @Test
    fun `a direction the rules refuse is refused at the rules stage with no expansion`() = testApplication {
        var answer: DirectedAnswer? = null
        val scripted = ScriptedGemini { _, _, _ -> modelReply(encodeDirected(checkNotNull(answer))) }
        val app = layoutApp(dir, scripted, extra = mapOf(LAYOUT_PATH_SETTING to "directed"))
        answer = answerFor(app, Style.GEOMETRIC, Density.RICH).copy(name = "x")
        val job = run(app, "{\"count\":1}")
        assertEquals(JobStatus.FAILED, job.status)

        assertEquals("rules", job.events("layoutRefused").first().data!!.getValue("stage").jsonPrimitive.content)
        assertTrue(job.events("layoutMended").isEmpty(), "nothing was expanded, so no law spoke")
        assertEquals("refusedByRules", answerFile(app, job, 1, 1).str("outcome"))
    }

    // The second round: a direction is asked again, whole.

    /** The reference direction as a model writes it: with no style, no density and no system. */
    private fun stripped(reference: ReferenceDirection): DirectedAnswer =
        reference.answer.let { it.copy(direction = it.direction.copy(style = null, density = null, system = null)) }

    @Test
    fun `a direction that breaks its cell and fails a size is asked again with the direction, the faults by class and a drawing`() = testApplication {
        val navy = stripped(referenceDirections[3])
        var written: DirectedAnswer? = null
        val scripted = ScriptedGemini { call, _, _ -> modelReply(encodeDirected(if (call == 1) navy else checkNotNull(written))) }
        val app = layoutApp(dir, scripted, extra = mapOf(LAYOUT_PATH_SETTING to "directed"))
        written = answerFor(app, Style.PHOTO_LED, Density.QUIET)
        val job = run(app, "{\"count\":1,\"style\":\"photoLed\",\"density\":\"quiet\"}")
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)

        val refusal = job.events("layoutRefused").single()
        assertEquals("concept", refusal.data!!.getValue("stage").jsonPrimitive.content)
        assertEquals(false, refusal.data.getValue("final").jsonPrimitive.content.toBoolean())
        assertTrue(refusal.problems().any { "this candidate's cell asks for" in it }, refusal.problems().toString())

        val again = scripted.inputs[1]
        assertTrue("Your previous direction:\n${encodeDirected(navy)}" in again, again)
        assertTrue("The layouts made from it were refused for these faults, by class of size." in again)
        assertTrue("In the whole design, your direction decides this through:" in again)
        assertTrue(RETURN_LINE in again)
        assertFalse("Return the whole corrected plan as JSON only." in again)
        assertTrue("the square shape at" in again, "the drawing of the size that failed is named: " + again)
        assertEquals(3, scripted.pictures[1].size, "one drawing, then the campaign's two photographs")
        assertTrue(answerFile(app, job, 1, 2).getValue("pictures").jsonArray.first().jsonPrimitive.content.startsWith("render 1: "))

        assertEquals(2, job.events("layoutSaved").single().number("attempts"))
        val second = answerFile(app, job, 1, 2)
        assertEquals("repair", second.str("kind"))
        assertEquals(DIRECTION, second.str("answerKind"))
        assertEquals("accepted", second.str("outcome"))
    }

    /** These corrections with [change] applied to every plan the laws expanded, before the studio corrects it. */
    private fun Corrections.changing(change: (LayoutPlan) -> LayoutPlan): Corrections {
        val corrected = plan

        return Corrections(plan = { corrected(change(it)) }, pictures = pictures, fill = fill, airy = airy, smallHeadline = smallHeadline, stance = stance)
    }

    @Test
    fun `a strip that fails at 320x50 is given back to the family's banner before the direction is refused for its cell`() = testApplication {
        val bold = stripped(referenceDirections[2])
        var written: DirectedAnswer? = null
        val scripted = ScriptedGemini { call, _, _ -> modelReply(encodeDirected(if (call == 1) bold else checkNotNull(written))) }
        val app = layoutApp(dir, scripted, extra = mapOf(LAYOUT_PATH_SETTING to "directed"))
        // The strip's button is written in three columns, which at 320 by 50 is a column under what its label needs at its smallest size: a strip that fails for real, after the false refusals of rounding are repaired.
        val corrections = app.layoutDesign.corrections
        app.layoutDesign.corrections = Corrections(
            plan = { corrections.plan(it).let { done -> CorrectedPlan(narrowStripButton(done.plan), done.mends) } },
            pictures = corrections.pictures,
            fill = corrections.fill,
            airy = corrections.airy,
            smallHeadline = corrections.smallHeadline,
            stance = corrections.stance,
            lawWords = corrections.lawWords,
            lawStory = corrections.lawStory,
            fullClear = corrections.fullClear
        )
        written = answerFor(app, Style.BOLD, Density.RICH, SUMMER)
        val job = run(app, "{\"count\":1,\"style\":\"bold\",\"density\":\"rich\"}", SUMMER)
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error + job.events("layoutRefused").joinToString { it.data.toString() })

        val refusal = job.events("layoutRefused").first()
        assertEquals("concept", refusal.data!!.getValue("stage").jsonPrimitive.content, refusal.data.toString())
        assertTrue(refusal.problems().none { "Mobile banner" in it }, "the strip fault was mended by the fallback: " + refusal.problems())
        // Both answers carry the strip that fails, so each is proved twice: as expanded, then with the family's banner.
        assertEquals(4, job.events("stageStarted").count { it.stage == "prove" }, "each of the two answers was proved twice (as expanded, then with the family's banner)")

        val again = scripted.inputs[1]
        assertTrue("the studio drew its own banner for the strip sizes." in again, again)
        assertTrue("Mobile banner" !in again.substringAfter("The layouts made from it were refused"), "the repair does not tell the fault the fallback mended")
    }

    @Test
    fun `a strip whose only fault is a finding of the picture rules is given back to the family's banner, and the design is saved with its five classes and no repair`() = testApplication {
        var written: DirectedAnswer? = null
        val scripted = ScriptedGemini { _, _, _ -> modelReply(encodeDirected(checkNotNull(written))) }
        val app = layoutApp(dir, scripted, extra = mapOf(LAYOUT_PATH_SETTING to "directed"))
        // The smallest seam: the laws' strip is given a circle for its picture window, after the studio corrects the expanded plan, so that the window
        // hides the corners of the pack shot at the strip sizes whatever the logo or its plate does (the pack step cures a cut window, not a masked one),
        // and the studio's mend of the pictures, which would redraw the window, is switched off. Nothing else is changed.
        val corrections = app.layoutDesign.corrections
        app.layoutDesign.corrections = Corrections(
            plan = { corrections.plan(it).let { done -> CorrectedPlan(maskedStripWindow(done.plan), done.mends) } },
            pictures = { _, _, _, _, _, _ -> null },
            fill = corrections.fill,
            airy = corrections.airy,
            smallHeadline = corrections.smallHeadline,
            stance = corrections.stance,
            lawWords = corrections.lawWords,
            fullClear = corrections.fullClear
        )
        written = answerFor(app, Style.GEOMETRIC, Density.RICH)
        val job = run(app, "{\"count\":1,\"style\":\"geometric\",\"density\":\"rich\"}")
        val refusals = job.events("layoutRefused").joinToString { it.data.toString() }
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error + refusals)

        assertEquals("", refusals, "no candidate was refused")
        assertEquals(1, scripted.calls.get(), "no repair request was made")

        val saved = job.events("layoutSaved").single()
        assertEquals(1, saved.number("attempts"))

        val found = app.layouts.lookup(saved.data!!.getValue("layoutId").jsonPrimitive.content) as LayoutLookup.Found
        val told = job.events("layoutMended")
            .flatMap { it.data!!.getValue("mends").jsonArray.map { mend -> mend.jsonObject } }
            .filter { it.str("kind") == "bannerFamily" }
            .map { it.str("sentence") }
        assertTrue(planShapes.all { found.accepted.plan.layouts[it] != null }, "the design keeps its five classes")
        assertNull(found.accepted.plan.layouts.strip, "the strip sizes follow the family's banner: " + told)
        assertTrue(
            told.any { it.startsWith("Strip: ") && "the picture's mask is circle" in it && "the studio drew its own banner for the strip sizes." in it },
            "the finding of the picture rules and the mend are told: " + told
        )
    }

    /** [plan] with the words of its strip in two columns and its button in three, the fewest a plan may write, so that the strip does not fit at 320 by 50. */
    private fun narrowStripButton(plan: LayoutPlan): LayoutPlan {
        val strip = checkNotNull(plan.layouts.strip)
        val area = checkNotNull(strip.button.area)

        return plan.copy(layouts = plan.layouts.copy(strip = strip.copy(text = strip.text.copy(area = strip.text.area.copy(w = 2)), button = strip.button.copy(area = area.copy(w = 3)))))
    }

    /** [plan] with the picture window of its strip a circle, which hides the corners of the product whatever size the logo's plate is. */
    private fun maskedStripWindow(plan: LayoutPlan): LayoutPlan {
        val strip = checkNotNull(plan.layouts.strip)

        return plan.copy(layouts = plan.layouts.copy(strip = strip.copy(picture = strip.picture?.copy(mask = PictureMask.CIRCLE))))
    }

    @Test
    fun `a second direction that looks like the first design of its request is refused with the directed sentence, and its repair in its own cell is saved`() = testApplication {
        lateinit var app: StudioApp
        val written = mutableMapOf<Int, DirectedAnswer>()
        val scripted = ScriptedGemini { _, input, _ ->
            val candidate = candidateOf(input)

            if (candidate == 2 && "Your previous direction:" !in input) {
                // Candidate 2 is first asked once candidate 1 is saved, so that the first has passed when the second is judged.
                while (app.jobRunner.active(GOLDEN).none { job -> job.events.any { it.type == "layoutSaved" } })
                    delay(50)
            }

            modelReply(encodeDirected(checkNotNull(written[candidate])))
        }
        app = layoutApp(dir, scripted, extra = mapOf(LAYOUT_PATH_SETTING to "directed"))
        val light = lightRolesOf(app.renderContexts.forBrand("migasol").tokens)
        cellsFor(2, null, null, 0, emptySet(), light, defaulted = false).forEachIndexed { place, candidate ->
            written[place + 1] = DirectedAnswer("Warm Morning ${place + 1}", "A morning that starts with the product.", directionOfCell(candidate.style, null, candidate.cell, light))
        }

        // The laws expand the two directions to the same plan, the first time each is asked: what is judged is then the same design twice.
        val shared = AtomicReference<LayoutPlan?>()
        val expanded = AtomicInteger()
        app.layoutDesign.corrections = app.layoutDesign.corrections.changing { plan ->
            when (expanded.incrementAndGet()) {
                1 -> plan.also { shared.set(it) }
                2 -> checkNotNull(shared.get())
                else -> plan
            }
        }
        val job = run(app, "{\"count\":2}")
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error + job.events("layoutRefused").joinToString { it.data.toString() })

        // Only the plan shared with the first candidate is alike: the repair is candidate 2's own direction, expanded, and
        // its cell differs from the first's in at least two of the five axes.
        val refusals = job.events("layoutRefused").filter { "direction: this design looks like" in it.problems().joinToString() }
        assertEquals(1, refusals.size, job.events("layoutRefused").joinToString("\n") { it.data.toString().take(700) })
        val refusal = refusals.single()
        assertEquals(2, refusal.number("index"), job.events("layoutRefused").joinToString("\n") { it.data.toString() })
        assertEquals("concept", refusal.data!!.getValue("stage").jsonPrimitive.content)
        val sentence = refusal.problems().single()
        assertTrue(
            sentence.startsWith("direction: this design looks like another design of this request that has already passed; make it differ in at least two of skeleton, riders, ground, photograph position and type contrast, as this candidate's cell asks: "),
            sentence
        )
        val repairs = scripted.inputs.filter { candidateOf(it) == 2 && "Your previous direction:" in it }
        val again = repairs.first()
        assertTrue(sentence in again, "the repair holds the sentence")
        val aboutArrangement = repairs.drop(1).all { "This layout has the same arrangement as layout" in it }
        assertTrue(aboutArrangement, "a request after the repair asks about the arrangement")
        assertFalse(refusal.data!!.getValue("final").jsonPrimitive.content.toBoolean())
        assertEquals(listOf(1, 2), job.events("layoutSaved").map { it.number("index") }.sorted(), "the repaired candidate 2 is its own and is saved")
    }

    @Test
    fun `a revision of a directed design is asked as a direction with the stored one, and the source's style and density are stamped`() = testApplication {
        var first: DirectedAnswer? = null
        var revised: DirectedAnswer? = null
        val scripted = ScriptedGemini { _, input, _ ->
            modelReply(encodeDirected(checkNotNull(if ("THE DIRECTION TO REVISE" in input) revised else first)))
        }
        val app = layoutApp(dir, scripted, extra = mapOf(LAYOUT_PATH_SETTING to "directed"))
        first = answerFor(app, Style.GEOMETRIC, Density.RICH)
        revised = first.copy(direction = first.direction.copy(logo = LogoDirection(size = LogoSize.LARGE)))
        application { studioModule(app) }

        val source = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1,\"style\":\"geometric\",\"density\":\"rich\"}"))
        assertEquals(JobStatus.SUCCEEDED, source.status, source.error)
        val sourceId = source.events("layoutSaved").single().data!!.getValue("layoutId").jsonPrimitive.content

        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1,\"fromLayoutId\":\"$sourceId\",\"direction\":\"make the logo larger\"}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error + job.events("layoutRefused").joinToString { it.data.toString() })

        val body = scripted.bodies.last()
        assertEquals(directionSystemPrompt(), systemOf(body))
        assertEquals(geminiDirectionSchema(), schemaOf(body))
        val input = scripted.inputs.last()
        assertTrue("THE DIRECTION TO REVISE" in input, input)
        assertTrue(encodeDirected(first) in input, "the stored direction goes without style, density and system")
        assertTrue("\"make the logo larger\"" in input)
        assertTrue(job.events("candidateStarted").isEmpty(), "a revision has no concept")

        val saved = job.events("layoutSaved").single()
        assertEquals("directed", saved.data!!.getValue("path").jsonPrimitive.content)
        val found = app.layouts.lookup(saved.data.getValue("layoutId").jsonPrimitive.content) as LayoutLookup.Found
        assertEquals("directed", found.layout.provenance.path)
        assertEquals(sourceId, found.layout.provenance.fromLayoutId)
        assertEquals("geometric", found.layout.provenance.style)
        assertEquals("rich", found.layout.provenance.density)
        assertEquals(revised.direction.copy(style = Style.GEOMETRIC, density = Density.RICH, system = null), found.accepted.plan.direction)
    }

    @Test
    fun `a look at a directed design is recorded and no call asks for a mended layout`() = testApplication {
        var written: DirectedAnswer? = null
        val script = LookScript(
            looks = { _, _ -> modelReply(lookNames("overProduct", 1)) },
            layout = { _, _, _ -> modelReply(encodeDirected(checkNotNull(written))) }
        )
        val app = lookApp(dir, script.gemini, mode = "on", extra = mapOf(LAYOUT_PATH_SETTING to "directed"))
        written = answerFor(app, Style.GEOMETRIC, Density.RICH)
        val job = run(app, "{\"count\":1,\"style\":\"geometric\",\"density\":\"rich\"}")
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error + job.events("layoutRefused").joinToString { it.data.toString() })

        assertEquals(1, script.lookCalls.get(), "the design is looked at once")
        assertEquals(1, script.layoutCalls.get(), "and no call asks for a mended layout")
        assertTrue(job.events("providerCall").none { it.data!!.str("kind") == "lookRepair" })
        val looked = job.events("layoutLooked").single()
        assertEquals("recorded", looked.data!!.getValue("outcome").jsonPrimitive.content)
        val layoutId = job.events("layoutSaved").single().data!!.getValue("layoutId").jsonPrimitive.content
        val found = app.layouts.lookup(layoutId) as LayoutLookup.Found
        assertEquals("recorded", found.layout.provenance.look!!.outcome)
    }
}
