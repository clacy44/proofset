package io.github.clacy44.creative.studio.design.picture

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.generate.FakeProvider
import io.github.clacy44.creative.pipeline.generate.GeneratorName
import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.generate.gemini.GeminiLayoutWriter
import io.github.clacy44.creative.pipeline.generate.gemini.GeminiSubjectLocator
import io.github.clacy44.creative.pipeline.generate.gemini.LAYOUT_CALL_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.placeholder.PlaceholderImageGenerator
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.located
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.design.asAi
import io.github.clacy44.creative.studio.design.layout.Corrections
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import io.github.clacy44.creative.studio.design.layout.events
import io.github.clacy44.creative.studio.design.layout.goodAnswerFor
import io.github.clacy44.creative.studio.design.layout.layoutApp
import io.github.clacy44.creative.studio.design.layout.locateApp
import io.github.clacy44.creative.studio.design.layout.locateFound
import io.github.clacy44.creative.studio.design.layout.locateNotFound
import io.github.clacy44.creative.studio.design.layout.modelReply
import io.github.clacy44.creative.studio.design.layout.plainPath
import io.github.clacy44.creative.studio.design.layout.problems
import io.github.clacy44.creative.studio.design.layout.recordedAnswer
import io.github.clacy44.creative.studio.design.layout.recordedText
import io.github.clacy44.creative.studio.design.layout.seededCanBox
import io.github.clacy44.creative.studio.design.layout.seededLocate
import io.github.clacy44.creative.studio.design.layout.startLayouts
import io.github.clacy44.creative.studio.design.layout.withoutSmallHeadline
import io.github.clacy44.creative.studio.design.layout.withoutStances
import io.github.clacy44.creative.studio.design.placeholderBody
import io.github.clacy44.creative.studio.design.startedProduction
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.examplesFolder
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.photographExamples
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.FAKE_KEY
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.workspace.seed.seedIfNeeded
import io.ktor.client.HttpClient
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * What the model is told when its panel lies over the can of the seeded photograph, once in each shape (the located box
 * is the can, so the product is "the product").
 */
private val PANEL_SENTENCES = listOf(
    "skyscraper panel 1 (Wide skyscraper 160x600): it covers 38% of the product, which lies in columns 2 to 9 and rows 3 to 9 (counted from 0); slide panel 1 along its edge or shrink it until it clears the product, or move the window; lay it behind the picture only when neither clears it",
    "tall panel 1 (Half-page 300x600): it covers 100% of the product, which lies in columns 3 to 8 and rows 3 to 9 (counted from 0); slide panel 1 along its edge or shrink it until it clears the product, or move the window; lay it behind the picture only when neither clears it",
    "portrait panel 1 (Portrait social 1080x1350): it covers 38% of the product, which lies in columns 4 to 7 and rows 3 to 9 (counted from 0); slide panel 1 along its edge or shrink it until it clears the product, or move the window; lay it behind the picture only when neither clears it",
    "square panel 1 (Square social 1080x1080): it covers 50% of the product, which lies in columns 4 to 7 and rows 3 to 9 (counted from 0); slide panel 1 along its edge or shrink it until it clears the product, or move the window; lay it behind the picture only when neither clears it",
    "landscape panel 1 (Landscape social 1200x628): it covers 50% of the product, which lies in columns 4 to 7 and rows 1 to 11 (counted from 0); slide panel 1 along its edge or shrink it until it clears the product, or move the window; lay it behind the picture only when neither clears it"
)

private const val LARKWELL = "summer-refresh"

/**
 * The first product of the seeded Larkwell campaign: a can on a stone ledge, a scene that the pixel measurement does
 * not find a subject in.
 */
private const val CAN = "Citrus Sparkling Water"

/**
 * The designer asks where the product is in a scene photograph (the seeded Larkwell campaign's two products are scenes;
 * the Golden Mornings campaign's second is one too) and uses the answer: the picture rules and the fit judge the
 * located product, the request says where it is, a stored answer is not asked again, and every failure of the locator
 * is quiet. Every provider is scripted: the writer of layouts and the locator answer from [ScriptedGemini], so nothing
 * can call out.
 */
@Tag("slow")
class SceneLocationTest {
    @TempDir
    lateinit var dir: Path

    private fun answerText(file: String): String = Json
        .parseToJsonElement(recordedAnswer(file))
        .jsonObject
        .getValue("answer")
        .jsonPrimitive.content

    private fun writing(text: String) = ScriptedGemini { _, _, _ -> modelReply(text) }

    /**
     * Imports the split-window layout as the one to revise (so that an answer reaches the picture stage whatever its
     * family is) and revises it once; returns the job when it ends.
     */
    private suspend fun HttpClient.revise(app: StudioApp, campaign: String = LARKWELL): Job {
        val source = postJson(
            "/api/campaigns/$campaign/layouts",
            "{\"plan\":" + recordedText("good-split-window") + "}"
        ).bodyAsText().obj().str("id")

        return app.awaitJob(
            startLayouts(campaign, "{\"count\":1,\"fromLayoutId\":\"$source\",\"direction\":\"another composition\"}")
        )
    }

    private fun Job.locateCalls() = events("providerCall").filter { it.data?.get("kind")?.jsonPrimitive?.content == "locate" }

    private fun Job.refused() = events("layoutRefused")

    private fun subjectFiles(app: StudioApp): List<Path> {
        val folder = app.workspace.root.resolve("layouts/subjects")
        return if (Files.isDirectory(folder)) Files.list(folder).use { it.toList() } else emptyList()
    }

    // ---- what it changes ----

    @Test
    fun `a plan whose panel covers the located product is refused at the picture stage with the sentence, and is saved as drawn when nothing is located`() {
        val answer = answerText("recorded-run-panel-over-half-the-product")
        val scripted = writing(answer)
        val locate = seededLocate(bar = locateNotFound())
        val app = locateApp(dir, scripted, locate)
        val job = jobOf(app)
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("No layout passed the checks.", job.error)
        assertEquals(4, scripted.calls.get(), "one call and three repairs")
        assertEquals(
            listOf("picture", "picture", "picture", "picture"),
            job.refused().map { it.data!!.getValue("stage").jsonPrimitive.content }
        )
        val problems = job.refused().first().problems()
        assertEquals(PANEL_SENTENCES, problems)
        problems.forEach { reason -> assertTrue(Regex("(?m)^\\d+\\. " + Regex.escape(reason)).containsMatchIn(scripted.inputs[1]), "the repair says, as a numbered line under its shape: $reason") }
        assertEquals(2, locate.calls.get(), "one request for each of the two photographs, and none for the repairs")
        assertEquals(
            "refusedByPicture",
            Json
                .parseToJsonElement(Files.readString(app.workspace.root.resolve("layouts/answers/${job.id}-1-1.json")))
                .jsonObject
                .str("outcome")
        )

        // The same answer with no locator, as the studio was until today: a scene has no subject, no rule runs, and the
        // panel that covers the can is saved.
        val saved = jobOf(layoutApp(dir.resolve("before"), writing(answer)))
        assertEquals(JobStatus.SUCCEEDED, saved.status, saved.error)
    }

    /** A revision of the campaign through the studio's routes on [app], run to its end. */
    private fun jobOf(app: StudioApp, campaign: String = LARKWELL): Job {
        lateinit var job: Job
        testApplication {
            application { studioModule(app) }
            job = client.revise(app, campaign)
        }
        return job
    }

    @Test
    fun `a plan that leaves the located product whole is saved, and the request says where the product is and what to keep clear of it`() = testApplication {
        val scripted = writing(answerText("real-2026-12-06-color-frame"))
        val locate = seededLocate()
        val app = locateApp(dir, scripted, locate)
        application { studioModule(app) }
        val job = client.revise(app)
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(emptyList(), job.refused().map { it.problems() })
        assertEquals(1, job.events("layoutSaved").size)
        assertEquals(1, scripted.calls.get())
        val pictures = scripted.inputs.single().substringAfter("PICTURES\n").substringBefore("\n\nFORMATS, by shape")
        assertEquals(
            "picture 1, attached as image 1: product 1's photograph, 2048x2048.\n  It is a scene; the product spans 41 to 59 percent of the width and 32 to 76 percent of the height of the photograph. " +
                "Keep all of it in view, and put no panel, gradient or words over it; the studio moves the photograph inside your window to help, but cannot move your panels.\npicture 2, attached as image 2: product 2's photograph, 2048x2048.\n  It is a scene; the product spans 37 to 62 percent of the width and 34 to 67 percent of the height of the photograph. " +
                "Keep all of it in view, and put no panel, gradient or words over it; the studio moves the photograph inside your window to help, but cannot move your panels.",
            pictures
        )
        assertFalse("smallest window" in scripted.inputs.single() && "scene" in pictures && "pack shot" in pictures)
    }

    @Test
    fun `a plan that cuts the located product at the answer's own focus is saved with a focus that does not, and the answer's own text is kept`() {
        val own = (decodePlan(answerText("real-2026-12-06-color-frame")) as PlanResult.Ok).value
        val cutting = own.withShape(AspectClass.PORTRAIT) { it.copy(picture = checkNotNull(it.picture).copy(focus = PictureFocus.TOP, zoom = 130)) }
        val text = encodePlan(cutting)
        val locate = seededLocate()
        val app = locateApp(dir, writing(text), locate)
        val job = jobOf(app)
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val file = Json
            .parseToJsonElement(Files.readString(app.workspace.root.resolve("layouts/answers/${job.id}-1-1.json")))
            .jsonObject
        assertEquals("accepted", file.str("outcome"))
        assertEquals(listOf("portrait"), file.getValue("fitted").jsonArray.map { it.jsonPrimitive.content })
        assertEquals(text.trim(), file.str("answer").trim(), "the answer is kept as it was written")
        val stored = (app.layouts.lookup(job.events("layoutSaved").single().data!!.getValue("layoutId").jsonPrimitive.content) as LayoutLookup.Found).accepted.plan
        val picture = checkNotNull(stored.layouts.portrait.picture)
        assertEquals(PictureFocus.CENTER to 130, picture.focus to picture.zoom, "the same zoom, the focus that keeps the can in the window")
        assertEquals(cutting.layouts.tall, stored.layouts.tall, "a shape that was whole is left as it was")

        // With no locator the answer's own focus is stored as it is: a scene's zoom and focus are the model's.
        val before = layoutApp(dir.resolve("before"), writing(text))
        val saved = jobOf(before)
        assertEquals(JobStatus.SUCCEEDED, saved.status, saved.error)
        val unchanged = (before.layouts.lookup(saved.events("layoutSaved").single().data!!.getValue("layoutId").jsonPrimitive.content) as LayoutLookup.Found).accepted.plan
        assertEquals(PictureFocus.TOP to 130, checkNotNull(unchanged.layouts.portrait.picture).let { it.focus to it.zoom })
    }

    @Test
    fun `with no locator a stored answer for the photograph is read, the request says where the product is, a panel over it is refused, and with no stored file it is as before`() {
        val answer = answerText("recorded-run-panel-over-half-the-product")

        // A job that has a locator stores the two answers (the can is found, the bar is not).
        val seeded = locateApp(dir.resolve("seeded"), writing(answer), seededLocate(bar = locateNotFound()))
        jobOf(seeded)
        val stored = subjectFiles(seeded)
        assertEquals(2, stored.size)

        // A studio with no locator is given the same files.
        val scripted = writing(answer)
        val bare = layoutApp(dir.resolve("bare"), scripted)
        assertNull(bare.providerService.subjectLocatorFor())
        val subjects = bare.workspace.root.resolve("layouts/subjects")
        Files.createDirectories(subjects)
        stored.forEach { Files.copy(it, subjects.resolve(it.fileName.toString())) }
        val job = jobOf(bare)

        assertEquals(JobStatus.FAILED, job.status)
        assertEquals(listOf("picture", "picture", "picture", "picture"), job.refused().map { it.data!!.getValue("stage").jsonPrimitive.content })
        assertEquals(PANEL_SENTENCES, job.refused().first().problems(), "the picture is judged by the hero findings")
        assertTrue("the product spans 41 to 59 percent of the width and 32 to 76 percent of the height" in scripted.inputs.first())
        assertEquals(emptyList(), job.locateCalls(), "there is no locator to call")

        // The same job with no stored file is as it was: a scene has no subject, and the panel is saved.
        val without = jobOf(layoutApp(dir.resolve("without"), writing(answer)))
        assertEquals(JobStatus.SUCCEEDED, without.status, without.error)
    }

    // ---- once per photograph ----

    @Test
    fun `a stored answer makes no second request, a not found answer is stored too, and the file holds the box, the provider, the model and the date and nothing else`() = testApplication {
        val scripted = writing(answerText("real-2026-12-06-color-frame"))
        val locate = seededLocate(bar = locateNotFound())
        val app = locateApp(dir, scripted, locate)
        application { studioModule(app) }
        val first = client.revise(app)
        assertEquals(JobStatus.SUCCEEDED, first.status, first.error)
        assertEquals(2, locate.calls.get())
        assertEquals(2, first.locateCalls().size)
        val files = subjectFiles(app)
        assertEquals(2, files.size)
        // The file is named for the SHA-256 of the bytes that were sent to the model: the PNG of at most 768 pixels.
        val sent = locate.pictures.map { it.single() }
        assertTrue(sent.all { it.mimeType == "image/png" })
        assertEquals(
            sent.map { photographDigest(it.bytes) + ".json" }.sorted(),
            files.map { it.fileName.toString() }.sorted()
        )
        val can = studioJson.parseToJsonElement(
            withContext(Dispatchers.IO) {
                Files.readString(
                    app.workspace.root.resolve("layouts/subjects/" + photographDigest(sent[0].bytes) + ".json")
                )
            }
        ).jsonObject
        assertEquals(setOf("outcome", "box", "provider", "model", "date"), can.keys)
        assertEquals("found", can.str("outcome"))
        assertEquals(listOf(320, 415, 755, 585), can.getValue("box").jsonArray.map { it.jsonPrimitive.content.toInt() })
        assertEquals("gemini", can.str("provider"))
        val bar = studioJson.parseToJsonElement(
            withContext(Dispatchers.IO) {
                Files.readString(
                    app.workspace.root.resolve("layouts/subjects/" + photographDigest(sent[1].bytes) + ".json")
                )
            }
        ).jsonObject
        assertEquals(setOf("outcome", "provider", "model", "date"), bar.keys)
        assertEquals("notFound", bar.str("outcome"))

        val second = client.revise(app)
        assertEquals(JobStatus.SUCCEEDED, second.status, second.error)
        assertEquals(2, locate.calls.get(), "no second request for the same photographs, found or not found")
        assertEquals(emptyList(), second.locateCalls())
        fun pictures(request: String) = request.substringAfter("PICTURES\n").substringBefore("\n\nFORMATS, by shape")
        assertEquals(pictures(scripted.inputs[0]), pictures(scripted.inputs[1]), "the request says the same from the store")
        assertTrue("the product spans 41 to 59 percent" in pictures(scripted.inputs[1]))
    }

    @Test
    fun `a request is sent for each photograph once for the job, before any candidate is asked, and the candidates share the answer`() = testApplication {
        val scripted = ScriptedGemini { _, input, _ -> goodAnswerFor(input) }
        val locate = seededLocate()
        val app = locateApp(dir, scripted, locate)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(LARKWELL, "{\"count\":3}"))
        assertTrue(scripted.calls.get() >= 3)
        assertEquals(2, locate.calls.get(), "two photographs, three candidates")
        val order = job.events.filter { it.type == "providerCall" }
        assertEquals(
            listOf("locate", "locate"),
            order.take(2).map { it.data!!.getValue("kind").jsonPrimitive.content },
            "the locating comes before any layout is asked for"
        )
    }

    // ---- a pack shot, and a photograph that is not sent ----

    @Test
    fun `a pack shot makes no request and a scene beside it makes one, in a campaign with both`() = testApplication {
        val scripted = ScriptedGemini { _, input, _ -> goodAnswerFor(input) }
        val locate = ScriptedGemini { _, _, _ -> locateNotFound() }
        val app = locateApp(dir, scripted, locate)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(1, locate.calls.get(), "the second product's photograph is a scene; the first is a pack shot")
        val asked = Json
            .parseToJsonElement(locate.bodies.single())
            .jsonObject
            .getValue("input")
            .jsonArray[0]
            .jsonObject
            .getValue("text")
            .jsonPrimitive.content
        assertTrue("Maple Style Syrup" in asked, asked)
        assertFalse("Pancake Mix" in asked, asked)
        assertEquals(1, job.locateCalls().size)
        assertEquals(2, job.locateCalls().single().data!!.getValue("product").jsonPrimitive.content.toInt())
    }

    @Test
    fun `with GEMINI_LAYOUT_PICTURE off no photograph is sent and nothing is located`() = testApplication {
        val scripted = writing(answerText("real-2026-12-06-color-frame"))
        val locate = seededLocate()
        val app = locateApp(dir, scripted, locate, extra = mapOf("GEMINI_LAYOUT_PICTURE" to " Off "))
        application { studioModule(app) }
        val job = client.revise(app)
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(0, locate.calls.get())
        assertEquals(emptyList(), locate.bodies.toList())
        assertEquals(emptyList(), job.locateCalls())
        assertEquals(emptyList(), subjectFiles(app))
        assertTrue(scripted.pictures.all { it.isEmpty() })
        assertTrue("product 1's photograph, 2048x2048 (not attached)." in scripted.inputs.single())
        assertTrue("It is a scene; the studio found no single product in it." in scripted.inputs.single())
    }

    // ---- failure is quiet ----

    @Test
    fun `a not found answer, an unusable one and a call that fails leave the designer exactly as it is with no locator, and only not found is stored`() {
        val answer = answerText("real-2026-12-06-color-frame")
        val withNone = writing(answer)
        val baseline = jobOf(layoutApp(dir.resolve("baseline"), withNone))
        assertEquals(JobStatus.SUCCEEDED, baseline.status, baseline.error)
        val cases = listOf(
            "not-found" to ScriptedGemini { _, _, _ -> locateNotFound() },
            "unusable" to ScriptedGemini { _, _, _ -> modelReply("There it is, on the left.") },
            "out-of-range" to ScriptedGemini { _, _, _ -> locateFound(0, 0, 1000, 1000) },
            "failed-status" to ScriptedGemini { _, _, _ -> modelReply("", status = "failed") },
            "server-error" to ScriptedGemini { _, _, _ -> HttpReply(500, "{}") }
        )

        for ((name, locate) in cases) {
            val scripted = writing(answer)
            val app = locateApp(dir.resolve(name), scripted, locate)
            val job = jobOf(app)
            assertEquals(JobStatus.SUCCEEDED, job.status, "$name: ${job.error}")
            assertEquals(
                withNone.inputs.single(),
                scripted.inputs.single(),
                "$name: the request is the one the designer makes with no locator"
            )
            assertEquals(1, scripted.calls.get(), name)
            assertEquals(baseline.events("layoutSaved").size, job.events("layoutSaved").size, name)
            assertEquals(emptyList(), job.refused(), name)
            assertEquals(2, job.locateCalls().size, name)
            val stored = subjectFiles(app).map { Json
                .parseToJsonElement(Files.readString(it))
                .jsonObject
                .str("outcome") }
            assertEquals(if (name == "not-found") listOf("notFound", "notFound") else emptyList(), stored, name)
            val ok = job.locateCalls().map { it.data!!.getValue("ok").jsonPrimitive.content }.toSet()
            assertEquals(if (name == "not-found") setOf("true") else setOf("false"), ok, name)
            assertEquals(
                setOf(0),
                job.locateCalls().map { it.data!!.getValue("index").jsonPrimitive.content.toInt() }.toSet(),
                "$name: the call is the job's, so no candidate's slot counts it"
            )
        }
    }

    @Test
    fun `a 429 from the locator stops every further request of the job, the writer's included, as a 429 from the writer does`() {
        val cases = listOf(
            "first photograph" to (ScriptedGemini { _, _, _ -> HttpReply(429, "{}") } to 1),
            "second photograph" to (ScriptedGemini { _, input, _ -> if (CAN in input) seededCanBox() else HttpReply(429, "{}") } to 2)
        )

        for ((name, scriptedLocate) in cases) {
            val (locate, requests) = scriptedLocate
            val scripted = writing(answerText("real-2026-12-06-color-frame"))
            val app = locateApp(dir.resolve(name), scripted, locate)
            val job = jobOf(app)
            assertEquals(JobStatus.FAILED, job.status, name)
            assertEquals("Gemini returned HTTP 429, so the studio sent no more requests.", job.error, name)
            assertEquals(0, scripted.calls.get(), "$name: no layout is asked for")
            assertEquals(requests, locate.calls.get(), "$name: the request that was limited is sent once, and no request after it")
            assertEquals(
                "Gemini returned HTTP 429",
                job.locateCalls().last().data!!.getValue("error").jsonPrimitive.content,
                name
            )
            assertEquals(false, job.locateCalls().last().data!!.getValue("ok").jsonPrimitive.content.toBoolean(), name)
            assertEquals(emptyList(), job.events("layoutSaved"), name)
            assertTrue(job.events("warning").any { "was not made: Gemini returned HTTP 429, so the studio sent no more requests." in it.message }, name)
        }
    }

    @Test
    fun `a job that must send no more requests locates nothing, and the same job that may locates the scene`() = runBlocking {
        for ((stopped, requests) in listOf(true to 0, false to 1)) {
            val locate = syrupBox()
            val app = locateApp(dir.resolve("stopped-$stopped"), writing("x"), locate)
            val reported = AtomicInteger()
            val locating = PictureLocating(
                checkNotNull(app.providerService.subjectLocatorFor()),
                { reported.incrementAndGet() },
                { stopped }
            )
            val look = app.designPictures.designLook(app.layoutContexts.layoutContext(GOLDEN), send = true, locating)
            assertEquals(requests, locate.calls.get(), "stopped $stopped")
            assertEquals(requests, reported.get(), "stopped $stopped")
            assertEquals(requests == 1, look.pictures.any { it.facts.located }, "stopped $stopped")
        }
    }

    // ---- the seam ----

    @Test
    fun `a locator exists only where a layout writer does, so there is none without a key, none for a model name that cannot be sent and none for a studio built with no factory`() = testApplication {
        val built = AtomicInteger()
        val noKey = locateApp(dir.resolve("none"), writing("x"), seededLocate(), key = null, built = built)
        assertNull(noKey.providerService.subjectLocatorFor())
        val badModel = locateApp(
            dir.resolve("model"),
            writing("x"),
            seededLocate(),
            extra = mapOf("GEMINI_LAYOUT_MODEL" to "Not A Model!"),
            built = built
        )
        assertNull(badModel.providerService.subjectLocatorFor())
        assertEquals(0, built.get())
        val withNone = layoutApp(dir.resolve("factory"), writing("x"))
        assertNull(withNone.providerService.subjectLocatorFor(), "no factory, no locator, whatever the key")

        val keyed = locateApp(
            dir.resolve("keyed"),
            writing("x"),
            seededLocate(),
            extra = mapOf("GEMINI_LAYOUT_MODEL" to "gemini-test-2"),
            built = built
        )
        val locator = assertNotNull(keyed.providerService.subjectLocatorFor())
        assertEquals(1, built.get())
        assertEquals("gemini-test-2", locator.model, "the layout writer's model setting")
        assertEquals("low", locator.thinkingLevel)

        application { studioModule(noKey) }
        assertError(client.postJson("/api/campaigns/$LARKWELL/layouts/generate", "{}"), HttpStatusCode.Conflict, "provider_unavailable")
        assertEquals(1, built.get(), "a request for layouts with no key builds no locator: the one build is the keyed studio's")
    }

    @Test
    fun `the key check the locator is given is the studio's own, which holds the configured key and what looks like one`() {
        var given: ((String) -> Boolean)? = null
        val app = StudioApp(
            StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, examplesFolder), mapOf("GEMINI_API_KEY" to FAKE_KEY),
            subjectLocatorFactory = { _, model, holdsKey -> given = holdsKey; GeminiSubjectLocator(model, holdsKey, client = FakeProvider.of { HttpReply(500, "{}") }.textClient()) }
        )
        assertNotNull(app.providerService.subjectLocatorFor())
        val holds = checkNotNull(given)
        assertTrue(holds("the name $FAKE_KEY"))
        assertTrue(holds("sk-ab12cd34"))
        assertFalse(holds("Citrus Sparkling Water. Lightly sparkling water with lemon and lime, in a slim can"))
    }

    private fun productionApp(
        scripted: ScriptedGemini,
        locate: ScriptedGemini,
        builtWriters: AtomicInteger,
        builtLocators: AtomicInteger
    ): StudioApp {
        val app = StudioApp(
            StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, photographExamples),
            plainPath + mapOf("GEMINI_API_KEY" to FAKE_KEY),
            // recorded before systems (prompt 12 and earlier)
            designSystems = emptyList(),
            generatorFactory = { name, _ -> if (name == GeneratorName.PLACEHOLDER) PlaceholderImageGenerator() else error("a production test builds the placeholder only") },
            layoutWriterFactory = { _, model, thinking ->
                builtWriters.incrementAndGet()
                GeminiLayoutWriter(model, timeout = LAYOUT_CALL_TIMEOUT, thinking = thinking, client = FakeProvider.of { body -> scripted.send(body) }.textClient())
            },
            subjectLocatorFactory = { _, model, holdsKey ->
                builtLocators.incrementAndGet()
                GeminiSubjectLocator(model, holdsKey, client = FakeProvider.of { body -> locate.send(body) }.textClient())
            }
        )
        // These productions are about the writer and the locator: the recorded good answers are narrow-column designs
        // that the small-headline check (measured with the engine's builds) now refuses, so it is off here.
        app.layoutDesign.corrections = Corrections().withoutSmallHeadline().withoutStances()
        runBlocking { seedIfNeeded(app) }
        return app
    }

    @Test
    fun `a standard production and a kept design build no locator, and a production that asks the model for a design builds one and locates the scene`() = testApplication {
        val scripted = ScriptedGemini { _, input, _ -> goodAnswerFor(input) }
        val locate = ScriptedGemini { _, _, _ -> locateNotFound() }
        val writers = AtomicInteger()
        val locators = AtomicInteger()
        val app = productionApp(scripted, locate, writers, locators)
        application { studioModule(app) }

        for (design in listOf(null, "keep", "auto")) {
            val body = if (design == null) placeholderBody() else placeholderBody("\"design\":\"$design\"")
            val job = app.awaitJob(client.startedProduction(GOLDEN, body))
            assertEquals(JobStatus.SUCCEEDED, job.status, "$design: ${job.error}")
        }

        assertEquals(0, writers.get())
        assertEquals(0, locators.get(), "a standard design, a kept one and the default build no locator")
        assertEquals(0, locate.calls.get())

        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(1, writers.get())
        assertEquals(1, locators.get())
        assertEquals(1, locate.calls.get(), "the scene beside the pack shot is located, once for the production")
        assertEquals(1, job.locateCalls().size)

        // The campaign now has a made design: a production that keeps it, and the default, which keeps a usable one,
        // ask for no design and so build no writer and no locator.
        for (design in listOf("keep", null)) {
            val body = if (design == null) placeholderBody() else placeholderBody("\"design\":\"$design\"")
            val kept = app.awaitJob(client.startedProduction(GOLDEN, body))
            assertEquals(JobStatus.SUCCEEDED, kept.status, "$design: ${kept.error}")
            assertEquals(emptyList(), kept.locateCalls(), design)
        }

        assertEquals(1, writers.get(), "a kept design builds no writer")
        assertEquals(1, locators.get(), "a kept design builds no locator")
        assertEquals(1, locate.calls.get(), "a kept design sends no request")
    }

    /**
 * The bottle of the seeded Golden Mornings photograph of the syrup (product 2, a scene), boxed loosely as a model may:
 * from 30 to 52 percent of the width and 35 to 75 of the height. The recorded golden answers' windows show it whole
 * only when the studio's fit for the pack shot (product 1) leaves the zoom and focus where they are: the fit of the
 * pack shot alone cuts it at the left of the skyscraper window and the job is refused.
 */
    private fun syrupBox() = ScriptedGemini { _, _, _ -> locateFound(350, 300, 750, 520) }

    private fun Job.namingSecondProduct() = refused().flatMap { it.problems() }.filter { "product 2" in it }

    @Test
    fun `a campaign with a pack shot and a located scene is designed with a fit that keeps the scene's product whole, so the design is saved and none is refused for product 2`() = testApplication {
        val scripted = ScriptedGemini { _, input, _ -> goodAnswerFor(input) }
        val locate = syrupBox()
        val app = locateApp(dir, scripted, locate)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, "${job.error} ${job.refused().map { it.problems() }}")
        assertEquals(1, locate.calls.get(), "the scene's photograph is located; the pack shot's is not")
        assertEquals(1, job.events("layoutSaved").size)
        assertEquals(emptyList(), job.namingSecondProduct())
    }

    @Test
    fun `a production that asks the model for a design of a pack shot and a located scene saves it, and none is refused for product 2`() = testApplication {
        val scripted = ScriptedGemini { _, input, _ -> goodAnswerFor(input) }
        val locate = syrupBox()
        val writers = AtomicInteger()
        val locators = AtomicInteger()
        val app = productionApp(scripted, locate, writers, locators)
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.SUCCEEDED, job.status, "${job.error} ${job.refused().map { it.problems() }}")
        assertEquals(1, locate.calls.get())
        assertTrue(job.events("layoutSaved").isNotEmpty(), "${job.events.map { it.type + ": " + it.message }}")
        assertEquals(emptyList(), job.namingSecondProduct())
    }

    // ---- what leaves ----

    @Test
    fun `no byte, Base64 text, asset id or path of a photograph is in any event, answer or file the designer keeps`() = testApplication {
        val scripted = writing(answerText("real-2026-12-06-color-frame"))
        val locate = seededLocate(
            bar = locateFound(
                340, 370, 670, 620,
                usage = buildJsonObject { put("total_input_tokens", 1200); put("total_output_tokens", 30); put("total_thought_tokens", 7); put("total_tokens", 1237) }
            )
        )
        val app = locateApp(dir, scripted, locate)
        application { studioModule(app) }
        val job = client.revise(app)
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val sent = locate.pictures.map { it.single().bytes }
        val encoded = sent.map { Base64.getEncoder().encodeToString(it) }
        assertTrue(encoded.all { it.length > 1000 }, "the photographs are real pictures")
        val assets = app.campaigns.require(LARKWELL).media.values.mapNotNull { it.heroAssetId }
        assertEquals(2, assets.size)
        val keptFiles = listOf("jobs", "layouts").flatMap { folder ->
            val root = app.workspace.root.resolve(folder)
            withContext(Dispatchers.IO) {
                if (Files.isDirectory(root))
                    Files.walk(root).use { walk -> walk.filter { Files.isRegularFile(it) }.toList() }
                else
                    emptyList()
            }
        }
        assertTrue(keptFiles.size >= 5, keptFiles.toString())
        val kept = buildList {
            addAll(withContext(Dispatchers.IO) { keptFiles.map { it.toString() to Files.readString(it) } })
            add("the job" to studioJson.encodeToString(Job.serializer(), job))
        }
        val forbidden = buildList {
            encoded.mapTo(this) { it.take(200) }
            addAll(assets)
            add("hero.jpg")
            add("generated-1x1")
            add(app.workspace.root.toString().replace('\\', '/'))
            add(examplesFolder.toString().replace('\\', '/'))
            add("iVBORw0KGgo")
        }

        for ((name, text) in kept)
            for (piece in forbidden)
                assertFalse(piece in text.replace('\\', '/'), "$name holds ${piece.take(40)}")

        // The call is told by the same fields as a layout's call, and by the product's number.
        val call = job.locateCalls().last().data!!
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
                "product",
                "thinkingLevel",
                "replyStatus",
                "inputTokens",
                "outputTokens",
                "thoughtTokens",
                "totalTokens"
            ),
            call.keys
        )
        assertEquals("gemini", call.str("provider"))
        assertEquals("layout", call.str("purpose"))
        assertEquals("locate", call.str("kind"))
        assertEquals(
            setOf(0),
            job.locateCalls().map { it.data!!.getValue("index").jsonPrimitive.content.toInt() }.toSet(),
            "index 0: the call is the job's, made before any candidate"
        )
        assertEquals("low", call.str("thinkingLevel"))
        assertEquals("completed", call.str("replyStatus"))
        assertEquals(
            listOf(1200, 30, 7, 1237),
            listOf("inputTokens", "outputTokens", "thoughtTokens", "totalTokens").map { call
                .getValue(it)
                .jsonPrimitive.content
                .toInt() }
        )
        assertEquals(1, call.getValue("pictures").jsonPrimitive.content.toInt())
        assertEquals(
            listOf(1, 2),
            job.locateCalls().map { it.data!!.getValue("product").jsonPrimitive.content.toInt() }
        )
        assertFalse(job.locateCalls().any { it.message.contains("asset") || it.message.contains("hero") })
    }

    // ---- the request text ----

    @Test
    fun `the request for a campaign whose products are located scenes is worded as the recorded one`() = testApplication {
        val scripted = writing("This is not a plan.")
        val app = locateApp(dir, scripted, seededLocate())
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(LARKWELL, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals(
            withContext(Dispatchers.IO) { Files.readString(Path.of("src/test/resources/layout-prompts/user-located-scene.txt")) },
            scripted.inputs.first()
        )
    }
}
