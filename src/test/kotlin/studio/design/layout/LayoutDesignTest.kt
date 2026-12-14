package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.generate.gemini.DEFAULT_GEMINI_LAYOUT_MODEL
import io.github.clacy44.creative.pipeline.generate.gemini.MAX_LAYOUT_REPLY_BYTES
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodeShape
import io.github.clacy44.creative.pipeline.template.plan.concept.conceptsFor
import io.github.clacy44.creative.pipeline.template.plan.mend.CorrectedPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineAccent
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.TextAlign
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.prompt.PROMPT_VERSION
import io.github.clacy44.creative.pipeline.template.plan.prompt.compactPlanText
import io.github.clacy44.creative.pipeline.template.plan.prompt.examplePlan
import io.github.clacy44.creative.pipeline.template.plan.prompt.planSystemPrompt
import io.github.clacy44.creative.pipeline.template.plan.prompt.planUserPrompt
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.plan.workedPlan
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.design.BRIEF_HOLDS_KEY_SENTENCE
import io.github.clacy44.creative.studio.design.asAi
import io.github.clacy44.creative.studio.design.conceptAnswers
import io.github.clacy44.creative.studio.design.designApp
import io.github.clacy44.creative.studio.design.library.LAYOUT_LIMIT_SENTENCE
import io.github.clacy44.creative.studio.design.model.LayoutProofRecord
import io.github.clacy44.creative.studio.design.model.LayoutProvenance
import io.github.clacy44.creative.studio.design.model.LayoutSource
import io.github.clacy44.creative.studio.design.model.LayoutStatus
import io.github.clacy44.creative.studio.design.model.MadeLayout
import io.github.clacy44.creative.studio.design.picture.MAX_PROMPT_PICTURE_SIDE
import io.github.clacy44.creative.studio.design.startedProduction
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.design.store.MAX_MADE_LAYOUTS
import io.github.clacy44.creative.studio.design.store.staleLayoutProblem
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.getText
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.FAKE_KEY
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

private const val NO_TEXT_ANSWER = "no-text"

private const val GOOD_SPLIT_WINDOW = "good-split-window"

/** The job that asks a model for layouts: every answer is a recorded one, and no call leaves the process. */
@Tag("slow")
class LayoutDesignTest {
    @TempDir
    lateinit var dir: Path

    private val previewOf = "/api/campaigns/$GOLDEN/preview.png?productId=hot-cake-mix&formatId=social-square&locale=es-MX"

    private fun answers(app: StudioApp): List<Path> {
        val folder = app.workspace.root.resolve("layouts").resolve("answers")

        if (!Files.isDirectory(folder))
            return emptyList()

        return Files.list(folder).use { it.sorted().toList() }
    }

    private fun answerFile(app: StudioApp, job: Job, attempt: Int): JsonObject =
        studioJson.parseToJsonElement(
            Files.readString(app.workspace.root.resolve("layouts/answers/${job.id}-1-$attempt.json"))
        ).jsonObject

    /** The names of the files the layouts folder holds besides answers. */
    private fun layoutFiles(app: StudioApp): List<String> = app.layouts.ids()

    private fun Job.refusals() = events("layoutRefused")

    /**
     * The recorded answer named for each call. "good-split-window" stands for a good answer in general: a request for a
     * new design, which asks for a family and a color of its own, is answered with the plan of that family
     * (src/test/resources/layout-answers/good-<family>-golden.json). The recorded replies named "usage-..." keep their
     * status and usage and carry that plan in place of their own. Every other name is the recorded answer itself.
     */
    private fun gemini(vararg byCall: String) = ScriptedGemini { call, input, _ ->
        val name = byCall[minOf(call, byCall.size) - 1]

        when {
            name == "good-split-window" -> recordedFor(input, name)
            name.startsWith("usage-") -> recordedAnsweringConcept(name, input)
            else -> okRecorded(name)
        }
    }

    // The good path.

    @Test
    fun `a good answer is proved and saved as a candidate, and the job tells each step with the measured time of the call`() = testApplication {
        val scripted = gemini("good-split-window")
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val jobId = client.startLayouts(GOLDEN, "{\"count\":1,\"direction\":\"  bright and loud  \"}")
        val job = app.awaitJob(jobId)
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(1, scripted.calls.get())
        assertEquals(
            buildJsonObject { put("count", 1); put("direction", "bright and loud") },
            job.request,
            "the job keeps the request as it was checked, with the direction trimmed"
        )

        val request = studioJson.parseToJsonElement(scripted.bodies.single()).jsonObject
        assertEquals(planSystemPrompt(), request.getValue("system_instruction").jsonPrimitive.content)
        assertEquals(DEFAULT_GEMINI_LAYOUT_MODEL, request.getValue("model").jsonPrimitive.content)
        assertTrue("\n\"bright and loud\"\n" in scripted.inputs.single(), scripted.inputs.single())
        assertFalse(FAKE_KEY in scripted.bodies.single(), "the key is not in what is sent")

        assertEquals(
            listOf("stageStarted", "candidateStarted", "providerCall", "stageStarted", "layoutSaved", "stageFinished"),
            job.events.map { it.type }.filter { it != "queued" && it != "started" && it != "finished" },
            job.events.toString()
        )
        val asked = job.events.first { it.type == "stageStarted" }
        assertEquals("ask", asked.stage)
        assertEquals("1", asked.data!!.getValue("count").jsonPrimitive.content)
        assertEquals("gemini", asked.data.getValue("provider").jsonPrimitive.content)
        assertEquals(DEFAULT_GEMINI_LAYOUT_MODEL, asked.data.getValue("model").jsonPrimitive.content)
        assertEquals(PROMPT_VERSION.toString(), asked.data.getValue("promptVersion").jsonPrimitive.content)
        val call = job.events("providerCall").single()
        assertNull(call.stage)
        assertEquals("layout", call.data!!.getValue("purpose").jsonPrimitive.content)
        assertEquals("true", call.data.getValue("ok").jsonPrimitive.content)
        assertTrue(call.data.containsKey("ms"))
        assertFalse(call.data.containsKey("schemaMode"))
        assertEquals("compose", call.data.getValue("kind").jsonPrimitive.content)
        assertEquals(2, call.number("pictures"), "the two products of the campaign each have a photograph, and both go with the request")
        assertEquals("medium", call.data.getValue("thinkingLevel").jsonPrimitive.content)
        val concept = job.events("candidateStarted").single()
        assertEquals("ask", concept.stage)
        assertEquals(1, concept.number("index"))
        assertEquals("arch", concept.data!!.getValue("family").jsonPrimitive.content)
        assertEquals("surface", concept.data.getValue("wordsOn").jsonPrimitive.content)
        assertEquals("arch-1", concept.data.getValue("concept").jsonPrimitive.content)
        assertEquals("Layout 1 is an arch design with the words on surface.", concept.message)
        val proving = job.events("stageStarted").last()
        assertEquals("prove", proving.stage)
        assertTrue(proving.message.startsWith("Checking layout 1 on "), proving.message)

        val saved = job.events("layoutSaved").single()
        val layoutId = saved.data!!.getValue("layoutId").jsonPrimitive.content
        assertEquals("Layout 1 is ready: Arch Sunrise.", saved.message)
        assertEquals("1", saved.data.getValue("attempts").jsonPrimitive.content)
        assertEquals(listOf(layoutId), job.result!!.getValue("layoutIds").jsonArray.map { it.jsonPrimitive.content })
        assertEquals(0, job.result.getValue("refused").jsonPrimitive.content.toInt())

        // The files: the layout, and the answer with what came of it.
        assertEquals(listOf(layoutId), layoutFiles(app))
        val file = answerFile(app, job, 1)
        assertEquals("accepted", file.str("outcome"))
        assertEquals("schema", file.str("schemaMode"))
        assertEquals("compose", file.str("kind"))
        assertEquals("medium", file.str("thinkingLevel"))
        assertTrue(file.str("answer").startsWith("{\"name\":\"Arch Sunrise\""))
        assertEquals(1, answers(app).size)

        // No asset id, stored file name or path of a photograph leaves with the request, and none is kept in the answer
        // file, the events, the result or the layout.
        val heroAssets = app.campaigns.require(GOLDEN).let { campaign -> campaign.brief.products.map { product -> app.assets.require(campaign.media.getValue(product.id).heroAssetId!!) } }
        assertEquals(2, heroAssets.size)
        val (answerText, layoutText) = withContext(Dispatchers.IO) {
            Files.readString(app.workspace.root.resolve("layouts/answers/${job.id}-1-1.json")) to Files.readString(app.workspace.root.resolve("layouts/$layoutId.json"))
        }
        val kept = listOf(
            "the request" to scripted.inputs.single(),
            "the answer file" to answerText,
            "the events" to job.events.toString(),
            "the job result" to job.result.toString(),
            "the layout file" to layoutText
        )
        val unsaid = heroAssets.flatMap { listOf(it.id, it.file.name) } + listOf("assets/", "reference.png")

        for ((where, text) in kept)
            for (word in unsaid)
                assertFalse(word in text, "$where holds \"$word\"")

        // The photographs: two PNG copies of at most 768 pixels go with the request, and the files and the events name
        // them and hold none of their bytes.
        val sent = scripted.pictures.single()
        assertEquals(listOf("image/png", "image/png"), sent.map { it.mimeType })

        for (picture in sent) {
            val decoded = withContext(Dispatchers.IO) { ImageIO.read(ByteArrayInputStream(picture.bytes)) }
            assertTrue(
                decoded.width <= MAX_PROMPT_PICTURE_SIDE && decoded.height <= MAX_PROMPT_PICTURE_SIDE,
                "${decoded.width} x ${decoded.height}"
            )
            assertTrue(
                maxOf(decoded.width, decoded.height) >= 700,
                "a photograph is scaled down to fit, not to a thumbnail: ${decoded.width} x ${decoded.height}"
            )
            val encoded = Base64.getEncoder().encodeToString(picture.bytes).take(120)
            assertFalse(encoded in file.toString(), "the answer file holds no photograph")
            assertFalse(encoded in job.events.toString() + job.result.toString(), "no event holds a photograph")
        }

        assertEquals(
            listOf("picture 1: product 1", "picture 2: product 2"),
            file.getValue("pictures").jsonArray.map { it.jsonPrimitive.content }
        )
        val sentInput = scripted.inputs.single()
        assertTrue("picture 1, attached as image 1: product 1's photograph, 1254x1254." in sentInput, sentInput)
        assertTrue("picture 2, attached as image 2: product 2's photograph," in sentInput, sentInput)

        // Listed as a candidate with what it came from; it is previewed, but cannot be used before it is accepted.
        val listed = client
            .getJson("/api/layouts?campaignId=$GOLDEN&status=candidate")
            .getValue("items")
            .jsonArray
            .single()
            .jsonObject
        assertEquals(layoutId, listed.str("id"))
        assertEquals("model", listed.str("source"))
        assertEquals("gemini", listed.str("provider"))
        assertEquals(1, listed.getValue("attempts").jsonPrimitive.content.toInt())
        assertEquals(HttpStatusCode.OK, client.get("$previewOf&templateId=$layoutId&scale=0.25").status)
        assertTrue(studioJson.parseToJsonElement(client.getText("/api/templates?campaignId=$GOLDEN")).jsonArray.none { it.jsonObject.str("id") == layoutId })
    }

    @Test
    fun `a direction of blanks is no direction, and the job's request does not hold it`() = testApplication {
        val scripted = gemini("good-split-window")
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1,\"direction\":\" \\t  \"}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(buildJsonObject { put("count", 1) }, job.request)
        assertFalse("A person's direction" in scripted.inputs.single(), "nothing of a direction is sent")
    }

    @Test
    fun `three candidates are asked for at once, each asked for its own family and ground, and all are saved`() = testApplication {
        // No call is answered before all three have begun, so that all three are in flight together.
        val allBegan = CompletableDeferred<Unit>()
        val scripted = ScriptedGemini { call, input, _ ->
            if (call == 3)
                allBegan.complete(Unit)

            withTimeout(30.seconds) { allBegan.await() }
            goodAnswerFor(input)
        }
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":3}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(3, scripted.calls.get())
        assertEquals(3, scripted.mostInFlight, "all three calls were in flight at once: none waited for another")
        assertEquals(
            mapOf(1 to "arch", 2 to "diagonal", 3 to "orbit"),
            scripted.inputs.associate { candidateOf(it) to conceptOf(it) }
        )
        val started = job.events("candidateStarted").sortedBy { it.number("index") }
        assertEquals(listOf(1, 2, 3), started.map { it.number("index") })
        assertEquals(
            listOf("arch", "diagonal", "orbit"),
            started.map { it.data!!.getValue("family").jsonPrimitive.content }
        )
        assertEquals(
            listOf("surface", "primary", "accent"),
            started.map { it.data!!.getValue("wordsOn").jsonPrimitive.content }
        )
        assertEquals(
            listOf("arch-1", "diagonal-2", "orbit-3"),
            started.map { it.data!!.getValue("concept").jsonPrimitive.content }
        )
        assertEquals(3, job.events("layoutSaved").size)
        assertEquals(3, layoutFiles(app).size)
        assertEquals(3, job.result!!.getValue("layoutIds").jsonArray.size)
        assertTrue(
            Regex("Made 3 of 3 layouts in [0-9]+ s[.]").matches(job.events("stageFinished").single().message),
            job.events("stageFinished").single().message
        )
    }

    // The round: the second request of a campaign is asked for other concepts than the first.

    private fun conceptsStarted(job: Job): List<Pair<String, String>> =
        job.events("candidateStarted")
            .sortedBy { it.number("index") }
            .map { it.data!!.getValue("family").jsonPrimitive.content to it.data.getValue("concept").jsonPrimitive.content }

    @Test
    fun `the second request of a campaign starts the candidates of round 1, a revision between them does not advance the round, and the third starts round 2`() = testApplication {
        // The recorded answers fit the concepts of round 0, so the candidates of later rounds may be refused for the
        // color under their words: what is asked is read from the candidateStarted events, and a job counts for the
        // round whatever its end.
        val scripted = ScriptedGemini { _, input, _ -> recordedFor(input, "good-arch-and-sun-fitted-to-the-pack-shot") }
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val first = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":3}"))
        assertEquals(JobStatus.SUCCEEDED, first.status, first.error)
        assertEquals(
            listOf("arch" to "arch-1", "diagonal" to "diagonal-2", "orbit" to "orbit-3"),
            conceptsStarted(first),
            "the first request: round 0"
        )

        val sourceId = client.importLayout()
        val revision = app.awaitJob(
            client.startLayouts(GOLDEN, "{\"fromLayoutId\":\"$sourceId\",\"direction\":\"calmer\"}")
        )
        assertEquals(JobStatus.SUCCEEDED, revision.status, revision.error)
        assertEquals(emptyList(), revision.events("candidateStarted"), "a revision starts no candidate with a concept")

        val second = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":3}"))
        assertEquals(
            listOf("fullbleed" to "fullbleed-1", "arch" to "arch-2", "diagonal" to "diagonal-3"),
            conceptsStarted(second),
            "the second request: round 1, not round 2"
        )
        assertEquals(
            listOf("primary", "surface", "accent"),
            second.events("candidateStarted").sortedBy { it.number("index") }.map { it.data!!
                .getValue("wordsOn")
                .jsonPrimitive.content }
        )

        val third = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        // One candidate alone has no earlier candidate to differ from, so it takes its family's first color; the
        // recorded orbit answer has the words on accent, and the job may end without a layout.
        assertEquals(listOf("orbit" to "orbit-3"), conceptsStarted(third), "the third: round 2, whatever the end of the second")
    }

    @Test
    fun `a job file that cannot be read is no job, so the round counts the readable jobs of the campaign`() = testApplication {
        val scripted = ScriptedGemini { _, input, _ -> recordedFor(input, "good-arch-and-sun-fitted-to-the-pack-shot") }
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        assertEquals(0, app.layoutDesign.designRound(GOLDEN), "no job yet")
        val first = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(1, app.layoutDesign.designRound(GOLDEN))
        withContext(Dispatchers.IO) { Files.writeString(app.workspace.jobFile("job-broken"), "{") }
        // The positive control: the listing that reads every file stops at the broken one.
        assertFailsWith<SerializationException> { app.jobs.forCampaign(GOLDEN) }
        assertEquals(listOf(first.id), app.jobs.readableForCampaign(GOLDEN).map { it.id })
        assertEquals(1, app.layoutDesign.designRound(GOLDEN), "the broken file is no job and does not stop the count")
        assertEquals(0, app.layoutDesign.designRound(GOLDEN, first.id), "the job's own id is not counted")
    }

    /**
     * A piece of eight characters with no space, quote or backslash (a key has none) that a request of round 1 holds
     * and no request of round 0 does, for any kind of photograph and any number of candidates, in the text of a request
     * (the words that are the concept's own all have spaces, which a key cannot have, so it is a word of the lists of
     * panel shapes that a motif names, which only a later round asks for).
     */
    private suspend fun pieceOfRoundOneOnly(app: StudioApp): String {
        val context = app.layoutContexts.layoutContext(GOLDEN)
        fun requests(round: Int, asked: Int) = (PictureKind.entries + null).flatMap { kind ->
            val concepts = conceptsFor(asked, kind, context.proof.tokens, round)
            concepts.mapIndexed { i, concept -> planUserPrompt(context.brief(concept, null, null, concepts.filter { it !== concept }, i + 1, asked)) }
        }
        val seen = (requests(0, 1) + requests(0, MAX_LAYOUT_COUNT) + planUserPrompt(context.brief(null, null)))
            .flatMap { it.windowed(8) }
            .toSet()
        val piece = requests(1, MAX_LAYOUT_COUNT).flatMap { it.windowed(8) }.firstOrNull { w -> w.all { it.code in 33..126 && it != '"' && it != '\\' } && w !in seen }
        return checkNotNull(piece) { "a request of round 1 holds no piece of eight characters that the requests of round 0 lack" }
    }

    @Test
    fun `the check for a key builds the requests of the job's round, so a key that only a request of round 1 holds is accepted in the first request and refused in the second`() = testApplication {
        val key = pieceOfRoundOneOnly(
            layoutApp(dir, ScriptedGemini { _, _, _ -> okRecorded("not-json") }, folder = "probe")
        )
        val scripted = ScriptedGemini { _, input, _ -> recordedFor(input, "good-arch-and-sun-fitted-to-the-pack-shot") }
        val app = layoutApp(dir, scripted, key = key, folder = "keyed")
        application { studioModule(app) }
        // The function itself: the same brief and the same key, in round 0 and in round 1.
        val context = app.layoutContexts.layoutContext(GOLDEN)
        assertFalse(app.designSteps.briefHoldsKey(context, null, 0), "round 0 does not hold the key")
        assertFalse(app.designSteps.briefHoldsKey(context, null, 0, 1))
        assertTrue(app.designSteps.briefHoldsKey(context, null, 1), "round 1 does")

        val first = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":3}"))
        assertEquals(JobStatus.SUCCEEDED, first.status, first.error)
        assertEquals(3, scripted.calls.get())
        // The check reads the text of a request, which is what the model is asked; the standing instructions and the
        // schema, which the studio sends with it, may hold such a piece.
        assertTrue(scripted.inputs.none { key in it }, "the key is in no request's text")

        val refused = assertError(
            client.postJson("/api/campaigns/$GOLDEN/layouts/generate", "{\"count\":3}"),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertEquals(BRIEF_HOLDS_KEY_SENTENCE, refused.str("message"))
        assertEquals(3, scripted.calls.get(), "nothing was sent for the second request")
        assertEquals(listOf(first.id), app.jobs.forCampaign(GOLDEN).map { it.id }, "and no job was made for it")
    }

    // A refusal and one repair.

    @Test
    fun `an answer that is the studio's own design of the family is asked again once, and the repair says so`() = testApplication {
        val worked = checkNotNull(workedPlan(PlanType.ARCH)) { "the arch worked plan is on file" }
        val sameAsExample = encodePlan(worked.copy(name = "Arch Renamed"))
        val scripted = ScriptedGemini { call, input, _ ->
            if (call == 1) ok(replyWithText(sameAsExample)) else goodAnswerFor(input)
        }
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(2, scripted.calls.get())
        val refusal = job.refusals().single()
        assertEquals("rules", refusal.data!!.getValue("stage").jsonPrimitive.content)
        assertEquals(listOf("The model returned the studio's own design."), refusal.problems())
        assertEquals("refusedAsSame", answerFile(app, job, 1).str("outcome"))
        assertEquals("accepted", answerFile(app, job, 2).str("outcome"))
        val (first, repair) = scripted.inputs
        assertTrue(compactPlanText(worked) in first, "the request shows the arch worked plan, which is what the reply repeated")
        assertTrue(compactPlanText(checkNotNull(builtInPlan("arch"))) !in first, "and not the built-in arch plan")
        assertTrue("A finished arch design of the studio, as a plan: this is the level of finish expected" in first, first)
        assertTrue(isRepair(repair) && repair.startsWith(first))
        assertTrue("1. The model returned the studio's own design." in repair, repair)
        assertEquals(2, job.events("layoutSaved").single().number("attempts"))
    }

    /** A reply that completed with [text] as the model's answer. */
    private fun replyWithText(text: String): String = buildJsonObject {
        put("id", "int_recorded")
        put("status", "completed")
        put("steps", JsonArray(listOf(buildJsonObject {
            put("type", "model_output")
            put("content", JsonArray(listOf(buildJsonObject { put("type", "text"); put("text", text) })))
        })))
    }.toString()

    @Test
    fun `an answer that is not JSON is asked again once, with the first request, the answer and the reasons`() = testApplication {
        val scripted = gemini("not-json", "good-split-window")
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(2, scripted.calls.get())
        val (first, repair) = scripted.inputs
        assertFalse(isRepair(first))
        assertTrue(isRepair(repair))
        assertTrue(repair.startsWith(first), "the repair holds the first request as it was")
        val refusal = job.refusals().single()
        assertEquals("answer", refusal.data!!.getValue("stage").jsonPrimitive.content)
        assertEquals("false", refusal.data.getValue("final").jsonPrimitive.content)
        assertEquals(1, refusal.number("attempt"))
        val reasons = refusal.problems()
        assertTrue(reasons.isNotEmpty())
        assertTrue(repair.contains("It was refused for these reasons:"))
        reasons.forEachIndexed { i, reason -> assertTrue(repair.contains("${i + 1}. $reason"), reason) }
        assertTrue(repair.trimEnd().endsWith("Return the whole corrected plan as JSON only."))
        assertTrue(job.events("warning").any { it.message == "Layout 1: asking again with the reasons." })
        assertEquals(2, job.events("layoutSaved").single().number("attempts"))
        assertEquals(2, job.events("providerCall").size)
        assertEquals("refusedAsAnswer", answerFile(app, job, 1).str("outcome"))
        assertEquals("accepted", answerFile(app, job, 2).str("outcome"))
        assertEquals(2, answers(app).size)
    }

    @Test
    fun `a plan the rules refuse is told as the rules, and its sentences go into the repair`() = testApplication {
        val scripted = gemini("out-of-range", "good-split-window")
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val refusal = job.refusals().single()
        assertEquals("rules", refusal.data!!.getValue("stage").jsonPrimitive.content)
        assertTrue(refusal.problems().isNotEmpty() && refusal.problems().size <= 16)
        assertTrue(scripted.inputs[1].contains(refusal.problems().first()))
        assertEquals("refusedByRules", answerFile(app, job, 1).str("outcome"))
    }

    @Test
    fun `a plan that passes the rules but not the proof is told as the proof, and the proof's own sentences go into the repair`() = testApplication {
        // A button text of 41 characters (the limit is 40) cannot be laid out by any layout, so every size fails the
        // proof whatever the plan is.
        val scripted = gemini("good-split-window", "good-split-window", "good-split-window")
        val app = layoutApp(dir, scripted)
        val c = app.campaigns.require(GOLDEN)
        app.campaigns.write(c.copy(copy = c.copy.mapValues { it.value.copy(cta = "x".repeat(41)) }))
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("No layout passed the checks.", job.error)
        val refusals = job.refusals()
        val first = refusals.first()
        assertEquals(4, refusals.size, "one call and three repairs")
        assertEquals("proof", first.data!!.getValue("stage").jsonPrimitive.content)
        assertEquals("false", first.data.getValue("final").jsonPrimitive.content)
        assertEquals("true", refusals.last().data!!.getValue("final").jsonPrimitive.content)
        assertTrue(
            first.problems().first().contains("cta: the button label has 41 characters; the limit is 40"),
            first.problems().toString()
        )
        // Every size is proved to the end, and a fault that is the same in both languages and both copy cases is one
        // sentence for each size.
        assertTrue(
            first.problems().size in 2..16 && first.problems().all { "(" in it && "copy)" in it },
            first.problems().toString()
        )
        assertEquals(first.problems().distinct(), first.problems())
        // The repair names every shape the proof found a fault in, tells at most four of its sentences and twelve in
        // all, and each of them is a sentence the refusal told.
        val told = scripted.inputs[1].substringAfter("Rewrite these shapes:").substringBefore("Faults beyond these")
        val numbered = told.lines().filter { Regex("""\d+\. .+""").matches(it) }.map { it.substringAfter(". ") }
        assertTrue(numbered.size in 1..12 && numbered.all { it in first.problems() }, told)
        assertTrue(numbered.first().contains("cta: the button label has 41 characters; the limit is 40"), told)
        assertEquals("refusedByProof", answerFile(app, job, 1).str("outcome"))
        assertEquals(4, scripted.calls.get())
        assertEquals(emptyList(), layoutFiles(app))
    }

    @Test
    fun `a plan that passes the rules but whose button column cannot hold the button text on one of the campaign's own sizes is told as the proof, and is saved for a campaign without that size`() = testApplication {
        // The legal line is not required here. good-arch-and-sun-fitted-to-the-pack-shot (good-arch-and-sun with the
        // windows of its tall and portrait layouts fitted to the seeded photograph, which the picture rules ask for;
        // its square layout is the same) fits every preset and the campaign's own sizes but one: on a 250 x 250 size
        // its square layout has a button column of 89 px, and the button text at the limit needs 95; so does the
        // studio's own arch design, whose square text column is 5 cells wide. Both
        // good-arch-and-sun-fitted-to-the-pack-shot and good-arch-wide-text-golden are plans of the arch family with
        // the words on the surface color, which the first candidate is asked for; the second gives the square 6 cells
        // for its words and fits that size, so it is the answer that settles the second call.
        val scripted = gemini(
            "good-arch-and-sun-fitted-to-the-pack-shot",
            "good-arch-wide-text-golden",
            "good-arch-and-sun-fitted-to-the-pack-shot"
        )
        val app = layoutApp(dir, scripted)
        val size = app.addCustomSize(GOLDEN, 250, 250)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val refusal = job.refusals().single()
        assertEquals("proof", refusal.data!!.getValue("stage").jsonPrimitive.content)
        assertEquals("false", refusal.data.getValue("final").jsonPrimitive.content)
        assertEquals(1, refusal.number("attempt"))
        val problems = refusal.problems()
        assertTrue(problems.isNotEmpty() && problems.all { it.startsWith("Custom 250 x 250 ") }, problems.toString())
        assertTrue(problems.first().contains("cta: the button label needs"), problems.first())
        assertEquals(emptyList(), problems.filter { "legal" in it })
        assertEquals("refusedByProof", answerFile(app, job, 1).str("outcome"))
        problems.forEach { reason -> assertTrue(scripted.inputs[1].contains(". $reason"), reason) }
        // The plan that does fit the size is the one that is saved, from the repair.
        assertEquals(2, job.events("layoutSaved").single().number("attempts"))
        assertEquals("accepted", answerFile(app, job, 2).str("outcome"))

        // The answer that was refused is saved, at the first call, for the same campaign without that size.
        app.removeCustomSize(GOLDEN, size)
        // The round is not this test's subject: with the finished jobs removed, the second request is asked the first
        // round's concepts again.
        app.jobs.removeFinished(GOLDEN)
        val again = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, again.status, again.error)
        assertEquals(emptyList(), again.refusals())
        assertEquals(1, again.events("layoutSaved").single().number("attempts"))
        assertEquals(3, scripted.calls.get())
        assertEquals(2, layoutFiles(app).size)
    }

    @Test
    fun `a campaign whose legal line is marked required is refused with a sentence before any job, file or call`() = testApplication {
        val scripted = gemini("good-split-window")
        val app = layoutApp(dir, scripted)
        val c = app.campaigns.require(GOLDEN)
        app.campaigns.write(c.copy(copy = c.copy.mapValues { it.value.copy(legalRequired = true, legal = it.value.legal ?: "Terms apply.") }))
        application { studioModule(app) }
        val sentence = "Layouts cannot be made while the legal line is marked required. Mark it as not required in the brief, or choose one of the standard designs that come with the studio."

        for (body in listOf("{}", "{\"count\":1,\"direction\":\"bright and loud\"}"))
            assertEquals(
                sentence,
                assertError(
                    client.postJson("/api/campaigns/$GOLDEN/layouts/generate", body),
                    HttpStatusCode.UnprocessableEntity,
                    "legal_required"
                ).str("message")
            )

        assertEquals(0, scripted.calls.get(), "the writer was never asked")
        assertEquals(emptyList(), app.jobs.forCampaign(GOLDEN))
        assertFalse(
            withContext(Dispatchers.IO) {
                Files.exists(app.workspace.root.resolve("jobs")) && Files.list(app.workspace.root.resolve("jobs")).use { it
                    .findAny()
                    .isPresent }
            },
            "no job file"
        )
        assertFalse(Files.exists(app.workspace.root.resolve("layouts")), "no layout file and no answer file")
        assertEquals(emptyList(), layoutFiles(app))

        // The same campaign with the mark taken off is asked for layouts as before.
        app.campaigns.write(app.campaigns.require(GOLDEN).let { now -> now.copy(copy = now.copy.mapValues { it.value.copy(legalRequired = false) }) })
        assertEquals(JobStatus.SUCCEEDED, app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}")).status)
    }

    @Test
    fun `an answer cut off is asked again once`() = testApplication {
        val scripted = gemini("cut-off", "good-split-window")
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(listOf("The answer was cut off."), job.refusals().single().problems())
        assertEquals("cutOff", answerFile(app, job, 1).str("outcome"))
        assertEquals(2, scripted.calls.get())
    }

    @Test
    fun `an answer that requires continuation is asked again once, like one cut off`() = testApplication {
        val scripted = gemini("requires-continuation", "good-split-window")
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(listOf("The answer was cut off."), job.refusals().single().problems())
        assertEquals("cutOff", answerFile(app, job, 1).str("outcome"))
        assertEquals(2, scripted.calls.get())
    }

    @Test
    fun `a reply that is still in progress fails the call with its status, and nothing is asked again`() = testApplication {
        val scripted = gemini("in-progress")
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("Gemini returned status in_progress", job.error)
        assertEquals(1, scripted.calls.get())
        assertEquals("false", job.events("providerCall").single().data!!.getValue("ok").jsonPrimitive.content)
        assertTrue(job.refusals().isEmpty(), "it is no refusal of a layout: no layout was answered")
    }

    @Test
    fun `two refused answers end the candidate, and a job with no layout fails with a sentence that says so`() = testApplication {
        val scripted = gemini("wrong-shape", "unexpected-key")
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("No layout passed the checks.", job.error)
        assertEquals(4, scripted.calls.get(), "one call and three repairs, and no fifth")
        assertEquals(
            listOf("false", "false", "false", "true"),
            job.refusals().map { it.data!!.getValue("final").jsonPrimitive.content }
        )
        assertEquals(emptyList(), layoutFiles(app))
        assertEquals(4, answers(app).size)
        assertTrue(job.events("layoutSaved").isEmpty())
    }

    private fun notAskedAgain() = testApplication {
        val scripted = gemini(NO_TEXT_ANSWER)
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status, NO_TEXT_ANSWER)
        assertEquals("No layout passed the checks.", job.error, NO_TEXT_ANSWER)
        assertEquals(1, scripted.calls.get(), NO_TEXT_ANSWER)
        val refusal = job.refusals().single()
        assertEquals("declined", refusal.data!!.getValue("stage").jsonPrimitive.content, NO_TEXT_ANSWER)
        assertEquals("true", refusal.data.getValue("final").jsonPrimitive.content, NO_TEXT_ANSWER)
    }

    @Test
    fun `a reply whose status is failed fails the call with its status, and is no refusal of a layout and not asked again`() = testApplication {
        val scripted = gemini("status-failed")
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("Gemini returned status failed", job.error, "the call failed: the sentence is not that no layout passed the checks")
        assertEquals(1, scripted.calls.get())
        assertEquals("false", job.events("providerCall").single().data!!.getValue("ok").jsonPrimitive.content)
        assertTrue(job.refusals().isEmpty(), "no layout was answered")
        assertEquals("failed", answerFile(app, job, 1).str("outcome"))
        assertEquals(emptyList(), layoutFiles(app))
    }

    /** The recorded answer [GOOD_SPLIT_WINDOW] as a reply that has no "status" field at all. */
    private fun withoutStatus(input: String = ""): HttpReply {
        val named = if (hasConcept(input)) "good-" + conceptOf(input) + "-golden" else GOOD_SPLIT_WINDOW
        return ok(JsonObject(studioJson.parseToJsonElement(recordedAnswer(named)).jsonObject - "status").toString())
    }

    // The SDK refuses a reply that has no status, so a reply with no status is no longer read as completed and judged by
    // the gate: it is a reply that could not be read. A change of behavior forced by the SDK.
    @Test
    fun `a reply with no status is a reply that could not be read, and nothing is stored or asked again`() = testApplication {
        val scripted = ScriptedGemini { _, input, _ -> withoutStatus(input) }
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("Gemini sent a reply that could not be read", job.error)
        assertEquals(1, scripted.calls.get(), "a reply that cannot be read is not asked again")
        assertEquals(emptyList(), layoutFiles(app))
        assertTrue(job.events("layoutSaved").isEmpty())
    }

    @Test
    fun `the same plan in a reply with its status is read, proved and saved, the control of a reply with no status`() = testApplication {
        val app = layoutApp(dir, gemini("good-split-window"))
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(1, layoutFiles(app).size)
    }

    @Test
    fun `an answer with no text is not asked again`() = notAskedAgain()

    // A call that fails.

    @Test
    fun `when every call fails the job ends with the provider's own sentence, each failed call is told, and nothing is asked again`() = testApplication {
        // A 429 stops every candidate that has not yet sent its request, so neither 429 is returned before both
        // requests have begun.
        val bothBegan = CompletableDeferred<Unit>()
        val scripted = ScriptedGemini { call, _, _ ->
            if (call == 2)
                bothBegan.complete(Unit)

            withTimeout(30.seconds) { bothBegan.await() }
            HttpReply(429, recordedAnswer("http-429-resource-exhausted"))
        }
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":2}"))
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("Gemini returned HTTP 429: Resource has been exhausted.", job.error)
        assertEquals(
            2,
            scripted.calls.get(),
            "one request for each of the two candidates, which ran at once, and no repair"
        )
        val failed = job.events("providerCall")
        assertEquals(2, failed.size)
        assertTrue(failed.all { it.data!!.getValue("ok").jsonPrimitive.content == "false" && it.data.str("error") == "Gemini returned HTTP 429: Resource has been exhausted." })
        assertEquals(emptyList(), layoutFiles(app))
    }

    @Test
    fun `a candidate is asked up to three times, and the third answer is saved when the first two were refused`() = testApplication {
        val scripted = gemini("wrong-shape", "unexpected-key", "good-split-window")
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(3, scripted.calls.get(), "one call and two repairs")
        assertEquals(listOf("false", "false"), job.refusals().map { it.data!!.getValue("final").jsonPrimitive.content })
        assertEquals(listOf(false, true, true), scripted.inputs.map { isRepair(it) })
        assertEquals(
            listOf("compose", "repair", "repair"),
            job.events("providerCall").map { it.data!!.getValue("kind").jsonPrimitive.content }
        )
        assertEquals(3, job.events("layoutSaved").single().number("attempts"))
        assertEquals("accepted", answerFile(app, job, 3).str("outcome"))
    }

    @Test
    fun `a candidate is asked up to four times, one call and three repairs, and the fourth answer is saved when the first three were refused`() = testApplication {
        val scripted = gemini("wrong-shape", "unexpected-key", "wrong-shape", "good-split-window")
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(4, scripted.calls.get(), "one call and three repairs")
        assertEquals(
            listOf("false", "false", "false"),
            job.refusals().map { it.data!!.getValue("final").jsonPrimitive.content }
        )
        assertEquals(listOf(false, true, true, true), scripted.inputs.map { isRepair(it) })
        assertEquals(
            listOf("compose", "repair", "repair", "repair"),
            job.events("providerCall").map { it.data!!.getValue("kind").jsonPrimitive.content }
        )
        assertEquals(4, job.events("layoutSaved").single().number("attempts"))
        assertEquals("accepted", answerFile(app, job, 4).str("outcome"))
    }

    private fun levelsOf(scripted: ScriptedGemini): List<String> =
        scripted.bodies.map { studioJson
            .parseToJsonElement(it)
            .jsonObject
            .getValue("generation_config")
            .jsonObject
            .getValue("thinking_level")
            .jsonPrimitive.content }

    @Test
    fun `an answer the provider cut off is asked for again one thinking level lower each time, and the event and the answer file say which level asked`() = testApplication {
        val scripted = ScriptedGemini { call, input, _ -> if (call <= 2) okRecorded("cut-off") else recordedFor(input, "good-split-window") }
        val app = layoutApp(dir, scripted, extra = mapOf("GEMINI_LAYOUT_THINKING" to "xhigh"))
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(listOf("xhigh", "high", "medium"), levelsOf(scripted), "what was sent")
        assertEquals(
            listOf("xhigh", "high", "medium"),
            job.events("providerCall").map { it.data!!.getValue("thinkingLevel").jsonPrimitive.content },
            "what the event says"
        )
        assertEquals(
            listOf("xhigh", "high", "medium"),
            (1..3).map { answerFile(app, job, it).str("thinkingLevel") },
            "what the answer files say"
        )
        assertEquals(listOf("cutOff", "cutOff", "accepted"), (1..3).map { answerFile(app, job, it).str("outcome") })
        assertEquals(3, job.events("layoutSaved").single().number("attempts"))
    }

    @Test
    fun `the lowest thinking level stays where it is when answers are cut off, and an answer that was refused but not cut off does not lower the level`() = testApplication {
        val low = ScriptedGemini { call, input, _ -> when (call) { 1, 2 -> okRecorded("cut-off"); 3, 4 -> okRecorded("not-json"); else -> recordedFor(input, "good-split-window") } }
        val lowApp = layoutApp(dir, low, extra = mapOf("GEMINI_LAYOUT_THINKING" to "low"))
        application { studioModule(lowApp) }
        val lowJob = lowApp.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, lowJob.status)
        assertEquals(listOf("low", "low", "low", "low"), levelsOf(low))
    }

    @Test
    fun `a refusal that is not a cut-off keeps the thinking level of the next request`() = testApplication {
        val refused = ScriptedGemini { call, input, _ -> if (call == 1) okRecorded("not-json") else recordedFor(input, "good-split-window") }
        val refusedApp = layoutApp(dir, refused, extra = mapOf("GEMINI_LAYOUT_THINKING" to "xhigh"))
        application { studioModule(refusedApp) }
        assertEquals(JobStatus.SUCCEEDED, refusedApp.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}")).status)
        assertEquals(listOf("xhigh", "xhigh"), levelsOf(refused), "a refusal that is not a cut-off keeps the level")
    }

    @Test
    fun `after the provider has answered 429 the job sends no further request, and the candidates that had not finished end as not made with the provider's sentence`() = testApplication {
        val sentence = "Gemini returned HTTP 429: Resource has been exhausted."
        // No call is answered before all three have begun: a 429 stops every candidate that has not sent its request.
        val allBegan = CompletableDeferred<Unit>()
        val scripted = ScriptedGemini { call, _, _ ->
            if (call == 3)
                allBegan.complete(Unit)

            withTimeout(30.seconds) { allBegan.await() }
            HttpReply(429, recordedAnswer("http-429-resource-exhausted"))
        }
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":3}"))
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals(sentence, job.error)
        // The three candidates run at once and each sends one request, which is not tried again after its 429; none
        // sends a second.
        assertTrue(scripted.calls.get() <= 3, "one request for each candidate at most, and none after a 429: ${scripted.calls.get()}")
        assertEquals(
            List(scripted.calls.get()) { false },
            scripted.beganAfterRateLimit.toList(),
            "no request began after a 429 had been returned"
        )
        assertEquals(scripted.calls.get(), job.events("providerCall").size)
        assertEquals(
            setOf(1, 2, 3),
            job
                .events("warning")
                .filter { it.message.endsWith("was not made: $sentence") }
                .map { it.number("index") }
                .toSet()
        )
        assertEquals(emptyList(), layoutFiles(app))
    }

    @Test
    fun `a candidate whose answer was refused is not asked again once another candidate has met a 429, and ends as not made with the provider's sentence`() = testApplication {
        val sentence = "Gemini returned HTTP 429: Resource has been exhausted."
        // Layout 2's 429 is returned once layout 1's request has begun, and layout 1's answer only after the job has
        // told that layout 2 was not made, which it does once it knows of the 429.
        val firstBegan = CompletableDeferred<Unit>()
        lateinit var studio: StudioApp
        val scripted = ScriptedGemini { _, input, _ ->
            if (candidateOf(input) == 2) {
                withTimeout(30.seconds) { firstBegan.await() }
                HttpReply(429, recordedAnswer("http-429-resource-exhausted"))
            } else {
                firstBegan.complete(Unit)
                withTimeout(60.seconds) {
                    while (studio.jobRunner.forCampaign(GOLDEN).none { job ->
                            job.events("warning").any { it.message == "Layout 2 was not made: $sentence" }
                        })
                        delay(10.milliseconds)
                }
                okRecorded("not-json")
            }
        }
        val app = layoutApp(dir, scripted)
        studio = app
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":2}"))
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals(sentence, job.error, "every candidate ended as not made, so the job ends as it does when every call failed")
        assertEquals(1 + 1, scripted.calls.get(), "the answer of the first, and the one request of the second, which is not tried again: no repair of the first")
        assertEquals(listOf(false, false), scripted.beganAfterRateLimit.toList(), "no request began after a 429 had been returned")
        assertEquals(listOf(1), job.refusals().map { it.number("index") }, "its answer was refused, as not JSON")
        assertTrue(
            job.events("warning").any { it.message == "Layout 1 was not made: $sentence" },
            job.events("warning").map { it.message }.toString()
        )
        assertEquals(emptyList(), layoutFiles(app))
    }

    @Test
    fun `a schema the provider calls too complex is dropped once, and the call, the answer file and the layout say so`() = testApplication {
        val scripted = ScriptedGemini { call, input, _ -> if (call == 1) HttpReply(400, recordedAnswer("http-400-schema-too-complex")) else recordedFor(input, "good-split-window") }
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(2, scripted.calls.get())
        assertEquals(
            "jsonOnly",
            job.events("providerCall").single().data!!.getValue("schemaMode").jsonPrimitive.content
        )
        assertEquals("jsonOnly", answerFile(app, job, 1).str("schemaMode"))
        assertEquals(1, job.events("layoutSaved").single().number("attempts"))
    }

    @Test
    fun `a schema dropped and then a resend that fails is still told, as jsonOnly in the call event and the answer file, with the call not ok`() = testApplication {
        val scripted = ScriptedGemini { call, _, _ -> if (call == 1) HttpReply(400, recordedAnswer("http-400-schema-too-complex")) else HttpReply(500, "{\"error\":{\"message\":\"Internal error.\"}}") }
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("Gemini returned HTTP 500: Internal error.", job.error)
        assertEquals(4, scripted.calls.get(), "the refused ask, and the resend with its three tries")
        val call = job.events("providerCall").single().data!!
        assertEquals("jsonOnly", call.getValue("schemaMode").jsonPrimitive.content)
        assertEquals("false", call.getValue("ok").jsonPrimitive.content)
        val file = answerFile(app, job, 1)
        assertEquals("jsonOnly", file.str("schemaMode"))
        assertEquals("failed", file.str("outcome"))
    }

    @Test
    fun `a schema the provider refused is not asked for again by the job, and the call that was refused holds the provider's message in its event and its answer file`() = testApplication {
        val scripted = ScriptedGemini { call, input, _ ->
            when (call) {
                1 -> HttpReply(400, recordedAnswer("http-400-schema-refused-multiline-with-link-and-key"))
                2 -> okRecorded("cut-off")
                else -> recordedFor(input, "good-split-window")
            }
        }
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(3, scripted.calls.get(), "the refused ask and its resend, and the repair, which is sent without the schema at once")
        val formats = scripted.bodies.map { studioJson
            .parseToJsonElement(it)
            .jsonObject
            .getValue("response_format")
            .jsonObject.keys }
        assertEquals(
            listOf(setOf("type", "mime_type", "schema"), setOf("type", "mime_type"), setOf("type", "mime_type")),
            formats
        )
        val (first, second) = job.events("providerCall").map { it.data!! }
        val refusal = first.str("schemaRefusal")
        assertTrue(refusal.startsWith("The response schema was refused. Field 'layouts.square.panels' is rejected for key : "), refusal)
        assertTrue(refusal.length <= 300 && refusal.none { it.isISOControl() } && "://" !in refusal, refusal)
        assertEquals("jsonOnly", first.str("schemaMode"))
        assertEquals("jsonOnly", second.str("schemaMode"), "the repair was sent without the schema")
        assertFalse(second.containsKey("schemaRefusal"), "its schema was not refused by that call, it was not asked for")
        assertEquals(refusal, answerFile(app, job, 1).str("schemaRefusal"))
        assertEquals("jsonOnly", answerFile(app, job, 2).str("schemaMode"))
        assertFalse(answerFile(app, job, 2).containsKey("schemaRefusal"))
        assertEquals(2, job.events("layoutSaved").single().number("attempts"))
    }

    @Test
    fun `a call that fails after its schema was refused holds the provider's message, and the call after it does not`() = testApplication {
        val scripted = ScriptedGemini { call, _, _ ->
            if (call == 1) HttpReply(400, recordedAnswer("http-400-schema-refused-multiline-with-link-and-key")) else HttpReply(500, "{\"error\":{\"message\":\"Internal error.\"}}")
        }
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status)
        val call = job.events("providerCall").single().data!!
        assertEquals("false", call.getValue("ok").jsonPrimitive.content)
        assertTrue(call.str("schemaRefusal").startsWith("The response schema was refused."), call.toString())
        assertEquals(call.str("schemaRefusal"), answerFile(app, job, 1).str("schemaRefusal"))
        assertFalse(
            call.containsKey("replyStatus") || call.containsKey("outputTokens"),
            "no reply came, so no status or number is told"
        )
    }

    private val tokenKeys = listOf("inputTokens", "outputTokens", "thoughtTokens", "totalTokens")

    private fun firstCall(job: Job) = job.events("providerCall").first().data!!

    @Test
    fun `a reply that was cut off with its usage tells its status and exactly the numbers it sent, and the repair that completes tells its status only`() = testApplication {
        val scripted = gemini("cut-off-by-thinking-with-usage", "good-split-window")
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val (cut, done) = job.events("providerCall").map { it.data!! }
        assertEquals(setOf("provider", "model", "purpose", "index", "attempt", "ms", "ok", "kind", "pictures", "thinkingLevel", "replyStatus") + tokenKeys, cut.keys)
        assertEquals("incomplete", cut.str("replyStatus"))

        for ((name, number) in listOf("inputTokens" to "2310", "outputTokens" to "412", "thoughtTokens" to "15972", "totalTokens" to "18694")) {
            val value = cut.getValue(name).jsonPrimitive
            assertFalse(value.isString, name)
            assertEquals(number, value.content, name)
        }

        assertEquals(
            setOf(
                "provider",
                "model",
                "purpose",
                "index",
                "attempt",
                "ms",
                "ok",
                "kind",
                "pictures",
                "thinkingLevel",
                "replyStatus"
            ),
            done.keys
        )
        assertEquals("completed", done.str("replyStatus"))
        assertEquals("cutOff", answerFile(app, job, 1).str("outcome"))
        assertFalse(answerFile(app, job, 1).containsKey("schemaRefusal"))
    }

    private fun statusWithoutUsage(name: String, status: String) = testApplication {
        val app = layoutApp(dir, gemini(name, "good-split-window"))
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(status, firstCall(job).str("replyStatus"), name)
        assertTrue(tokenKeys.none { firstCall(job).containsKey(it) }, "$name: ${firstCall(job)}")
    }

    @Test
    fun `a cut-off reply with no usage tells its status and no number`() = statusWithoutUsage("cut-off", "incomplete")

    @Test
    fun `a reply that requires continuation tells that status and no number`() = statusWithoutUsage(
        "requires-continuation",
        "requires_continuation"
    )

    // The SDK reads the whole reply as its own types, so a usage that is not of the form makes a reply that could not be
    // read, and no plan is saved from it. Before, the numbers were left out and the plan was saved. A change of behavior
    // forced by the SDK.
    private fun usageIsRefused(name: String) = testApplication {
        val scripted = gemini(name)
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status, name)
        assertEquals("Gemini sent a reply that could not be read", job.error, name)
        assertEquals(1, scripted.calls.get(), "$name: a reply that cannot be read is not asked again")
        assertTrue(job.events("layoutSaved").isEmpty(), name)
    }

    @Test
    fun `a usage whose numbers are not whole numbers, are text or are an object is a reply that could not be read`() = usageIsRefused("usage-with-wrong-types")

    @Test
    fun `a usage that is not an object is a reply that could not be read`() = usageIsRefused(
        "usage-not-an-object"
    )

    @Test
    fun `a call that fails without the schema being dropped says schema, as before`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> HttpReply(500, "down") }
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status)
        assertFalse(job.events("providerCall").single().data!!.containsKey("schemaMode"))
        assertEquals("schema", answerFile(app, job, 1).str("schemaMode"))
    }

    @Test
    fun `a call that takes longer than its timeout fails the job with the time-out sentence`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> delay(10.seconds); okRecorded("good-split-window") }
        val app = layoutApp(dir, scripted, timeout = 300.milliseconds)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("Gemini did not answer in time", job.error)
        assertEquals("false", job.events("providerCall").single().data!!.getValue("ok").jsonPrimitive.content)
    }

    @Test
    fun `a reply of more than 512 KB is not read, and the job says so`() = testApplication {
        val big = buildJsonObject {
            put("status", "completed")
            put("steps", JsonArray(listOf(buildJsonObject {
                put("type", "model_output")
                put(
                    "content",
                    JsonArray(
                        listOf(buildJsonObject { put("type", "text"); put("text", "x".repeat(MAX_LAYOUT_REPLY_BYTES)) })
                    )
                )
            })))
        }.toString()
        val scripted = ScriptedGemini { _, _, _ -> ok(big) }
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("Gemini sent a reply that was too large", job.error)
        assertEquals(1, scripted.calls.get())
    }

    // What is refused before anything is asked.

    @Test
    fun `a request that does not fit is refused before the provider is asked`() = testApplication {
        val scripted = gemini("good-split-window")
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        fun generate(body: String, id: String = GOLDEN) = runBlocking { client.postJson("/api/campaigns/$id/layouts/generate", body) }
        assertEquals("The \"count\" must be 1 to 3, but is 0.", assertError(generate("{\"count\":0}"), HttpStatusCode.BadRequest, "bad_request").str("message"))
        assertEquals("The \"count\" must be 1 to 3, but is 4.", assertError(generate("{\"count\":4}"), HttpStatusCode.BadRequest, "bad_request").str("message"))
        assertEquals(
            "The \"direction\" must be at most 200 characters, but has 201.",
            assertError(generate("{\"direction\":\"" + "a".repeat(201) + "\"}"), HttpStatusCode.BadRequest, "bad_request").str("message")
        )
        assertEquals("The \"direction\" must be one line of plain text.", assertError(generate("{\"direction\":\"a\\nb\"}"), HttpStatusCode.BadRequest, "bad_request").str("message"))
        assertEquals(
            "The \"provider\" of a design must be gemini or openai.",
            assertError(generate("{\"provider\":\"placeholder\"}"), HttpStatusCode.BadRequest, "bad_request").str("message")
        )
        assertEquals(
            "The \"provider\" of a design must be gemini or openai.",
            assertError(generate("{\"provider\":\"photoroom\"}"), HttpStatusCode.BadRequest, "bad_request").str("message")
        )
        assertEquals(
            "Not available: set OPENAI_API_KEY in the .env file and restart the studio.",
            assertError(generate("{\"provider\":\"openai\"}"), HttpStatusCode.Conflict, "provider_unavailable").str("message")
        )
        assertEquals(
            "The \"fromLayoutId\" is not the id of a made layout.",
            assertError(generate("{\"fromLayoutId\":\"../x\"}"), HttpStatusCode.BadRequest, "bad_request").str(
                "message"
            )
        )
        assertEquals(
            "There is no layout \"made-aaaaaaaa\".",
            assertError(generate("{\"fromLayoutId\":\"made-aaaaaaaa\"}"), HttpStatusCode.NotFound, "not_found").str(
                "message"
            )
        )
        assertError(generate("{}", "no-such-campaign"), HttpStatusCode.NotFound, "not_found")
        assertError(generate("{\"unknown\":1}"), HttpStatusCode.BadRequest, "bad_request")
        assertEquals(0, scripted.calls.get())
        assertTrue(app.jobRunner.active(GOLDEN).isEmpty())
    }

    @Test
    fun `a request that names Gemini while OpenAI is the configured writer is written by Gemini, and the job and the file say so`() = testApplication {
        val scripted = gemini("good-split-window")
        val app = layoutApp(dir, scripted, extra = mapOf("OPENAI_API_KEY" to FAKE_KEY, "LAYOUT_PROVIDER" to "openai"))
        application { studioModule(app) }

        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1,\"provider\":\"gemini\"}"))

        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(1, scripted.calls.get(), "the scripted Gemini writer was asked")
        assertEquals(buildJsonObject { put("count", 1); put("provider", "gemini") }, job.request, "the job keeps the provider the request named")

        val asked = job.events("stageStarted").first()

        assertEquals("gemini", asked.data!!.getValue("provider").jsonPrimitive.content)
        assertEquals(DEFAULT_GEMINI_LAYOUT_MODEL, asked.data.getValue("model").jsonPrimitive.content)

        val made = job.events("layoutSaved").single().data!!.getValue("layoutId").jsonPrimitive.content
        val provenance = studioJson
            .parseToJsonElement(withContext(Dispatchers.IO) { Files.readString(app.workspace.root.resolve("layouts/$made.json")) })
            .jsonObject
            .getValue("provenance")
            .jsonObject

        assertEquals("gemini", provenance.str("provider"))
        assertEquals(DEFAULT_GEMINI_LAYOUT_MODEL, provenance.str("model"))
    }

    @Test
    fun `a campaign whose brief is not complete is refused with the brief's problems`() = testApplication {
        val scripted = gemini("good-split-window")
        val app = layoutApp(dir, scripted)
        val c = app.campaigns.require(GOLDEN)
        app.campaigns.write(c.copy(brief = c.brief.copy(message = "")))
        application { studioModule(app) }
        val refused = assertError(
            client.postJson("/api/campaigns/$GOLDEN/layouts/generate", "{}"),
            HttpStatusCode.UnprocessableEntity,
            "invalid"
        )
        assertEquals("The creative brief is not complete, so no layout can be made yet.", refused.str("message"))
        assertTrue(refused.getValue("details").jsonObject.getValue("problems").jsonArray.isNotEmpty())
        assertEquals(0, scripted.calls.get())
    }

    @Test
    fun `without a Gemini key nothing is asked, the answer says why, and the provider list has no layout model`() = testApplication {
        val scripted = gemini("good-split-window")
        val app = layoutApp(dir, scripted, key = null)
        application { studioModule(app) }
        val refused = assertError(
            client.postJson("/api/campaigns/$GOLDEN/layouts/generate", "{}"),
            HttpStatusCode.Conflict,
            "provider_unavailable"
        )
        assertTrue(refused.str("message").startsWith("Not available"), refused.str("message"))
        assertEquals(0, scripted.calls.get())
        val gemini = client
            .getText("/api/providers")
            .let { studioJson.parseToJsonElement(it).jsonArray }
            .map { it.jsonObject }
            .first { it.str("id") == "gemini" }
        assertFalse(gemini.containsKey("layoutModel"))
        val other = client
            .getText("/api/providers")
            .let { studioJson.parseToJsonElement(it).jsonArray }
            .map { it.jsonObject }
            .first { it.str("id") != "gemini" }
        assertFalse(other.containsKey("layoutModel"))
    }

    @Test
    fun `the model that writes layouts is the one named by the setting, the default without it, and a name that cannot be sent makes the provider unavailable for layouts`() = testApplication {
        val plain = layoutApp(dir, gemini("good-split-window"), folder = "plain")
        val named = layoutApp(
            dir,
            gemini("good-split-window"),
            extra = mapOf("GEMINI_LAYOUT_MODEL" to "gemini-test-1"),
            folder = "named"
        )
        val bad = layoutApp(
            dir,
            gemini("good-split-window"),
            extra = mapOf("GEMINI_LAYOUT_MODEL" to "Not A Model"),
            folder = "bad"
        )
        application { studioModule(plain) }
        fun layoutModelOf(app: StudioApp) = runBlocking { app.providerService.layoutModelId() }
        assertEquals(DEFAULT_GEMINI_LAYOUT_MODEL, layoutModelOf(plain))
        assertEquals("gemini-test-1", layoutModelOf(named))
        assertNull(layoutModelOf(bad))
        val gemini = client
            .getText("/api/providers")
            .let { studioJson.parseToJsonElement(it).jsonArray }
            .map { it.jsonObject }
            .first { it.str("id") == "gemini" }
        assertEquals(DEFAULT_GEMINI_LAYOUT_MODEL, gemini.str("layoutModel"))
        assertEquals(true, gemini.getValue("available").jsonPrimitive.content.toBoolean())
        val failure = runCatching { bad.providerService.layoutWriterFor() }.exceptionOrNull()
        assertEquals("The setting GEMINI_LAYOUT_MODEL is not a model name: use lower-case letters, digits, dots and hyphens, 64 characters at most.", (failure as ApiException).message)
        assertEquals("gemini-test-1", named.providerService.layoutWriterFor().model)
    }

    @Test
    fun `the thinking level is the setting, high without it, and a word that is not a level makes the provider unavailable with the sentence and no call`() = testApplication {
        // The default is medium now (the first live batch: high took 86 to 149 s a request and two answers were cut
        // off); the name of the test is as it was.
        val none = gemini("good-split-window")
        val plain = layoutApp(dir, none, folder = "plain")
        val blank = layoutApp(dir, none, extra = mapOf("GEMINI_LAYOUT_THINKING" to "  "), folder = "blank")
        val high = layoutApp(dir, none, extra = mapOf("GEMINI_LAYOUT_THINKING" to "high"), folder = "high")
        val minimal = layoutApp(dir, none, extra = mapOf("GEMINI_LAYOUT_THINKING" to "minimal"), folder = "minimal")
        application { studioModule(minimal) }
        assertEquals("medium", plain.providerService.layoutWriterFor().thinkingLevel)
        assertEquals("medium", blank.providerService.layoutWriterFor().thinkingLevel)
        assertEquals("high", high.providerService.layoutWriterFor().thinkingLevel)

        for (level in listOf("low", "xhigh"))
            assertEquals(
                level,
                layoutApp(dir, none, extra = mapOf("GEMINI_LAYOUT_THINKING" to level), folder = level)
                    .providerService.layoutWriterFor()
                    .thinkingLevel
            )

        val sentence = "The setting GEMINI_LAYOUT_THINKING must be one of low, medium, high or xhigh."
        val refusal = runCatching { minimal.providerService.layoutWriterFor() }.exceptionOrNull() as ApiException
        assertEquals(sentence, refusal.message)
        assertEquals(sentence, assertError(client.postJson("/api/campaigns/$GOLDEN/layouts/generate", "{}"), HttpStatusCode.Conflict, "provider_unavailable").str("message"))
        assertEquals(0, none.calls.get())
        assertEquals(emptyList(), answers(minimal))
    }

    @Test
    fun `the thinking level of the setting is the level of every request of the job`() = testApplication {
        val scripted = gemini("good-split-window")
        val app = layoutApp(dir, scripted, extra = mapOf("GEMINI_LAYOUT_THINKING" to "high"))
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(
            "high",
            studioJson
                .parseToJsonElement(scripted.bodies.single())
                .jsonObject
                .getValue("generation_config")
                .jsonObject
                .getValue("thinking_level")
                .jsonPrimitive.content
        )
        assertEquals("high", job.events("providerCall").single().data!!.getValue("thinkingLevel").jsonPrimitive.content)
        assertEquals("high", answerFile(app, job, 1).str("thinkingLevel"))
    }

    // One job at a time, and a canceled one.

    @Test
    fun `a second job for the campaign is refused while one runs, and a cancelled job keeps the layouts that had finished`() = testApplication {
        val release = CompletableDeferred<Unit>()
        val scripted = ScriptedGemini { _, input, _ ->
            if (candidateOf(input) == 1) goodAnswerFor(input) else { release.await(); goodAnswerFor(input) }
        }
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val jobId = client.startLayouts(GOLDEN, "{\"count\":2}")
        val second = assertError(client.postJson("/api/campaigns/$GOLDEN/layouts/generate", "{}"), HttpStatusCode.Conflict, "conflict")
        assertEquals("Layouts are already being made for this campaign.", second.str("message"))
        withTimeout(120.seconds) {
            while (app.jobRunner.find(jobId)?.events?.any { it.type == "layoutSaved" } != true)
                delay(25.milliseconds)
        }
        assertEquals(HttpStatusCode.OK, client.postJson("/api/jobs/$jobId/cancel", "").status)
        val job = app.awaitJob(jobId)
        assertEquals(JobStatus.CANCELLED, job.status)
        release.complete(Unit)
        assertEquals(1, layoutFiles(app).size, "the one that had passed was kept, the one that was waiting was not saved")
        assertEquals(
            LayoutStatus.CANDIDATE,
            (app.layouts.lookup(layoutFiles(app).single()) as LayoutLookup.Found).layout.status
        )
    }

    // The limit of stored layouts.

    @Test
    fun `with 200 layouts stored and every one used by a campaign no layout is asked for and none is imported, and the message says why`() = testApplication {
        val scripted = gemini("good-split-window")
        val app = layoutApp(dir, scripted)
        app.storeUsedDesigns(MAX_MADE_LAYOUTS)
        application { studioModule(app) }
        val sentence =
            "200 made layouts are stored, and none can be removed to make room: every one of them is used by a campaign, belongs to a job that is still running, or cannot be read. " +
                "Choose other layouts for those campaigns, or wait for those jobs to finish."
        assertEquals(
            sentence,
            assertError(
                client.postJson("/api/campaigns/$GOLDEN/layouts/generate", "{}"),
                HttpStatusCode.Conflict,
                "layout_limit"
            ).str("message")
        )
        assertEquals(
            sentence,
            assertError(
                client.postJson(
                    "/api/campaigns/$GOLDEN/layouts",
                    "{\"plan\":" + recordedText("good-split-window") + "}"
                ),
                HttpStatusCode.Conflict,
                "layout_limit"
            ).str("message")
        )
        assertEquals(0, scripted.calls.get())
        assertEquals(200, layoutFiles(app).size)
    }

    @Test
    fun `a job whose only layout passes after the last place was taken fails with the sentence about the limit, not with no layout passing`() = testApplication {
        lateinit var app: StudioApp
        val scripted = ScriptedGemini { _, input, _ ->
            // While the provider is asked, another layout, used by a campaign, takes the 200th place.
            app.storeUsedDesigns(1)
            recordedFor(input, "good-split-window")
        }
        app = layoutApp(dir, scripted)
        app.storeUsedDesigns(MAX_MADE_LAYOUTS - 1)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals(LAYOUT_LIMIT_SENTENCE, job.error)
        assertEquals(200, layoutFiles(app).size, "never more than 200")
        assertTrue(job.events("layoutSaved").isEmpty())
    }

    @Test
    fun `a job that finds room for one of its layouts saves that one and says that the others were not stored`() = testApplication {
        val scripted = ScriptedGemini { _, input, _ -> goodAnswerFor(input) }
        val app = layoutApp(dir, scripted)
        app.storeUsedDesigns(MAX_MADE_LAYOUTS - 1)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":2}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(200, layoutFiles(app).size, "never more than 200")
        assertEquals(1, job.events("layoutSaved").size)
        assertTrue(job.events("warning").any { it.message.contains("passed, but the most made layouts are stored and none can be removed to make room") }, job.events.toString())
    }

    // Revising a layout: a one-line direction makes a new layout from the plan of an existing one.

    /** Imports the recorded plan [name] as a candidate of [campaign] and returns its id. */
    private suspend fun HttpClient.importLayout(name: String = "good-split-window", campaign: String = GOLDEN): String {
        val response = postJson("/api/campaigns/$campaign/layouts", "{\"plan\":" + recordedText(name) + "}")
        check(response.status == HttpStatusCode.Created) { "the plan was not imported: " + response.status + " " + response.bodyAsText() }
        return response.bodyAsText().obj().str("id")
    }

    private fun storedPlanText(app: StudioApp, id: String): String = encodePlan(
        (app.layouts.lookup(id) as LayoutLookup.Found).accepted.plan
    )

    @Test
    fun `a revision sends the plan as the studio stored it and the direction, asks for one layout, and records the layout it came from`() = testApplication {
        val scripted = gemini("good-arch-and-sun-fitted-to-the-pack-shot")
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val sourceId = client.importLayout()
        val job = app.awaitJob(
            client.startLayouts(GOLDEN, "{\"fromLayoutId\":\"$sourceId\",\"direction\":\"  a bigger headline  \"}")
        )
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(
            buildJsonObject { put("count", 1); put("direction", "a bigger headline"); put("fromLayoutId", sourceId) },
            job.request,
            "the count is filled in: one for a revision"
        )
        assertEquals(1, scripted.calls.get())
        val input = scripted.inputs.single()
        assertTrue(
            storedPlanText(app, sourceId) in input.lines(),
            "the source plan is on a line of its own, as the studio writes it"
        )
        assertTrue("THE LAYOUT TO REVISE" in input && "\n\"a bigger headline\"\n" in input, input)
        assertTrue(input.indexOf(storedPlanText(app, sourceId)) < input.indexOf("\"a bigger headline\""), "the plan comes first, then the direction")
        assertTrue(input.trimEnd().endsWith("Answer with ONE complete new layout plan as one JSON object: change what the direction asks and keep everything else of the layout above."), input)
        assertEquals(PROMPT_VERSION, job.events("stageStarted").first().number("promptVersion"), "the job's first event says which version of the instructions asked")

        // The revision is a new layout beside the source, which is as it was; the file says where it came from and with
        // which instructions.
        val made = job.events("layoutSaved").single().data!!.getValue("layoutId").jsonPrimitive.content
        assertEquals(setOf(sourceId, made), layoutFiles(app).toSet())
        val newest = client.getJson("/api/layouts?campaignId=$GOLDEN").getValue("items").jsonArray.map { it.jsonObject }
        assertEquals(listOf(made, sourceId), newest.map { it.str("id") }, "the new layout is listed first")
        assertEquals("candidate", newest.last().str("status"))
        val file = studioJson
            .parseToJsonElement(withContext(Dispatchers.IO) { Files.readString(app.workspace.root.resolve("layouts/$made.json")) })
            .jsonObject
            .getValue("provenance")
            .jsonObject
        assertEquals(sourceId, file.str("fromLayoutId"))
        assertEquals("a bigger headline", file.str("direction"))
        assertEquals(PROMPT_VERSION, file.getValue("promptVersion").jsonPrimitive.content.toInt())
        assertFalse(file.containsKey("emphasis"), "a revision is not asked to lead with anything")
        assertFalse("Lead with" in input)
    }

    @Test
    fun `a revision of a rejected layout is asked for, and a count of two or three is asked for as it is`() = testApplication {
        val scripted = ScriptedGemini { _, input, _ -> okRecorded(if ("A person's direction" in input) "good-arch-and-sun-fitted-to-the-pack-shot" else "good-split-window") }
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val sourceId = client.importLayout()
        assertEquals(HttpStatusCode.OK, client.postJson("/api/layouts/$sourceId/reject", "").status)
        val job = app.awaitJob(
            client.startLayouts(GOLDEN, "{\"fromLayoutId\":\"$sourceId\",\"direction\":\"calmer\",\"count\":2}")
        )
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(2, job.request.getValue("count").jsonPrimitive.content.toInt())
        assertEquals(2, scripted.calls.get())
        assertEquals(2, job.events("layoutSaved").size, "both differ from the source, so both are kept")
        assertTrue(scripted.inputs.all { storedPlanText(app, sourceId) in it })
    }

    @Test
    fun `a revision with no direction, or a direction of blanks, is refused before any job, file or call`() = testApplication {
        val scripted = gemini("good-arch-and-sun-fitted-to-the-pack-shot")
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val sourceId = client.importLayout()
        val sentence = "The \"direction\" must say what to change when a layout is revised."

        for (body in listOf("{\"fromLayoutId\":\"$sourceId\"}", "{\"fromLayoutId\":\"$sourceId\",\"direction\":\"  \\t \"}", "{\"fromLayoutId\":\"$sourceId\",\"count\":1}"))
            assertEquals(sentence, assertError(client.postJson("/api/campaigns/$GOLDEN/layouts/generate", body), HttpStatusCode.BadRequest, "bad_request").str("message"), body)

        // A direction is not required without a layout to revise.
        assertEquals(HttpStatusCode.Accepted, client.postJson("/api/campaigns/$GOLDEN/layouts/generate", "{\"count\":1}").status)
        app.awaitJob(app.jobRunner.active(GOLDEN).single().id)
        assertEquals(1, scripted.calls.get(), "only the request without a source asked")
        assertEquals(1, app.jobs.forCampaign(GOLDEN).size)
    }

    @Test
    fun `a source layout of another brand answers as one that does not exist, and a source that cannot be read answers as an unreadable layout everywhere does`() = testApplication {
        val scripted = gemini("good-arch-and-sun-fitted-to-the-pack-shot")
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val summer = "summer-refresh"
        val theirs = client.importLayout("good-split-window", summer)
        val mine = client.importLayout("good-split-window", GOLDEN)
        assertNotEquals(mine, theirs)
        // Every status of another brand's layout is as an unknown id: the same status and the same body, with only the
        // id in it differing.
        suspend fun revise(campaign: String, id: String) = client.postJson("/api/campaigns/$campaign/layouts/generate", "{\"fromLayoutId\":\"$id\",\"direction\":\"calmer\"}")
        val unknown = assertError(revise(GOLDEN, "made-aaaaaaaa"), HttpStatusCode.NotFound, "not_found").toString().replace("made-aaaaaaaa", "ID")

        for (status in listOf("candidate", "accepted", "rejected")) {
            when (status) {
                "accepted" -> assertEquals(HttpStatusCode.OK, client.postJson("/api/layouts/$theirs/accept", "").status)
                "rejected" -> assertEquals(HttpStatusCode.OK, client.postJson("/api/layouts/$theirs/reject", "").status)
            }

            assertEquals(
                unknown,
                assertError(revise(GOLDEN, theirs), HttpStatusCode.NotFound, "not_found")
                    .toString()
                    .replace(theirs, "ID"),
                status
            )
        }

        // Not even the missing direction tells that the layout exists: another brand's is not there, whatever else the
        // request lacks.
        assertEquals(
            unknown,
            assertError(
                client.postJson("/api/campaigns/$GOLDEN/layouts/generate", "{\"fromLayoutId\":\"$theirs\"}"),
                HttpStatusCode.NotFound,
                "not_found"
            ).toString().replace(theirs, "ID")
        )
        assertEquals(0, scripted.calls.get())
        assertTrue(app.jobs.forCampaign(GOLDEN).isEmpty(), "no job was made for a source of another brand")

        // A file that cannot be read: the sentence of every other route.
        val broken = app.layouts.newId()
        app.layouts.write(
            MadeLayout(
                id = broken,
                name = "Damaged One",
                idea = "x",
                status = LayoutStatus.ACCEPTED,
                plan = recordedPlan("good-split-window"),
                source = LayoutSource.FILE,
                provenance = LayoutProvenance(
                    promptVersion = PROMPT_VERSION,
                    campaignId = "gone-campaign",
                    brandId = "migasol",
                    attempts = 0,
                    createdAt = "2026-01-01T00:00:00Z"
                ),
                // A recorded digest that is not the one of the plan's template: a file with no digest at all is never
                // proved again (LayoutStore.read), and this one is.
                proof = LayoutProofRecord(0, 0, 0, 0, 0, templateDigest = "0".repeat(64))
            )
        )
        val refused = assertError(revise(GOLDEN, broken), HttpStatusCode.UnprocessableEntity, "invalid")
        assertEquals("The made layout \"Damaged One\" cannot be read: ${staleLayoutProblem("the campaign it was made for no longer exists")}.", refused.str("message"))
        assertEquals(0, scripted.calls.get())
        assertTrue(app.jobs.forCampaign(GOLDEN).isEmpty())

        // The control: the same request for a layout of the campaign's own brand is taken.
        assertEquals(HttpStatusCode.Accepted, revise(GOLDEN, mine).status)
        assertEquals(JobStatus.SUCCEEDED, app.awaitJob(app.jobRunner.active(GOLDEN).single().id).status)
        assertEquals(1, scripted.calls.get())
    }

    @Test
    fun `a reply whose plan is the source's is a refused layout with the same-layout reason, and a repair that changes something is saved`() = testApplication {
        val scripted = gemini("good-split-window", "good-arch-and-sun-fitted-to-the-pack-shot")
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val sourceId = client.importLayout("good-split-window")
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"fromLayoutId\":\"$sourceId\",\"direction\":\"calmer\"}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val refusal = job.refusals().single()
        assertEquals("Layout 1 was refused: The model returned the same layout.", refusal.message)
        assertEquals(listOf("The model returned the same layout."), refusal.problems())
        assertEquals("rules", refusal.data!!.getValue("stage").jsonPrimitive.content)
        assertEquals("false", refusal.data.getValue("final").jsonPrimitive.content)
        assertEquals("refusedAsSame", answerFile(app, job, 1).str("outcome"))
        assertTrue("1. The model returned the same layout." in scripted.inputs[1], "the reason goes into the repair")
        assertEquals(2, job.events("layoutSaved").single().number("attempts"))
        assertEquals(2, layoutFiles(app).size)
        assertEquals(
            1,
            job.events("stageStarted").count { it.stage == "prove" },
            "the same plan was not proved again: only the one that changed was"
        )
    }

    @Test
    fun `a reply that is the source's again after the repair fails the job, with nothing saved and the same-layout reason as the last word`() = testApplication {
        val scripted = gemini("good-split-window")
        val app = layoutApp(dir, scripted)
        application { studioModule(app) }
        val sourceId = client.importLayout("good-split-window")
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"fromLayoutId\":\"$sourceId\",\"direction\":\"calmer\"}"))
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("No layout passed the checks.", job.error)
        assertEquals(4, scripted.calls.get(), "one call and three repairs")
        val refusals = job.refusals()
        assertEquals(
            listOf("false", "false", "false", "true"),
            refusals.map { it.data!!.getValue("final").jsonPrimitive.content }
        )
        assertEquals(listOf("The model returned the same layout."), refusals.last().problems())
        assertEquals(listOf(sourceId), layoutFiles(app))
        assertTrue(job.events("stageStarted").none { it.stage == "prove" }, "a plan that changes nothing is not proved")
    }

    @Test
    fun `the studio's digest of a plan says what is the same layout, a new name or idea is and another composition is not`() {
        assertEquals(
        planDigest(examplePlan),
        planDigest(examplePlan.copy(name = "Another Name", idea = "Said another way"))
    )
        assertTrue(planDigest(examplePlan) != planDigest(examplePlan.copy(type = PlanType.entries.first { it != examplePlan.type })))
        assertNotEquals(
            planDigest(examplePlan.copy(layouts = examplePlan.layouts.copy(square = examplePlan.layouts.tall))),
            planDigest(examplePlan)
        )
        assertTrue(Regex("[0-9a-f]{64}").matches(planDigest(examplePlan)))
    }

    @Test
    fun `every refusal that applies to a layout made from nothing applies to a revision, the legal line, the limit of 200, a key in the direction, and the proof`() = testApplication {
        val scripted = gemini("good-arch-and-sun-fitted-to-the-pack-shot")
        val app = layoutApp(dir, scripted, key = "ledger-Q7x9-notashape")
        application { studioModule(app) }
        val sourceId = client.importLayout()
        val body = "{\"fromLayoutId\":\"$sourceId\",\"direction\":\"calmer\"}"

        // A key, or something shaped like one, in the direction.
        for (direction in listOf("use ledger-Q7x9-notashape please", "Bearer abcdEFGH12345678", "like AIzaSyFAKE0123456789abcdefghijklmnop")) {
            val refused = assertError(client.postJson("/api/campaigns/$GOLDEN/layouts/generate", "{\"fromLayoutId\":\"$sourceId\",\"direction\":\"$direction\"}"), HttpStatusCode.BadRequest, "bad_request")
            assertEquals("The \"direction\" holds something that looks like a secret key.", refused.str("message"))
        }

        // Two hundred layouts are stored, every one used by a campaign (the source too): the source is one of them.
        app.storeUsedDesigns(MAX_MADE_LAYOUTS - 1)
        app.useDesign(sourceId)
        assertEquals(
            LAYOUT_LIMIT_SENTENCE,
            assertError(
                client.postJson("/api/campaigns/$GOLDEN/layouts/generate", body),
                HttpStatusCode.Conflict,
                "layout_limit"
            ).str("message")
        )

        for (id in app.layouts.ids().filter { it != sourceId })
            app.layouts.delete(id)

        // The legal line is marked required.
        val c = app.campaigns.require(GOLDEN)
        app.campaigns.write(c.copy(copy = c.copy.mapValues { it.value.copy(legalRequired = true, legal = it.value.legal ?: "Terms apply.") }))
        assertEquals("legal_required", assertError(client.postJson("/api/campaigns/$GOLDEN/layouts/generate", body), HttpStatusCode.UnprocessableEntity, "legal_required").str("code"))
        app.campaigns.write(app.campaigns.require(GOLDEN).let { now -> now.copy(copy = now.copy.mapValues { it.value.copy(legalRequired = false) }) })
        assertEquals(0, scripted.calls.get())
        assertTrue(app.jobs.forCampaign(GOLDEN).isEmpty())
        assertEquals(listOf(sourceId), layoutFiles(app))

        // The proof runs on the campaign's content: a button text over the limit fails every size, whatever the plan
        // is.
        val again = app.campaigns.require(GOLDEN)
        app.campaigns.write(again.copy(copy = again.copy.mapValues { it.value.copy(cta = "x".repeat(41)) }))
        val job = app.awaitJob(client.startLayouts(GOLDEN, body))
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("No layout passed the checks.", job.error)
        assertTrue(
            job
                .refusals()
                .first()
                .problems()
                .first()
                .contains("cta: the button label has 41 characters; the limit is 40"),
            job.refusals().first().problems().toString()
        )
        assertEquals(listOf(sourceId), layoutFiles(app))
    }

    // The loop: the studio corrects, judges every stage at once, keeps the shapes that passed and asks only for the
    // others.

    /**
     * The recorded plan the first candidate of a request for the seeded campaign is answered with when it is good: the
     * arch family, which passes every check.
     */
    private val goodArch: LayoutPlan get() = (decodePlan(recordedText("good-arch-golden")) as PlanResult.Ok<LayoutPlan>).value

    /**
     * [goodArch] with the text areas of tall and portrait drawn smaller than the rules allow: a fault of the rules in
     * those two shapes and in no other.
     */
    private fun LayoutPlan.withSmallWords(): LayoutPlan = copy(
        layouts = layouts.copy(
            tall = layouts.tall.copy(text = layouts.tall.text.copy(area = layouts.tall.text.area.copy(w = 3))),
            portrait = layouts.portrait.copy(
                text = layouts.portrait.text.copy(area = layouts.portrait.text.area.copy(w = 3))
            )
        )
    )

    /**
     * The studio's two corrections, both correcting nothing: a test of the loop does not depend on what the corrections
     * do.
     */
    private val noCorrections = Corrections(
        plan = { CorrectedPlan(plan = it, mends = emptyList()) },
        pictures = { _, _, _, _, _, _ -> null },
        fill = noFill,
        airy = noAiry,
        smallHeadline = noSmallHeadline,
        stance = noStance
    )

    private fun reply(plan: LayoutPlan) = modelReply(encodePlan(plan))

    /**
     * A shape as the plan writes it, with zoom and focus of its picture left out: the studio sets those itself on every
     * plan it saves (fitPlan), so they are not the model's to keep.
     */
    private fun LayoutPlan.shapeText(shape: AspectClass) = encodeShape(checkNotNull(layouts[shape]).let { it.copy(picture = it.picture?.copy(zoom = 100, focus = PictureFocus.CENTER)) })

    private fun storedPlan(app: StudioApp, job: Job): LayoutPlan =
        (app.layouts.lookup(job.events("layoutSaved").single().data!!.getValue("layoutId").jsonPrimitive.content) as LayoutLookup.Found).accepted.plan

    @Test
    fun `an answer whose faults the studio can all correct is saved with no second call, and a layoutMended event tells the corrections before the layout is saved`() = testApplication {
        val broken = goodArch.withSmallWords()
        val scripted = ScriptedGemini { _, _, _ -> reply(broken) }
        val app = layoutApp(dir, scripted)
        // The correction that puts the two text areas back: what the studio's own correction does for the faults it
        // knows, here in the place of it.
        val sentences = listOf(
            "tall: the text area was made 10 wide, as the rules ask.",
            "portrait: the text area was made 10 wide, as the rules ask."
        )
        app.layoutDesign.corrections = Corrections(
            plan = { plan -> CorrectedPlan(plan = plan.copy(layouts = plan.layouts.copy(tall = goodArch.layouts.tall, portrait = goodArch.layouts.portrait)), mends = listOf(Mend(AspectClass.TALL, MendKind.DECOR_CROSSES_WORDS, sentences[0]), Mend(AspectClass.PORTRAIT, MendKind.DECOR_CROSSES_WORDS, sentences[1]))) },
            fill = noFill, airy = noAiry, smallHeadline = noSmallHeadline, stance = noStance
        )
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(1, scripted.calls.get(), "no second call")
        assertTrue(job.refusals().isEmpty(), job.refusals().map { it.problems() }.toString())
        val mended = job.events("layoutMended").single()
        assertEquals(sentences, mended.data!!.getValue("sentences").jsonArray.map { it.jsonPrimitive.content })
        assertEquals(
            listOf("tall", "portrait"),
            mended.data.getValue("mends").jsonArray.map { it.jsonObject.getValue("shape").jsonPrimitive.content }
        )
        assertEquals(
            "decorCrossesWords",
            mended.data.getValue("mends").jsonArray.first().jsonObject.getValue("kind").jsonPrimitive.content
        )
        val saved = job.events("layoutSaved").single()
        assertTrue(
            job.events.indexOf(mended) < job.events.indexOf(saved),
            "the corrections are told before the layout is saved"
        )
        assertEquals(saved.data!!.getValue("layoutId").jsonPrimitive.content, mended.data.getValue("layoutId").jsonPrimitive.content)
        assertEquals(
            goodArch.shapeText(AspectClass.TALL),
            storedPlan(app, job).shapeText(AspectClass.TALL),
            "what is stored is the corrected plan"
        )
        assertEquals("accepted", answerFile(app, job, 1).str("outcome"))
    }

    @Test
    fun `an answer with a fault in tall and in portrait is judged by every stage at once, and the second request names exactly those two shapes and lists the others as kept`() = testApplication {
        val scripted = ScriptedGemini { call, _, _ -> reply(if (call == 1) goodArch.withSmallWords() else goodArch) }
        val app = layoutApp(dir, scripted)
        app.layoutDesign.corrections = noCorrections
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(2, scripted.calls.get())
        val refusal = job.refusals().single()
        // The rules stage speaks first, and the proof of the same answer speaks too: nothing waits for a repair.
        assertEquals("rules", refusal.data!!.getValue("stage").jsonPrimitive.content)
        assertTrue(refusal.problems().any { it.startsWith("tall text area: ") } && refusal.problems().any { it.startsWith("portrait text area: ") }, refusal.problems().toString())
        assertTrue(job.events("stageStarted").any { it.stage == "prove" }, "the proof ran on an answer the rules refused")
        assertTrue(job.events("layoutMended").isEmpty())
        val repair = scripted.inputs[1]
        assertTrue("Your previous answer, as the studio corrected it:\n" in repair, repair)
        assertTrue("These shapes passed every check and are kept exactly as they are; a change you make to them is ignored: skyscraper, square and landscape." in repair, repair)
        val told = repair.substringAfter("Rewrite only these shapes:\n").substringBefore("\nMend each fault by keeping").substringBefore("Faults beyond").substringBefore("\nThe studio set zoom").substringBefore("\nReturn the whole")
        val headings = told.lines().filter { it.isNotEmpty() && !it[0].isDigit() }
        assertEquals(listOf("tall", "portrait"), headings, told)
        assertTrue(
            repair.trimEnd().endsWith("Return the whole plan as JSON only, with the kept shapes copied unchanged."),
            repair
        )
        assertEquals(2, job.events("layoutSaved").single().number("attempts"))
    }

    @Test
    fun `a repair answer that also changes a shape that passed is saved with that shape as the first answer had it, and with the first answer's family and headline accent`() = testApplication {
        val first = goodArch.withSmallWords().copy(headlineAccent = HeadlineAccent.FIRST_LINE)
        val square = goodArch.layouts.square
        // The repair mends tall and portrait, changes the square (its words align the other way), the headline accent,
        // and writes another family.
        val second = goodArch.copy(
            headlineAccent = HeadlineAccent.LAST_LINE,
            layouts = goodArch.layouts.copy(square = square.copy(text = square.text.copy(align = if (square.text.align == TextAlign.LEFT) TextAlign.RIGHT else TextAlign.LEFT)))
        )
        assertNotEquals(
            first.shapeText(AspectClass.SQUARE),
            second.shapeText(AspectClass.SQUARE),
            "the two answers differ in square, or this test shows nothing"
        )
        val scripted = ScriptedGemini { call, _, _ -> modelReply(if (call == 1) encodePlan(first) else encodePlan(second).replace("\"type\":\"arch\"", "\"type\":\"diagonal\"")) }
        val app = layoutApp(dir, scripted)
        app.layoutDesign.corrections = noCorrections
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(2, scripted.calls.get(), job.refusals().map { it.problems() }.toString())
        val stored = storedPlan(app, job)

        for (shape in listOf(AspectClass.SKYSCRAPER, AspectClass.SQUARE, AspectClass.LANDSCAPE))
            assertEquals(first.shapeText(shape), stored.shapeText(shape), "${shape.word} is kept as the first answer had it")

        for (shape in listOf(AspectClass.TALL, AspectClass.PORTRAIT))
            assertEquals(second.shapeText(shape), stored.shapeText(shape), "${shape.word} is the repair's")

        assertEquals(first.type, stored.type)
        assertEquals(HeadlineAccent.FIRST_LINE, stored.headlineAccent)
        assertEquals("accepted", answerFile(app, job, 2).str("outcome"))
        assertTrue(
            "\"type\":\"diagonal\"" in answerFile(app, job, 2).str("answer"),
            "the answer file keeps the model's answer as it was written"
        )
    }

    @Test
    fun `a correction that does not make the answer pass is told before the refusal, and the next request says which corrections the studio made`() = testApplication {
        val sentence = "tall: the text area was moved one cell."
        val scripted = ScriptedGemini { call, _, _ -> reply(if (call == 1) goodArch.withSmallWords() else goodArch) }
        val app = layoutApp(dir, scripted)
        // A correction that is made but leaves the answer refused: the studio tells it, shows the model the plan as
        // corrected, and asks only for what is left.
        app.layoutDesign.corrections = Corrections(plan = { plan -> CorrectedPlan(plan = plan, mends = if (plan == goodArch) emptyList() else listOf(Mend(AspectClass.TALL, MendKind.DECOR_CROSSES_WORDS, sentence))) }, fill = noFill, airy = noAiry, smallHeadline = noSmallHeadline, stance = noStance)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val mended = job.events("layoutMended").single()
        assertEquals(1, mended.number("attempt"))
        assertFalse(mended.data!!.containsKey("layoutId"), "the layout was not saved by this call")
        assertTrue(
            job.events.indexOf(mended) < job.events.indexOf(job.refusals().single()),
            "the corrections are told before the refusal"
        )
        assertTrue("The studio made these corrections; keep them:\n- $sentence\n" in scripted.inputs[1], scripted.inputs[1])
    }

    @Test
    fun `an answer that is not a plan is repeated in the old form with its reasons, and the shapes that passed in an earlier answer are not taken from it`() = testApplication {
        val scripted = ScriptedGemini { call, _, _ ->
            when (call) {
                1 -> reply(goodArch.withSmallWords())
                2 -> okRecorded("not-json")
                else -> reply(goodArch)
            }
        }
        val app = layoutApp(dir, scripted)
        app.layoutDesign.corrections = noCorrections
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(3, scripted.calls.get())
        assertTrue("Your previous answer, as the studio corrected it:" in scripted.inputs[1])
        assertTrue("Your previous answer:\n" in scripted.inputs[2] && "It was refused for these reasons:" in scripted.inputs[2] && "kept exactly" !in scripted.inputs[2], scripted.inputs[2])
        assertEquals(3, job.events("layoutSaved").single().number("attempts"))
    }

    @Test
    fun `a merged plan that still fails is refused by the rules and proved again, and the next request keeps the shapes of the first answer, not the changed ones`() = testApplication {
        val first = goodArch.withSmallWords()
        val square = first.layouts.square
        // The second answer leaves tall and portrait small and also changes the square, which passed: the merge ignores
        // the square and the plan still fails.
        val second = first.copy(layouts = first.layouts.copy(square = square.copy(text = square.text.copy(align = if (square.text.align == TextAlign.LEFT) TextAlign.RIGHT else TextAlign.LEFT))))
        assertNotEquals(
            first.shapeText(AspectClass.SQUARE),
            second.shapeText(AspectClass.SQUARE),
            "the two answers differ in square, or this test shows nothing"
        )
        val scripted = ScriptedGemini { call, _, _ -> reply(when (call) { 1 -> first; 2 -> second; else -> goodArch }) }
        val app = layoutApp(dir, scripted)
        app.layoutDesign.corrections = noCorrections
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(3, scripted.calls.get())
        val refusals = job.refusals()
        assertEquals(listOf(1, 2), refusals.map { it.number("attempt") })
        assertEquals(listOf("rules", "rules"), refusals.map { it.data!!.getValue("stage").jsonPrimitive.content })
        val provedBeforeSecondRefusal = job.events.take(job.events.indexOf(refusals[1])).count { it.type == "stageStarted" && it.stage == "prove" }
        assertTrue(provedBeforeSecondRefusal >= 2, "the merged plan was proved again, not only the first answer: $provedBeforeSecondRefusal")
        val repair = scripted.inputs[2]
        assertTrue("a change you make to them is ignored: skyscraper, square and landscape." in repair, repair)
        assertTrue(encodeShape(first.layouts.square) in repair, "the first answer's square is shown")
        assertFalse(encodeShape(second.layouts.square) in repair, "the changed square is not")
        assertEquals(3, job.events("layoutSaved").single().number("attempts"))
    }

    @Test
    fun `a plan that the studio corrected into one that holds a configured key is refused with no repair and nothing is saved`() = testApplication {
        val secret = "ledger-Q7x9-notashape"
        val scripted = ScriptedGemini { _, _, _ -> reply(goodArch) }
        val app = layoutApp(dir, scripted, key = secret)
        app.layoutDesign.corrections = Corrections(
            plan = { CorrectedPlan(plan = it.copy(idea = "x " + secret), mends = emptyList()) },
            pictures = noCorrections.pictures,
            fill = noFill,
            airy = noAiry,
            smallHeadline = noSmallHeadline,
            stance = noStance
        )
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals(1, scripted.calls.get(), "a plan with a key in it is not repaired")
        assertTrue(app.layouts.ids().isEmpty())
        assertEquals(
            listOf("The text holds something that looks like a secret key, so it was not read."),
            job.refusals().single().problems()
        )
        assertTrue(job.events.none { secret in it.toString() }, "the key is in no event")
    }

    @Test
    fun `the type sets are tried once for a production, on the standard design, before the first request, and not for a job's own request`() = testApplication {
        val scripted = conceptAnswers()
        val app = designApp(dir, scripted)
        val calls = CopyOnWriteArrayList<String>()
        val callsBeforeFirstRequest = AtomicInteger(-1)
        app.layoutDesign.typeSetsFor = { base, _ ->
            calls += base.id

            if (scripted.calls.get() == 0)
                callsBeforeFirstRequest.set(calls.size)

            listOf(TypeSet.POSTER)
        }
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val production = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.SUCCEEDED, production.status, production.error)
        assertEquals(listOf("arch"), calls, "once, on the campaign's own standard design")
        assertEquals(1, callsBeforeFirstRequest.get(), "and before the model was asked")
        val plain = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, plain.status, plain.error)
        assertEquals(listOf("arch"), calls, "a job's own request does not try them")
    }
}
