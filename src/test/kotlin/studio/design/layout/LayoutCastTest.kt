package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.generate.gemini.geminiCastSchema
import io.github.clacy44.creative.pipeline.generate.gemini.geminiDirectionSchema
import io.github.clacy44.creative.pipeline.template.plan.concept.CandidateCell
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.CastAnswer
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.CastCell
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.CastRules
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.campaignOffsetOf
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.castCells
import io.github.clacy44.creative.pipeline.template.plan.concept.cellGridOf
import io.github.clacy44.creative.pipeline.template.plan.concept.cellsFor
import io.github.clacy44.creative.pipeline.template.plan.concept.directionOfCell
import io.github.clacy44.creative.pipeline.template.plan.concept.lightRolesOf
import io.github.clacy44.creative.pipeline.template.plan.concept.splitSkeletons
import io.github.clacy44.creative.pipeline.template.plan.direct.codec.encodeDirected
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LineEnd
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.model.UprightSide
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.Skeleton
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.prompt.cast.CAST_PROMPT_VERSION
import io.github.clacy44.creative.pipeline.template.plan.prompt.cast.castSystemPrompt
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.cellPhrases
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioTestApplication
import io.github.clacy44.creative.studio.design.model.GenerateLayoutsRequest
import io.github.clacy44.creative.studio.design.model.MadeLayoutView
import io.github.clacy44.creative.studio.design.picture.DesignLook
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.job.JobContext
import io.github.clacy44.creative.studio.job.LiveJob
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** The word an answer file and an event call the cast of a request. */
private const val CAST = "cast"

/**
 * The job that asks a model to cast its request (LAYOUT_CAST=model) before any candidate is asked: every answer is
 * scripted over the real Gemini writer, and no call leaves the process.
 */
@Tag("slow")
class LayoutCastTest {
    @TempDir
    lateinit var dir: Path

    private val directed = mapOf(LAYOUT_PATH_SETTING to "directed", LAYOUT_CAST_SETTING to "model")

    private fun schemaOf(body: JsonObject): JsonObject = body.getValue("response_format").jsonObject.getValue("schema").jsonObject

    private fun isCast(body: JsonObject): Boolean = schemaOf(body) == geminiCastSchema()

    private fun castText(answer: CastAnswer): String = studioJson.encodeToString(CastAnswer.serializer(), answer)

    private suspend fun lightRolesOf(app: StudioApp): Set<Role> =
        lightRolesOf(app.renderContexts.forBrand(app.campaigns.require(GOLDEN).brandId).tokens)

    /**
 * A cast cell of [style] in [skeleton] that keeps to the grid of its style: the first riders (none, so that the fit of the
 * photograph stays short), the first ground and the last contrast it offers.
 */
    private fun cellOf(light: Set<Role>, style: Style, skeleton: Skeleton, end: LineEnd, upright: UprightSide, reason: String): CastCell {
        val grid = cellGridOf(style, null, light)
        val riders = if (skeleton in splitSkeletons) grid.riders.first().toList() else emptyList()

        return CastCell(style, skeleton, riders, grid.groundsFor(skeleton).first(), end, upright, grid.contrasts.last(), reason)
    }

    private fun cast(light: Set<Role>) = CastAnswer(
        listOf(
            cellOf(light, Style.BOLD, Skeleton.SPLIT_STRAIGHT, LineEnd.START, UprightSide.TOP, "Maximum noise: paint across a red field."),
            cellOf(light, Style.GEOMETRIC, Skeleton.SPLIT_DIAGONAL, LineEnd.END, UprightSide.TOP, "Flame energy on a steep cut."),
            cellOf(light, Style.PHOTO_LED, Skeleton.FULL_TINTED, LineEnd.START, UprightSide.BOTTOM, "The photograph fills the frame.")
        )
    )

    private fun rulesOf(light: Set<Role>) = CastRules(3, null, null, 0, light, campaignId = GOLDEN, defaulted = false)

    /** The direction a model would write for the first candidate of [kept]: one that honors the cell the cast gave it. */
    private fun firstAnswer(light: Set<Role>, kept: CandidateCell): DirectedAnswer =
        DirectedAnswer("Warm Morning", "A morning that starts with the product.", directionOfCell(kept.style, null, kept.cell, light))

    private suspend fun StudioTestApplication.run(app: StudioApp, body: String = "{\"count\":3}"): Job {
        application { studioModule(app) }

        return app.awaitJob(client.startLayouts(GOLDEN, body))
    }

    private fun answerFile(app: StudioApp, job: Job, index: Int, attempt: Int): JsonObject {
        val file = app.workspace.root.resolve("layouts/answers/${job.id}-$index-$attempt.json")

        return studioJson.parseToJsonElement(Files.readString(file)).jsonObject
    }

    private fun castRequests(scripted: ScriptedGemini): Int = scripted.bodies.count { isCast(studioJson.parseToJsonElement(it).jsonObject) }

    private fun candidateRequest(scripted: ScriptedGemini, candidate: Int): String =
        scripted.inputs.first { "CANDIDATE $candidate OF" in it }

    @Test
    fun `a cast that is kept whole is told, steers each candidate's request and is stored with its provenance`() = testApplication {
        var light: Set<Role> = emptySet()
        var first: DirectedAnswer? = null
        val scripted = ScriptedGemini { _, input, body ->
            when {
                isCast(body) -> modelReply(castText(cast(light)))
                "CANDIDATE 1 OF" in input && !isRepair(input) -> modelReply(encodeDirected(checkNotNull(first)))
                else -> modelReply("not an art direction")
            }
        }
        val app = layoutApp(dir, scripted, extra = directed)
        light = lightRolesOf(app)
        val expected = castCells(cast(light), rulesOf(light))
        assertTrue(expected.picks.all { it.byModel }, "the scripted cast is one that the checks keep: ${expected.notes}")
        first = firstAnswer(light, expected.picks[0].cell)
        val job = run(app)

        // The first call is the cast: its own prompt and schema, no picture, then the candidates' calls.
        val castBody = studioJson.parseToJsonElement(scripted.bodies[0]).jsonObject
        assertTrue(isCast(castBody))
        assertEquals(castSystemPrompt(), castBody.getValue("system_instruction").jsonPrimitive.content)
        assertTrue(scripted.pictures[0].isEmpty())
        assertTrue(scripted.bodies.drop(1).all { !isCast(studioJson.parseToJsonElement(it).jsonObject) })
        assertEquals(1, scripted.bodies.count { isCast(studioJson.parseToJsonElement(it).jsonObject) })

        for ((place, pick) in expected.picks.withIndex()) {
            val request = candidateRequest(scripted, place + 1)

            assertTrue("style: ${pick.cell.style.directionWord()}" in request, request)

            for (phrase in cellPhrases(pick.cell.cell))
                assertTrue("${phrase.axis}: ${phrase.phrase}" in request, "${phrase.axis} of layout ${place + 1}")
        }

        val call = job.events("providerCall").single { it.data?.get("kind")?.jsonPrimitive?.content == CAST }
        assertEquals(CAST, call.data!!.getValue("answer").jsonPrimitive.content)
        assertEquals("0", call.data.getValue("index").jsonPrimitive.content)
        assertEquals("true", call.data.getValue("ok").jsonPrimitive.content)
        assertEquals("0", call.data.getValue("pictures").jsonPrimitive.content)
        assertTrue(call.message.startsWith("Gemini cast the 3 layouts in "), call.message)

        val told = job.events("layoutsCast").single()
        assertEquals("model", told.data!!.getValue("by").jsonPrimitive.content)
        assertEquals("Gemini cast the 3 layouts: bold, geometric and photoLed.", told.message)
        assertFalse("notes" in told.data.keys)
        assertEquals(listOf("model", "model", "model"), told.data.getValue("cells").jsonArray.map { it.jsonObject.str("by") })
        assertTrue(told.data.getValue("cells").jsonArray.all { "note" !in it.jsonObject.keys }, "the model's places have no note")
        assertEquals("model", job.events("stageStarted").single { it.stage == "ask" }.data!!.str(CAST), "the ask stage says that a cast will be asked")
        assertTrue(job.events.indexOf(told) < job.events.indexOfFirst { it.type == "candidateStarted" })

        val started = job.events("candidateStarted").sortedBy { it.data!!.getValue("index").jsonPrimitive.content.toInt() }
        assertEquals(List(3) { "model" }, started.map { it.data!!.str(CAST) })
        assertEquals(cast(light).cells.map { it.reason }, started.map { it.data!!.str("reason") })
        assertTrue(started.all { "note" !in it.data!!.keys })

        val file = answerFile(app, job, 0, 1)
        assertEquals(CAST, file.str("answerKind"))
        assertEquals(CAST, file.str("kind"))
        assertEquals("accepted", file.str("outcome"))
        assertEquals(CAST_PROMPT_VERSION, file.getValue("promptVersion").jsonPrimitive.content.toInt())

        val refusals = job.events("layoutRefused").joinToString { it.data.toString() }
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error + refusals)
        val saved = job.events("layoutSaved").single()
        val found = app.layouts.lookup(saved.data!!.str("layoutId")) as LayoutLookup.Found
        assertEquals("model", found.layout.provenance.cast)
        assertEquals("directed", found.layout.provenance.path)
        assertEquals(Style.BOLD.directionWord(), found.layout.provenance.style)
        assertEquals(cast(light).cells[0].reason, found.layout.provenance.castReason)

        // The page reads the design's view after a reload: who cast it, the model's reason and the system in the event's words.
        val shown = app.layoutLibrary.list(GOLDEN, null).single { it.id == found.layout.id }
        val system = checkNotNull(shown.system)
        val told1 = told.data.getValue("cells").jsonArray[0].jsonObject
        assertEquals("model", shown.cast)
        assertEquals(found.layout.provenance.castReason, shown.castReason)
        assertEquals(told1.str("style"), system.style)
        assertEquals(told1.getValue("cell").jsonObject.mapValues { it.value.jsonPrimitive.content }, system.cell)
    }

    @Test
    fun `a cast refused in one place gives that place to the studio, and the event and the candidate say so`() = testApplication {
        var light: Set<Role> = emptySet()
        var answer: CastAnswer? = null
        val scripted = ScriptedGemini { _, _, body ->
            if (isCast(body)) modelReply(castText(checkNotNull(answer))) else modelReply("not an art direction")
        }
        val app = layoutApp(dir, scripted, extra = directed)
        light = lightRolesOf(app)
        val whole = cast(light)
        answer = CastAnswer(listOf(whole.cells[0], whole.cells[0].copy(reason = "The same again."), whole.cells[2]))
        val expected = castCells(answer, rulesOf(light))
        val job = run(app)

        assertEquals(listOf(true, false), expected.picks.take(2).map { it.byModel })
        assertEquals(1, expected.notes.count { "layout 2" in it && "its style is already the style of layout 1" in it })

        val told = job.events("layoutsCast").single()
        val by = told.data!!.getValue("cells").jsonArray.map { it.jsonObject.str("by") }
        assertEquals(expected.picks.map { if (it.byModel) "model" else "studio" }, by)
        assertEquals(expected.notes, told.data.getValue("notes").jsonArray.map { it.jsonPrimitive.content })
        assertEquals("both", told.data.str("by"))
        assertTrue(told.message.startsWith("Gemini cast layout"), told.message)
        assertTrue(told.message.endsWith(expected.notes.joinToString(" ")), told.message)

        val started = job.events("candidateStarted").associateBy { it.data!!.getValue("index").jsonPrimitive.content.toInt() }
        assertEquals("model", started.getValue(1).data!!.str(CAST))
        assertEquals("studio", started.getValue(2).data!!.str(CAST))
        assertNull(started.getValue(2).data!!.get("reason"))
        assertEquals(expected.picks[1].cell.style.directionWord(), started.getValue(2).data!!.str("style"))
        assertEquals("acceptedInPart", answerFile(app, job, 0, 1).str("outcome"))

        // The studio's place says why in its own sentence, on the cell of the event and on the candidate; the model's places say nothing.
        val sentence = expected.notes.single()
        val cells = told.data.getValue("cells").jsonArray.map { it.jsonObject }
        assertEquals(listOf(null, sentence, null), cells.map { it["note"]?.jsonPrimitive?.content })
        assertEquals(sentence, started.getValue(2).data!!.str("note"))
        assertNull(started.getValue(1).data!!["note"])
        assertNull(started.getValue(3).data!!["note"])
    }

    @Test
    fun `a cast that has one skeleton twice has its later place replaced, the event says so, and the three candidates are asked in three skeletons`() =
        testApplication {
            var light: Set<Role> = emptySet()
            var answer: CastAnswer? = null
            val scripted = ScriptedGemini { _, _, body ->
                if (isCast(body)) modelReply(castText(checkNotNull(answer))) else modelReply("not an art direction")
            }
            val app = layoutApp(dir, scripted, extra = directed)
            light = lightRolesOf(app)
            val whole = cast(light)
            val grid = cellGridOf(Style.BOLD, null, light)
            val diagonal = CastCell(
                Style.BOLD,
                Skeleton.SPLIT_DIAGONAL,
                grid.riders.last().toList(),
                grid.groundsFor(Skeleton.SPLIT_DIAGONAL).last(),
                LineEnd.START,
                UprightSide.TOP,
                grid.contrasts.first(),
                "Maximum noise: paint across a red field."
            )
            answer = CastAnswer(listOf(diagonal, whole.cells[1], whole.cells[2]))
            val expected = castCells(answer, rulesOf(light))
            val job = run(app)

            val sentence = "The studio chose the system of layout 2 itself, because its skeleton is already the skeleton of layout 1."

            assertEquals(listOf(true, false, true), expected.picks.map { it.byModel })
            assertEquals(listOf(sentence), expected.notes)

            val told = job.events("layoutsCast").single()
            val cells = told.data!!.getValue("cells").jsonArray.map { it.jsonObject }

            assertEquals("both", told.data.str("by"))
            assertEquals(listOf(sentence), told.data.getValue("notes").jsonArray.map { it.jsonPrimitive.content })
            assertEquals(listOf("model", "studio", "model"), cells.map { it.str("by") })
            assertEquals(listOf(null, sentence, null), cells.map { it["note"]?.jsonPrimitive?.content })
            assertEquals(1, told.data.getValue("cells").jsonArray.count { "note" in it.jsonObject.keys }, "one place is replaced")

            val skeletons = cells.map { it.getValue("cell").jsonObject.str("skeleton") }

            assertEquals(3, skeletons.toSet().size, skeletons.toString())

            val started = job.events("candidateStarted").sortedBy { it.data!!.getValue("index").jsonPrimitive.content.toInt() }

            assertEquals(skeletons, started.map { it.data!!.getValue("cell").jsonObject.str("skeleton") })
            assertEquals(sentence, started[1].data!!.str("note"))

            for ((place, skeleton) in skeletons.withIndex())
                assertTrue("skeleton: $skeleton" in candidateRequest(scripted, place + 1), "the request of candidate ${place + 1} names its skeleton")
        }

    @Test
    fun `a failed cast call leaves the studio's own cells, seeded by the campaign, and the candidates start`() = testApplication {
        val scripted = ScriptedGemini { _, _, body -> if (isCast(body)) HttpReply(500, "{}") else modelReply("not an art direction") }
        val app = layoutApp(dir, scripted, extra = directed)
        val light = lightRolesOf(app)
        val job = run(app)

        val call = job.events("providerCall").single { it.data?.get("kind")?.jsonPrimitive?.content == CAST }
        assertEquals("false", call.data!!.getValue("ok").jsonPrimitive.content)
        assertNotNull(call.data["error"])
        assertTrue(call.message.startsWith("Gemini did not cast the 3 layouts after "), call.message)

        val told = job.events("layoutsCast").single()
        assertEquals("studio", told.data!!.getValue("by").jsonPrimitive.content)
        assertTrue("because the call failed: " in told.message, told.message)

        val studios = cellsFor(3, null, null, campaignOffsetOf(GOLDEN), emptySet(), light, defaulted = false)
        val started = job.events("candidateStarted").sortedBy { it.data!!.getValue("index").jsonPrimitive.content.toInt() }
        assertEquals(3, started.size)
        assertEquals(studios.map { it.style.directionWord() }, started.map { it.data!!.str("style") })
        assertEquals(List(3) { "studio" }, started.map { it.data!!.str(CAST) })
        assertTrue(started.all { it.data!!.get("reason") == null })

        // Every place of a whole fallback carries the one sentence, which is also the event's note.
        val sentence = told.data.getValue("notes").jsonArray.single().jsonPrimitive.content
        assertEquals(List(3) { sentence }, told.data.getValue("cells").jsonArray.map { it.jsonObject.str("note") })
        assertEquals(List(3) { sentence }, started.map { it.data!!.str("note") })
        val reported = job.events("providerCall").count { it.data?.get("kind")?.jsonPrimitive?.content == CAST }

        assertEquals(1, reported, "one cast call is reported for the three candidates")
        assertEquals(1, job.events("layoutsCast").size)
    }

    @Test
    fun `a cast that is not answered before the deadline leaves the studio's own cells, and says so`() = testApplication {
        val scripted = ScriptedGemini { _, _, body ->
            if (isCast(body)) {
                delay(5_000)
                modelReply("{\"cells\":[]}")
            } else
                modelReply("not an art direction")
        }
        val app = layoutApp(dir, scripted, extra = directed)
        app.layoutDesign.casting.deadline = 200.milliseconds
        val job = run(app)

        val call = job.events("providerCall").single { it.data?.get("kind")?.jsonPrimitive?.content == CAST }
        assertEquals("false", call.data!!.getValue("ok").jsonPrimitive.content)
        assertTrue("did not answer within" in call.data.str("error"), call.data.toString())
        assertTrue(call.data.getValue("ms").jsonPrimitive.content.toLong() < 1_000, "the call ended at its deadline, not when the reply came: ${call.data}")
        assertEquals(1, castRequests(scripted), "one cast request is sent for the three candidates")

        val told = job.events("layoutsCast").single()
        assertEquals("studio", told.data!!.str("by"))
        assertTrue("did not answer within" in told.message, told.message)
        assertEquals(3, job.events("candidateStarted").size)
    }

    @Test
    fun `an answer that cannot be read leaves the studio's own cells and is kept as a refused answer`() = testApplication {
        val scripted = ScriptedGemini { _, _, body ->
            if (isCast(body)) modelReply("{\"cells\":[{\"style\":\"bold\"}]}") else modelReply("not an art direction")
        }
        val app = layoutApp(dir, scripted, extra = directed)
        val job = run(app)

        val told = job.events("layoutsCast").single()
        assertEquals("studio", told.data!!.str("by"))
        assertTrue("the answer could not be read: " in told.message, told.message)
        assertEquals("refusedAsAnswer", answerFile(app, job, 0, 1).str("outcome"))
    }

    @Test
    fun `a cast that cannot be recorded leaves the studio's own cells, told once, and every candidate starts`() = testApplication {
        var light: Set<Role> = emptySet()
        val scripted = ScriptedGemini { _, _, body ->
            if (isCast(body)) modelReply(castText(cast(light))) else modelReply("not an art direction")
        }
        val app = layoutApp(dir, scripted, extra = directed)
        light = lightRolesOf(app)

        // The place of the answer files is a file, so the cast's answer cannot be kept.
        val answers = app.workspace.root.resolve("layouts/answers")
        Files.deleteIfExists(answers)
        Files.createDirectories(answers.parent)
        Files.writeString(answers, "this is a file, not a folder")
        val job = run(app)

        val told = job.events("layoutsCast").single()
        assertEquals("studio", told.data!!.str("by"))
        assertTrue("because the studio could not finish the cast" in told.message, told.message)
        assertEquals(1, castRequests(scripted))

        val started = job.events("candidateStarted")
        assertEquals(3, started.size)
        assertEquals(List(3) { "studio" }, started.map { it.data!!.str(CAST) })
        assertTrue(started.all { it.data!!.get("reason") == null })
    }

    @Test
    fun `the name of a design made earlier for the campaign is not in the cast's request, which numbers the design`() = testApplication {
        var light: Set<Role> = emptySet()
        var first: DirectedAnswer? = null
        val scripted = ScriptedGemini { _, input, body ->
            when {
                isCast(body) -> modelReply(castText(cast(light)))
                "CANDIDATE 1 OF" in input && !isRepair(input) -> modelReply(encodeDirected(checkNotNull(first)))
                else -> modelReply("not an art direction")
            }
        }
        val app = layoutApp(dir, scripted, extra = directed)
        light = lightRolesOf(app)
        first = firstAnswer(light, castCells(cast(light), rulesOf(light)).picks[0].cell)
        application { studioModule(app) }

        val one = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":3}"))
        val saved = app.layouts.lookup(one.events("layoutSaved").single().data!!.str("layoutId")) as LayoutLookup.Found
        assertEquals("Warm Morning", saved.layout.name)
        app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":3}"))

        val casts = scripted.bodies.indices
            .filter { isCast(studioJson.parseToJsonElement(scripted.bodies[it]).jsonObject) }
            .map { scripted.inputs[it] }
        assertEquals(2, casts.size)
        assertFalse("ALREADY MADE" in casts[0])
        assertTrue("design 1: style " in casts[1], casts[1])
        assertFalse("Warm Morning" in casts[1], casts[1])
    }

    @Test
    fun `a failure of the cast's call that is not the provider's own answer says it could not choose the systems, and a layout's call is told as it was`() {
        val app = layoutApp(dir, ScriptedGemini { _, _, _ -> HttpReply(500, "{}") })
        val writer = app.providerService.layoutWriterFor()
        val calls = app.layoutDesign.calls

        assertEquals("Gemini could not make a layout.", calls.failureSentence(writer, IllegalStateException("a message that is not told")))
        assertEquals(
            "Gemini could not choose the designs' systems.",
            calls.failureSentence(writer, IllegalStateException("a message that is not told"), "choose", "the designs' systems")
        )
    }

    @Test
    fun `a candidate that asks after a cancelled first asker is told the studio's cast, and no second call is sent`() = runBlocking {
        val asked = AtomicInteger()
        val held = CompletableDeferred<Unit>()
        val scripted = ScriptedGemini { _, _, body ->
            if (isCast(body))
                asked.incrementAndGet()

            held.await()
            modelReply("not an art direction")
        }
        val app = layoutApp(dir, scripted, extra = directed)
        val plan = DesignPlan(
            context = app.layoutContexts.layoutContext(GOLDEN),
            writer = app.providerService.layoutWriterFor(),
            count = 3,
            direction = null,
            request = GenerateLayoutsRequest(count = 3),
            path = LayoutPath.DIRECTED,
            castMode = LayoutCast.MODEL
        )
        val live = LiveJob("job-cast-stopped", JobKind.DESIGN_LAYOUT, GOLDEN, JsonObject(emptyMap()), "2026-12-11T00:00:00Z", app.jobs)
        val jobContext = JobContext(live)
        val look = DesignLook(emptyList(), emptyList())
        val casting = app.layoutDesign.casting

        // The first candidate to ask sends the call, and is stopped while the reply is held.
        val first = launch(Dispatchers.Default) { casting.castOf(jobContext, plan, look) }
        withTimeout(30.seconds) { while (asked.get() == 0) delay(10.milliseconds) }
        first.cancelAndJoin()

        // The two that ask after it get the studio's own cast, told once, with no call.
        val second = checkNotNull(casting.castOf(jobContext, plan, look))
        val third = checkNotNull(casting.castOf(jobContext, plan, look))
        val told = live.snapshot().events("layoutsCast").single()

        assertEquals(1, scripted.bodies.count { isCast(studioJson.parseToJsonElement(it).jsonObject) })
        assertEquals(1, asked.get())
        assertTrue(second === third, "the second and the third candidate read the same cast")
        assertTrue(second.picks.none { it.byModel })
        assertEquals(3, second.picks.size)
        assertEquals("studio", told.data!!.str("by"))
        assertTrue("because the first cast was stopped before it answered" in told.message, told.message)
        assertEquals(second.notes, told.data.getValue("notes").jsonArray.map { it.jsonPrimitive.content })
        assertEquals(List(3) { "studio" }, told.data.getValue("cells").jsonArray.map { it.jsonObject.str("by") })
    }

    @Test
    fun `with LAYOUT_CAST studio, the way back, no cast is asked for`() = testApplication {
        val scripted = ScriptedGemini { _, _, body ->
            if (isCast(body)) modelReply("{\"cells\":[]}") else modelReply("not an art direction")
        }
        val app = layoutApp(dir, scripted, extra = mapOf(LAYOUT_PATH_SETTING to "directed", LAYOUT_CAST_SETTING to "studio"))
        val job = run(app)

        assertEquals(0, scripted.bodies.count { isCast(studioJson.parseToJsonElement(it).jsonObject) })
        assertTrue(job.events("layoutsCast").isEmpty())
        assertTrue(job.events("candidateStarted").all { it.data?.get(CAST) == null })
        assertTrue(job.events("candidateStarted").all { it.data!!.keys.intersect(setOf("cast", "reason", "note")).isEmpty() })
        assertTrue(job.events("stageStarted").all { "cast" !in it.data!!.keys }, "the ask stage says nothing of a cast")
    }

    @Test
    fun `with LAYOUT_CAST studio a saved design's file and view have its system and no word of a cast`() = testApplication {
        var light: Set<Role> = emptySet()
        var first: DirectedAnswer? = null
        val scripted = ScriptedGemini { _, input, body ->
            when {
                isCast(body) -> modelReply("{\"cells\":[]}")
                "CANDIDATE 1 OF" in input && !isRepair(input) -> modelReply(encodeDirected(checkNotNull(first)))
                else -> modelReply("not an art direction")
            }
        }
        val app = layoutApp(dir, scripted, extra = mapOf(LAYOUT_PATH_SETTING to "directed", LAYOUT_CAST_SETTING to "studio"))
        light = lightRolesOf(app)
        first = firstAnswer(light, cellsFor(3, null, null, 0, emptySet(), light, defaulted = false)[0])
        val job = run(app)

        val id = job.events("layoutSaved").single().data!!.str("layoutId")
        val stored = Files.readString(app.workspace.root.resolve("layouts/$id.json"))
        val shown = app.layoutLibrary.list(GOLDEN, null).single { it.id == id }
        val wire = studioJson.encodeToString(MadeLayoutView.serializer(), shown)

        assertFalse("\"cast" in stored, "nothing of a cast is written to the file")
        assertNull(shown.cast)
        assertNull(shown.castReason)
        assertNotNull(shown.system)
        assertFalse("\"cast" in wire, "nothing of a cast is sent in the view")
        assertTrue("\"system\"" in wire)
        assertTrue(job.events("candidateStarted").all { it.data!!.keys.intersect(setOf("cast", "reason", "note")).isEmpty() })
        assertTrue(job.events("stageStarted").all { "cast" !in it.data!!.keys })
    }

    @Test
    fun `a word that is not understood is no cast`() = testApplication {
        val scripted = ScriptedGemini { _, input, body ->
            if (isCast(body) || schemaOf(body) == geminiDirectionSchema()) modelReply("{\"cells\":[]}") else goodAnswerFor(input)
        }
        val app = layoutApp(dir, scripted, extra = mapOf(LAYOUT_CAST_SETTING to "modelled"))
        val job = run(app, "{\"count\":1}")

        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(1, scripted.bodies.size)
        assertTrue(job.events("layoutsCast").isEmpty())
    }

    @Test
    fun `the plain path is not cast, whatever the setting says`() = testApplication {
        val scripted = ScriptedGemini { _, input, _ -> goodAnswerFor(input) }
        val app = layoutApp(dir, scripted, extra = mapOf(LAYOUT_PATH_SETTING to "plain", LAYOUT_CAST_SETTING to " MODEL "))
        val job = run(app, "{\"count\":1}")

        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(1, scripted.bodies.size)
        assertTrue(job.events("layoutsCast").isEmpty())
        assertTrue(job.events("stageStarted").all { "cast" !in it.data!!.keys })
    }
}
