package io.github.clacy44.creative.studio.keys

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.classic.spi.IThrowableProxy
import ch.qos.logback.core.read.ListAppender
import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanOk
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanRefused
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.invalid
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.campaign.model.DesignMode
import io.github.clacy44.creative.studio.design.BRIEF_HOLDS_KEY_SENTENCE
import io.github.clacy44.creative.studio.design.asAi
import io.github.clacy44.creative.studio.design.designApp
import io.github.clacy44.creative.studio.design.designBlock
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import io.github.clacy44.creative.studio.design.layout.events
import io.github.clacy44.creative.studio.design.layout.gateLayout
import io.github.clacy44.creative.studio.design.layout.layoutApp
import io.github.clacy44.creative.studio.design.layout.modelReply
import io.github.clacy44.creative.studio.design.layout.okRecorded
import io.github.clacy44.creative.studio.design.layout.problems
import io.github.clacy44.creative.studio.design.layout.recordedAnswer
import io.github.clacy44.creative.studio.design.layout.recordedFor
import io.github.clacy44.creative.studio.design.layout.recordedPlan
import io.github.clacy44.creative.studio.design.layout.recordedText
import io.github.clacy44.creative.studio.design.layout.startLayouts
import io.github.clacy44.creative.studio.design.model.ImportLayoutRequest
import io.github.clacy44.creative.studio.design.startProduction
import io.github.clacy44.creative.studio.design.startedProduction
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.getText
import io.github.clacy44.creative.studio.job.JobFailure
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.FakeGenerator
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.production.providerApp
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.seededApp
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.workspace.seed.seedIfNeeded
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.get as routeGet
import io.ktor.server.routing.routing
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir
import org.slf4j.LoggerFactory

/** S3: no key, URL or header from a provider reaches a job, an answer or a file of the workspace. */
@Tag("slow")
class KeyLeakTest {
    @TempDir
    lateinit var dir: Path

    /**
     * Every line that the "studio" logger and the root logger take while a test runs, with the text of its throwable
     * and the causes of that: what a log file or a console would hold. Detached when the test is over.
     */
    private class LogCapture {
        private val appender = ListAppender<ILoggingEvent>().also { it.start() }
        private val loggers = listOf("studio", Logger.ROOT_LOGGER_NAME).map { LoggerFactory.getLogger(it) as Logger }

        init {
            loggers.forEach { it.addAppender(appender) }
        }

        private fun textOf(throwable: IThrowableProxy?): String =
            if (throwable == null) "" else throwable.className + ": " + throwable.message + "\n" + textOf(throwable.cause)

        val text: String get() = appender.list.toList().joinToString("\n") { it.formattedMessage + " " + it.argumentArray.orEmpty().joinToString(" ") + " " + textOf(it.throwableProxy) }

        fun detach() {
            loggers.forEach { it.detachAppender(appender) }
            appender.stop()
        }
    }

    private val logs = LogCapture()

    @AfterTest
    fun detachLogs() = logs.detach()

    /** A key with no shape of any provider's, so that only knowing the configured value can remove it. */
    private val secret = "ledger-Q7x9-notashape"
    private val shaped = "AIzaSyFAKE0123456789abcdefghijklmnop"
    private val link = "https://generativelanguage.example/v1beta/interactions?key=$secret"

    private fun failures(call: Int): Exception = when (call % 3) {
        1 -> ImageGenerationException("Gemini returned HTTP 400: the key $secret was refused, see $link")
        2 -> ImageGenerationException("Gemini returned HTTP 403: key $shaped is not allowed").also {
            it.initCause(
                io.github.clacy44.creative.pipeline.generate.ProviderFailure(
                    "Gemini returned HTTP 403",
                    "key $shaped is not allowed, see $link"
                )
            )
        }
        else -> IllegalStateException("x-goog-api-key: $secret sent to $link")
    }

    /** Every file of the workspace that holds [text], by relative name. */
    private fun filesHolding(app: StudioApp, text: String): List<String> = Files.walk(app.workspace.root).use { paths ->
        paths
            .filter { Files.isRegularFile(it) }
            .toList()
            .filter { String(Files.readAllBytes(it), Charsets.UTF_8).contains(text) }
            .map { app.workspace.root.relativize(it).toString() }
    }

    private fun assertClean(app: StudioApp, vararg texts: String) {
        for (leak in listOf(secret, shaped, "generativelanguage.example", "x-goog-api-key")) {
            for (text in texts) assertFalse(text.contains(leak), "${leak} in: ${text.take(300)}")
            assertEquals(emptyList(), filesHolding(app, leak), "a file of the workspace holds ${leak}")
        }
    }

    @Test
    fun `a failed hero generation tells the person what the provider said, with no key, link or header in any message, event, job or file`() = testApplication {
        val gemini = FakeGenerator(id = "gemini", failure = ::failures)
        val app = providerApp(dir, key = secret) { gemini }
        application { studioModule(app) }
        val started = client.postJson(
            "/api/campaigns/$GOLDEN/generations",
            "{\"productId\":\"hot-cake-mix\",\"shape\":\"1:1\",\"count\":3,\"provider\":\"gemini\"}"
        )
        assertEquals(HttpStatusCode.Accepted, started.status, started.bodyAsText())
        val job = app.awaitJob(started.bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.FAILED, job.status)
        val shown = client.getText("/api/jobs/${job.id}")
        assertClean(app, shown, job.error.orEmpty(), job.events.joinToString("\n") { it.message + " " + it.data })
        assertTrue(
            job.events.any { it.type == "providerCall" && it.message.contains("HTTP 4") },
            "the status is still told"
        )
        assertTrue(
            job.events.any { it.message.contains("[key removed]") || it.message.contains("[link removed]") },
            "and what was removed is marked"
        )
    }

    @Test
    fun `a failed backdrop generation passes its events, its error and its files through the same removal as a hero generation`() = testApplication {
        val gemini = FakeGenerator(id = "gemini", failure = ::failures)
        val app = providerApp(dir, key = secret) { gemini }
        application { studioModule(app) }
        val started = client.postJson("/api/campaigns/$GOLDEN/generations", "{\"productId\":\"hot-cake-mix\",\"shape\":\"1:1\",\"count\":3,\"provider\":\"gemini\",\"purpose\":\"background\"}")
        assertEquals(HttpStatusCode.Accepted, started.status, started.bodyAsText())
        val job = app.awaitJob(started.bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.FAILED, job.status)
        assertTrue(gemini.calls.get() > 0, "the provider was asked, so the failure path ran")
        assertTrue(
            job.events.any { it.type == "warning" && it.message.startsWith("Backdrop ") },
            "it is a backdrop job: ${job.events.map { it.message }}"
        )
        val shown = client.getText("/api/jobs/${job.id}")
        assertClean(app, shown, job.error.orEmpty(), job.events.joinToString("\n") { it.message + " " + it.data })
        assertTrue(
            job.events.any { it.type == "providerCall" && it.message.contains("HTTP 4") },
            "the status is still told"
        )
        assertTrue(
            job.events.any { it.message.contains("[key removed]") || it.message.contains("[link removed]") },
            "and what was removed is marked"
        )
        assertClean(app, logs.text)
    }

    @Test
    fun `a production run whose provider fails keeps every key, link and header out of its events, job, report and files`() = testApplication {
        val gemini = FakeGenerator(id = "gemini", failure = ::failures)
        val app = providerApp(dir, key = secret) { gemini }
        application { studioModule(app) }
        val c = app.campaigns.require("summer-refresh")
        app.campaigns.write(c.copy(media = c.media - "citrus-sparkling-water"))
        val body = "{\"productIds\":[\"citrus-sparkling-water\"],\"formatIds\":[\"social-square\"],\"provider\":\"gemini\"}"
        val started = client.postJson("/api/campaigns/summer-refresh/produce", body)
        assertEquals(HttpStatusCode.Accepted, started.status, started.bodyAsText())
        val job = app.awaitJob(started.bodyAsText().obj().str("jobId"))
        assertTrue(gemini.calls.get() > 0, "the provider was asked, so the failure path ran")
        val shown = client.getText("/api/jobs/${job.id}")
        assertClean(app, shown, job.error.orEmpty(), job.events.joinToString("\n") { it.message + " " + it.data })
        val reports = withContext(Dispatchers.IO) { Files.walk(app.workspace.root).use { p -> p.filter { it.fileName.toString().let { n -> n == "report.json" || n == "report.html" } }.toList() } }
        assertEquals(emptyList(), reports, "the run's own files (report, pictures) are no longer written, so no file of the workspace can hold what they held")
    }

    @Test
    fun `a key a header cannot carry reads as not available, with a note and without the key`() = testApplication {
        val bad = "AIzaSy\u201Cquoted\u201D0123456789abcdef"
        val app = seededApp(dir, mapOf("GEMINI_API_KEY" to bad, "OPENAI_API_KEY" to "sk-proj-AbCd1234EfGh5678"))
        application { studioModule(app) }
        val text = client.getText("/api/providers")
        assertFalse(text.contains("AIzaSy") || text.contains("quoted") || text.contains(bad), text)
        assertFalse(text.contains("sk-proj"), text)
        val providers = studioJson.parseToJsonElement(text) as JsonArray
        val gemini = providers.map { it as JsonObject }.first { it.str("id") == "gemini" }
        assertEquals("false", gemini.getValue("available").toString())
        assertTrue(gemini.str("note").startsWith("Not available"), gemini.str("note"))
        assertEquals(
            "true",
            providers
                .map { it as JsonObject }
                .first { it.str("id") == "openai" }
                .getValue("available")
                .toString()
        )
        // Asking for it by name is refused in the same words, not tried.
        val refused = client.postJson(
            "/api/campaigns/$GOLDEN/generations",
            "{\"productId\":\"hot-cake-mix\",\"shape\":\"1:1\",\"count\":1,\"provider\":\"gemini\"}"
        )
        assertEquals(HttpStatusCode.Conflict, refused.status)
        assertFalse(refused.bodyAsText().contains("AIzaSy"))
    }

    // The layout writer: a scripted transport stands in for the provider, and a key that comes back in a reply or in an
    // error is kept out of everything.

    /**
     * The text every place a layout job can leave a trace holds: the job as shown, its error, its events, and the files
     * of the workspace, answers included.
     */
    private fun assertLayoutJobClean(app: StudioApp, shown: String, job: Job) {
        assertClean(
            app,
            shown,
            job.error.orEmpty(),
            job.events.joinToString("\n") { it.message + " " + it.data },
            job.result.toString(),
            logs.text
        )
    }

    private fun answerFiles(app: StudioApp): List<Path> {
        val folder = app.workspace.root.resolve("layouts/answers")
        return if (Files.isDirectory(folder)) Files.list(folder).use { it.toList() } else emptyList()
    }

    private fun repeatedKey(name: String, folder: String) = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> okRecorded(name, secret) }
        val app = layoutApp(dir, scripted, key = secret, folder = folder)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status, name)
        assertEquals("No layout passed the checks.", job.error, name)
        assertEquals(1, scripted.calls.get(), "$name: an answer that repeats a key is not sent back in a repair")
        assertLayoutJobClean(app, client.getText("/api/jobs/${job.id}"), job)
        assertEquals(emptyList(), app.layouts.ids(), name)
        val files = answerFiles(app)
        assertEquals(1, files.size, name)
        val answer = withContext(Dispatchers.IO) { Files.readString(files.single()) }
        assertTrue(answer.contains("[key removed]"), "$name: the answer file says that something was removed: $answer")
        assertFalse(answer.contains(secret), name)
        assertFalse(client.getText("/api/layouts").contains(secret), name)
    }

    @Test
    fun `a layout that is named with the key is not read, not asked again, and leaves no key in any event, job, answer file or layout`() = repeatedKey("name-is-the-key", "workspace-a")

    @Test
    fun `an answer that repeats the key is not read, not asked again, and leaves no key in any event, job, answer file or layout`() = repeatedKey("not-json-echoes-key", "workspace-b")

    @Test
    fun `a key that comes back in a provider's error, with a link and a header name, is removed from the job and its events`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> HttpReply(400, recordedAnswer("http-400-key-refused", secret)) }
        val app = layoutApp(dir, scripted, key = secret)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("Gemini returned HTTP 400: The key [key removed] was refused. See [link removed]", job.error)
        assertLayoutJobClean(app, client.getText("/api/jobs/${job.id}"), job)
        assertEquals(1, scripted.calls.get())
    }

    @Test
    fun `a provider's refusal of the schema that holds the key and a link is kept as one line with neither, in the call event, the job and the answer file`() = testApplication {
        val scripted = ScriptedGemini { call, input, _ ->
            if (call == 1) HttpReply(400, recordedAnswer("http-400-schema-refused-multiline-with-link-and-key", secret)) else recordedFor(input, "good-split-window")
        }
        val app = layoutApp(dir, scripted, key = secret, folder = "workspace-e")
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(2, scripted.calls.get(), "the refused ask and its resend")
        assertTrue(scripted.bodies.none { secret in it }, "the key is not in what is sent")
        // The control: the message was kept, with the key in it removed and the links gone, and it is one line of at
        // most 300 characters.
        val kept = job.events("providerCall").single().data!!.str("schemaRefusal")
        assertTrue(
            kept.startsWith(
                "The response schema was refused. Field 'layouts.square.panels' is rejected for key [key removed]: "
            ),
            kept
        )
        assertTrue("[link removed]" in kept, kept)
        assertTrue(kept.length <= 300 && kept.none { it.isISOControl() }, kept)
        assertLayoutJobClean(app, client.getText("/api/jobs/${job.id}"), job)
        val answer = studioJson.parseToJsonElement(withContext(Dispatchers.IO) { Files.readString(answerFiles(app).single()) }) as JsonObject
        assertEquals(kept, answer.str("schemaRefusal"))
        assertEquals("jsonOnly", answer.str("schemaMode"))
        assertEquals(emptyList(), filesHolding(app, "generativelanguage.example"))
    }

    private fun transportFails(failure: Exception, sentence: String, folder: String, logged: String? = null) = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> throw failure }
        val app = layoutApp(dir, scripted, key = secret, folder = folder)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals(sentence, job.error)
        assertLayoutJobClean(app, client.getText("/api/jobs/${job.id}"), job)
        // The control: the log was being captured, and the kind of failure is what it holds.
        if (logged != null) assertTrue(logs.text.contains(logged), "the log holds: ${logs.text.take(300)}")
    }

    @Test
    fun `a failure of the provider's server that carries the key in its message is told by its status line only, and its message is logged nowhere`() =
        // The server of this test answers 500 where the transport used to throw: a failure that is not a failed reply
        // cannot be made from outside the client, so what it is told as is tested in GeminiCallTest.
        transportFails(
            IllegalStateException("x-goog-api-key: $secret sent to $link"),
            "Gemini returned HTTP 500",
            "workspace-c"
        )

    @Test
    fun `a direction that holds the key or a key's shape is refused before any job or layout is made, and the key is nowhere`() = testApplication {
        val scripted = ScriptedGemini { _, input, _ -> recordedFor(input, "good-split-window") }
        val app = layoutApp(dir, scripted, key = secret)
        application { studioModule(app) }
        for (direction in listOf("use $secret please", "like $shaped", secret)) {
            val refused = assertError(
                client.postJson("/api/campaigns/$GOLDEN/layouts/generate", "{\"count\":1,\"direction\":\"$direction\"}"), HttpStatusCode.BadRequest, "bad_request"
            )
            assertEquals("The \"direction\" holds something that looks like a secret key.", refused.str("message"), direction)
            assertClean(app, refused.toString(), logs.text)
        }
        assertEquals(0, scripted.calls.get(), "nothing was asked")
        assertEquals(emptyList(), app.layouts.ids())
        val (anyLayoutFile, anyJobFile) = withContext(Dispatchers.IO) {
            (Files.exists(app.workspace.root.resolve("layouts")) && Files.list(app.workspace.root.resolve("layouts")).use { it.findAny().isPresent }) to
                (Files.exists(app.workspace.root.resolve("jobs")) && Files.list(app.workspace.root.resolve("jobs")).use { it.findAny().isPresent })
        }
        assertFalse(anyLayoutFile, "no layout file and no answer file")
        assertFalse(anyJobFile, "no job file")
        // A direction that holds no key is taken.
        assertEquals(
            HttpStatusCode.Accepted,
            client.postJson(
                "/api/campaigns/$GOLDEN/layouts/generate",
                "{\"count\":1,\"direction\":\"warm light, one big word\"}"
            ).status
        )
        app.awaitJob(app.jobRunner.active(GOLDEN).single().id)
    }

    /**
     * A badge word that holds the configured key makes the request a 400 before any job or call (the server's rule), so
     * the key is in no prompt, answer file, event, job, layout or log.
     */
    @Test
    fun `a badge word that holds the key refuses the request before any job or call, and the key is in no answer, event, job, layout or log`() = testApplication {
        val scripted = ScriptedGemini { _, input, _ -> recordedFor(input, "good-split-window") }
        val app = layoutApp(dir, scripted, key = secret)
        val c = app.campaigns.require(GOLDEN)
        app.campaigns.write(c.copy(copy = c.copy.mapValues { it.value.copy(badge = listOf("NEW $secret")) }))
        application { studioModule(app) }
        // A brief that holds the configured key, a badge word among it, is not sent at all (the server's rule: nothing
        // goes to the model, and no job is made), so no prompt, answer file, event, job or layout can hold the key.
        val refused = assertError(
            client.postJson("/api/campaigns/$GOLDEN/layouts/generate", "{\"count\":1}"),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertEquals(
            "The brief holds the provider key, so nothing can be sent to the model. Remove it from the brief.",
            refused.str("message")
        )
        assertEquals(0, scripted.calls.get(), "nothing was sent to the model")
        assertEquals(emptyList(), app.layouts.ids())
        assertEquals(emptyList(), app.jobs.forCampaign(GOLDEN).map { it.id }, "no job was made")
        assertFalse(refused.toString().contains(secret))
        assertFalse(logs.text.contains(secret))
        // The campaign's own file holds what the person typed; no answer file, job file or layout does.
        assertEquals(emptyList(), filesHolding(app, secret).filter { !it.startsWith("campaigns") })
    }

    @Test
    fun `a long hyphenated phrase with no digit is a direction, and the configured key in a direction is still refused with nothing made`() = testApplication {
        val scripted = ScriptedGemini { _, input, _ -> recordedFor(input, "good-split-window") }
        val app = layoutApp(dir, scripted, key = secret)
        application { studioModule(app) }
        val phrase = "a-picture-led-edge-to-edge-composition-with-a-calm-panel-and-a-quiet-corner"
        assertTrue(phrase.none { it.isDigit() })
        assertEquals(
            HttpStatusCode.Accepted,
            client.postJson("/api/campaigns/$GOLDEN/layouts/generate", "{\"count\":1,\"direction\":\"$phrase\"}").status
        )
        val job = app.awaitJob(app.jobRunner.active(GOLDEN).single().id)
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertTrue(scripted.inputs.single().contains(phrase), "the phrase is sent as written")

        // The control: a run of 32 characters with a letter and a digit, and the configured key, are refused, and
        // nothing is made for them.
        val before = scripted.calls.get()
        val layoutsBefore = app.layouts.ids()
        val jobsBefore = app.jobs.forCampaign(GOLDEN).map { it.id }
        for (direction in listOf("use $secret please", "ab12-" + "c".repeat(30), secret)) {
            val refused = assertError(
                client.postJson("/api/campaigns/$GOLDEN/layouts/generate", "{\"count\":1,\"direction\":\"$direction\"}"), HttpStatusCode.BadRequest, "bad_request"
            )
            assertEquals("The \"direction\" holds something that looks like a secret key.", refused.str("message"), direction)
            assertClean(app, refused.toString(), logs.text)
        }
        assertEquals(before, scripted.calls.get(), "nothing more was asked")
        assertEquals(layoutsBefore, app.layouts.ids())
        assertEquals(jobsBefore, app.jobs.forCampaign(GOLDEN).map { it.id }, "no job was made for a refused direction")
    }

    @Test
    fun `a key that a job event, a job failure or an error answer holds is removed where the job is stored and the answer is sent, by whoever wrote it`() = testApplication {
        val app = seededApp(dir, mapOf("GEMINI_API_KEY" to secret))
        application {
            studioModule(app)
            routing { routeGet("/sink-error") { throw invalid("The provider said $secret was refused.", listOf("problem: $secret", "a second problem")) } }
        }
        val digest = "0123456789abcdef".repeat(4)
        // Nothing here was cleaned by its writer: the sinks alone have to remove the key, and must leave an id and a
        // digest as they are.
        val job = app.jobRunner.submit(JobKind.PRODUCE, GOLDEN, buildJsonObject { put("test", true) }) { ctx ->
            ctx.emit(
                "warning", "The provider answered: key $secret was refused.", "ask",
                buildJsonObject { put("echo", "x-goog-api-key: $secret"); put("layoutId", "made-abcd1234"); put("digest", digest) }
            )
            throw JobFailure("Gemini returned HTTP 400: $secret")
        }
        val done = app.awaitJob(job.id)
        assertEquals(JobStatus.FAILED, done.status)
        val file = withContext(Dispatchers.IO) { Files.readString(app.workspace.root.resolve("jobs/${job.id}.json")) }
        val shown = client.getText("/api/jobs/${job.id}")
        val replay = client.getText("/api/jobs/${job.id}/events")
        for ((where, text) in listOf("the job file" to file, "the job as shown" to shown, "the replay of its events" to replay)) {
            assertFalse(text.contains(secret), where)
            assertFalse(text.contains("ledger-Q7x9"), "$where holds a piece of the key")
            assertTrue(text.contains("[key removed]"), "$where says that something was removed")
            assertTrue(
                text.contains("made-abcd1234") && text.contains(digest),
                "$where leaves an id and a digest as they are"
            )
        }
        assertEquals("Gemini returned HTTP 400: [key removed]", done.error)

        val answer = client.get("/sink-error")
        assertEquals(HttpStatusCode.UnprocessableEntity, answer.status)
        val body = answer.bodyAsText()
        assertFalse(body.contains(secret) || body.contains("ledger-Q7x9"), body)
        assertEquals(
            "The provider said [key removed] was refused.",
            body.obj().getValue("error").jsonObject.str("message")
        )
        assertTrue(body.contains("problem: [key removed]") && body.contains("a second problem"), body)
        assertEquals(emptyList(), filesHolding(app, secret))
    }

    @Test
    fun `a direction with the word bearer before a long word, or a word that begins sk-, and no digit, is a direction, and one with a digit is refused with nothing made`() = testApplication {
        val scripted = ScriptedGemini { _, input, _ -> recordedFor(input, "good-split-window") }
        val app = layoutApp(dir, scripted, key = secret)
        application { studioModule(app) }
        for (direction in listOf("a standard bearer carrying the brand colors", "sk-etchy hand drawn lines")) {
            val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1,\"direction\":\"$direction\"}"))
            assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
            assertTrue(scripted.inputs.last().contains(direction), "the direction is sent as written: $direction")
        }
        val calls = scripted.calls.get()
        val jobs = app.jobs.forCampaign(GOLDEN).map { it.id }
        for (direction in listOf("use Bearer abcdEFGH12345678 please", "sk-ab12 is mine")) {
            val refused = assertError(
                client.postJson("/api/campaigns/$GOLDEN/layouts/generate", "{\"count\":1,\"direction\":\"$direction\"}"), HttpStatusCode.BadRequest, "bad_request"
            )
            assertEquals("The \"direction\" holds something that looks like a secret key.", refused.str("message"), direction)
        }
        assertEquals(calls, scripted.calls.get(), "nothing more was asked")
        assertEquals(jobs, app.jobs.forCampaign(GOLDEN).map { it.id }, "no job was made for a refused direction")
    }

    @Test
    fun `a network error that carries the key and a link in its message is told as no reply`() =
        transportFails(
            IOException("connection to $link with $shaped failed"),
            "Gemini did not reply",
            "workspace-d"
        )

    @Test
    fun `a key shaped like a provider's, in an answer, in a plan name or in an error, is removed whether it is configured or not`() = testApplication {
        val scripted = ScriptedGemini { call, _, _ -> if (call == 1) okRecorded("not-json-echoes-key", shaped) else HttpReply(403, "{\"error\":{\"message\":\"key $shaped is not allowed, see $link\"}}") }
        val app = layoutApp(dir, scripted, key = secret)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":2}"))
        assertLayoutJobClean(app, client.getText("/api/jobs/${job.id}"), job)
        val refused = client.postJson(
            "/api/campaigns/$GOLDEN/layouts",
            "{\"plan\":" + recordedText("name-is-the-key", shaped) + "}"
        )
        assertEquals(HttpStatusCode.UnprocessableEntity, refused.status)
        assertClean(app, refused.bodyAsText())
    }

    @Test
    fun `a revision whose direction holds a key is refused with nothing made, and one whose answer repeats the key leaves it in no event, job, answer file, layout or log`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> okRecorded("not-json-echoes-key", secret) }
        val app = layoutApp(dir, scripted, key = secret)
        application { studioModule(app) }
        val imported = client.postJson(
            "/api/campaigns/$GOLDEN/layouts",
            "{\"plan\":" + recordedText("good-split-window") + "}"
        )
        val sourceId = imported.bodyAsText().obj().str("id")
        val jobsBefore = app.jobs.forCampaign(GOLDEN).map { it.id }
        for (direction in listOf("use $secret please", "like $shaped", secret)) {
            val refused = assertError(
                client.postJson("/api/campaigns/$GOLDEN/layouts/generate", "{\"fromLayoutId\":\"$sourceId\",\"direction\":\"$direction\"}"), HttpStatusCode.BadRequest, "bad_request"
            )
            assertEquals("The \"direction\" holds something that looks like a secret key.", refused.str("message"), direction)
            assertClean(app, refused.toString(), logs.text)
        }
        assertEquals(0, scripted.calls.get(), "nothing was asked")
        assertEquals(jobsBefore, app.jobs.forCampaign(GOLDEN).map { it.id }, "no job was made for a refused direction")
        assertEquals(emptyList(), answerFiles(app))

        // An answer that repeats the key: the source plan was in the request, and nothing of the key reaches what is
        // kept.
        val job = app.awaitJob(
            client.startLayouts(GOLDEN, "{\"fromLayoutId\":\"$sourceId\",\"direction\":\"a calmer panel\"}")
        )
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("No layout passed the checks.", job.error)
        assertEquals(1, scripted.calls.get(), "an answer that repeats a key is not sent back in a repair")
        assertLayoutJobClean(app, client.getText("/api/jobs/${job.id}"), job)
        assertEquals(listOf(sourceId), app.layouts.ids())
        val answer = withContext(Dispatchers.IO) { Files.readString(answerFiles(app).single()) }
        assertTrue(answer.contains("THE LAYOUT TO REVISE"), "the answer file holds the request, with the source plan")
        assertTrue(answer.contains("[key removed]"), answer)
        assertFalse(answer.contains(secret))
        assertFalse(client.getText("/api/layouts").contains(secret))
    }

    // The design stage of a production: the same removal of keys, and nothing is sent when the brief holds one.

    private fun assertDesignJobClean(app: StudioApp, shown: String, view: String, job: Job, scripted: ScriptedGemini) {
        assertClean(
            app,
            shown,
            view,
            job.error.orEmpty(),
            job.events.joinToString("\n") { it.message + " " + it.data },
            job.result.toString(),
            logs.text
        )
        assertTrue(scripted.bodies.none { secret in it }, "the key is not in what is sent")
    }

    @Test
    fun `a stage whose answers repeat the key falls back, and the key is in no event, result, answer file, design, campaign file or log`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> okRecorded("not-json-echoes-key", secret) }
        val app = designApp(dir, scripted, key = secret, folder = "stage-a")
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(3, scripted.calls.get(), "an answer that repeats a key is not sent back in a repair")
        assertEquals("nonePassed", job.designBlock().str("reason"))
        assertDesignJobClean(
            app,
            client.getText("/api/jobs/${job.id}"),
            client.getText("/api/campaigns/$GOLDEN/design"),
            job,
            scripted
        )
        assertTrue(answerFiles(app).isNotEmpty() && withContext(Dispatchers.IO) { answerFiles(app).all { !Files.readString(it).contains(secret) } })
        assertEquals(emptyList(), app.layouts.ids())
    }

    @Test
    fun `a stage whose calls fail with the key and a link in the provider's error falls back with the sentence, and neither is kept anywhere`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> HttpReply(400, recordedAnswer("http-400-key-refused", secret)) }
        val app = designApp(dir, scripted, key = secret, folder = "stage-b")
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val block = job.designBlock()
        assertEquals("callsFailed", block.str("reason"))
        assertTrue(block.str("message").startsWith("The model could not be asked: Gemini returned HTTP 400: The key [key removed] was refused. See [link removed]. The creatives use "), block.str("message"))
        assertDesignJobClean(app, client.getText("/api/jobs/${job.id}"), client.getText("/api/campaigns/$GOLDEN/design"), job, scripted)
        assertTrue(job.events("warning").any { it.stage == "design" && it.message == block.str("message") })
    }

    @Test
    fun `a brief that holds the configured key sends nothing to the model, and the production falls back while layouts cannot be asked for`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> okRecorded("good-split-window") }
        val built = AtomicInteger()
        val app = designApp(dir, scripted, key = secret, folder = "stage-c", built = built)
        application { studioModule(app) }
        app.asAi(GOLDEN)
        val c = app.campaigns.require(GOLDEN)
        app.campaigns.write(c.copy(brief = c.brief.copy(message = "Make mornings golden with $secret")))
        val job = app.awaitJob(client.startedProduction(GOLDEN))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(0, scripted.calls.get(), "nothing was sent")
        val block = job.designBlock()
        assertEquals("keyInBrief", block.str("reason"))
        assertTrue(block.str("message").startsWith("Nothing was sent to the model because the brief holds the provider key. Remove it from the brief. The creatives use "), block.str("message"))
        assertEquals(emptyList(), job.events("providerCall"))
        assertEquals(emptyList(), app.layouts.ids())
        val refused = assertError(
            client.postJson("/api/campaigns/$GOLDEN/layouts/generate", "{}"),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertEquals(
            "The brief holds the provider key, so nothing can be sent to the model. Remove it from the brief.",
            refused.str("message")
        )
        assertEquals(0, scripted.calls.get())
        assertEquals(listOf(job.id), app.jobs.forCampaign(GOLDEN).map { it.id }, "no layouts job was made")
        // The key is the person's own text in the campaign they wrote: it is in no job, answer file or layout.
        val holding = filesHolding(app, secret)
        assertTrue(holding.all { it.startsWith("campaigns") || it.startsWith("runs") }, holding.toString())
        assertFalse(job.events.joinToString("\n") { it.message + " " + it.data }.contains(secret))
        assertFalse(client.getText("/api/campaigns/$GOLDEN/design").contains(secret))
    }

    @Test
    fun `a design direction that holds a key is refused on create and on save with nothing stored, and one found in the file makes a production a bad request that queues nothing`() = testApplication {
        val scripted = ScriptedGemini { _, _, _ -> okRecorded("good-split-window") }
        val built = AtomicInteger()
        val app = designApp(dir, scripted, key = secret, folder = "stage-d", built = built)
        application { studioModule(app) }
        for (direction in listOf("use $secret please", "like $shaped")) {
            val body = "{\"id\":\"keyed-direction\",\"name\":\"Keyed\",\"brandId\":\"larkwell\",\"designMode\":\"ai\",\"designDirection\":\"$direction\"," +
                "\"brief\":{\"market\":{\"region\":\"Mexico\",\"locale\":\"es-MX\"},\"audience\":\"Adults\",\"message\":\"Test\",\"translations\":{\"es-MX\":\"Prueba\"},\"products\":[{\"id\":\"alpha\",\"name\":\"Alpha\",\"description\":\"First\"}]}}"
            val refused = assertError(client.postJson("/api/campaigns", body), HttpStatusCode.BadRequest, "bad_request")
            assertEquals(
                "The design direction holds something that looks like a secret key.",
                refused.str("message"),
                direction
            )
            assertClean(app, refused.toString(), logs.text)
        }
        assertFalse(app.campaigns.exists("keyed-direction"))
        val current = client.getText("/api/campaigns/$GOLDEN").obj().getValue("campaign").jsonObject
        val saved = client.putJson(
            "/api/campaigns/$GOLDEN",
            buildJsonObject { put("baseRevision", current.getValue("revision")); put("campaign", JsonObject(current + ("designDirection" to JsonPrimitive("say $secret")))) }.toString()
        )
        assertEquals("The design direction holds something that looks like a secret key.", assertError(saved, HttpStatusCode.BadRequest, "bad_request").str("message"))
        assertEquals(null, app.campaigns.require(GOLDEN).designDirection)
        assertClean(app, logs.text)

        // A direction written to the file before the key was configured: a production that would ask refuses it, and
        // nothing is queued or built.
        app.asAi(GOLDEN, "say $secret")
        val stored = assertError(client.startProduction(GOLDEN), HttpStatusCode.BadRequest, "bad_request")
        assertEquals("The design direction of this campaign holds something that looks like a secret key. Change it in the brief.", stored.str("message"))
        assertEquals(emptyList(), app.jobs.forCampaign(GOLDEN))
        assertEquals(0, scripted.calls.get())
        assertEquals(0, built.get())
        assertFalse(stored.toString().contains(secret))
        // A campaign that uses a standard design never sends its direction, so it is produced as ever.
        val c = app.campaigns.require(GOLDEN)
        app.campaigns.write(c.copy(designMode = DesignMode.STANDARD))
        assertEquals(HttpStatusCode.Accepted, client.startProduction(GOLDEN).status)
        app.awaitJob(app.jobRunner.active(GOLDEN).single().id)
        assertEquals(0, built.get())
    }

    // A key that reaches a request or a file by a path the raw text of an answer does not show.

    @Test
    fun `a stored design whose idea holds the key is not sent in a revision, which is refused with nothing made, and the key is in no new event, file or log`() = testApplication {
        // The design was stored while the key was not configured: its idea holds the value that the studio now has as
        // its key.
        val before = layoutApp(dir, ScriptedGemini { _, _, _ -> error("no provider is called here") }, key = null)
        val storedId = run {
            val idea = JsonPrimitive("A picture window on one side and $secret on the panel with the words.")
            val id = before.layoutLibrary
                .import(GOLDEN, ImportLayoutRequest(JsonObject(recordedPlan("good-split-window") + ("idea" to idea))))
                .id
            before.layoutLibrary.accept(id)
            id
        }
        val scripted = ScriptedGemini { _, _, _ -> okRecorded("good-split-window") }
        val app = layoutApp(dir, scripted, key = secret)
        application { studioModule(app) }
        val found = assertIs<LayoutLookup.Found>(
            app.layouts.lookup(storedId),
            "the stored design is readable and accepted"
        )
        assertTrue(secret in found.layout.plan.toString(), "the stored plan holds the key")
        val jobsBefore = app.jobs.forCampaign(GOLDEN).map { it.id }
        val refused = assertError(
            client.postJson(
                "/api/campaigns/$GOLDEN/layouts/generate",
                "{\"fromLayoutId\":\"$storedId\",\"direction\":\"a calmer panel\"}"
            ),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertEquals(BRIEF_HOLDS_KEY_SENTENCE, refused.str("message"))
        assertEquals(0, scripted.calls.get(), "nothing was sent")
        assertEquals(jobsBefore, app.jobs.forCampaign(GOLDEN).map { it.id }, "no job was made")
        assertEquals(emptyList(), answerFiles(app))
        assertEquals(
            listOf("layouts/$storedId.json"),
            filesHolding(app, secret).map { it.replace('\\', '/') },
            "only the stored design itself holds the key"
        )
        assertFalse(refused.toString().contains(secret))
        assertFalse(logs.text.contains(secret))
    }

    /** [text] as JSON writes a character by its code: every character as a backslash, u and four hexadecimal digits. */
    private fun unicodeEscaped(text: String, upper: Boolean = false): String =
        text.map { "\\u%04x".format(it.code) }.joinToString("").let { if (upper) it.uppercase().replace("\\U", "\\u") else it }

    @Test
    fun `an answer whose idea holds the key written with unicode escapes is refused at the gate with the key sentence, is not stored or sent back, and the key is nowhere`() = testApplication {
        val escaped = unicodeEscaped(secret)
        val answer = Regex("\"idea\":\"[^\"]*\"").replace(recordedText("good-split-window")) { "\"idea\":\"A picture window and $escaped on the panel.\"" }
        assertFalse(secret in answer, "the answer as written does not hold the key")
        assertTrue(escaped in answer)
        val sentence = "The text holds something that looks like a secret key, so it was not read."
        // Without the configured key the same text is a plan: only the key makes the gate refuse it.
        assertIs<PlanOk<*>>(gateLayout(answer, "layout-unescaped-control", emptyList()))
        assertEquals(
            listOf(sentence),
            assertIs<PlanRefused>(gateLayout(answer, "layout-escaped", listOf(secret))).problems
        )
        val scripted = ScriptedGemini { _, _, _ -> modelReply(answer) }
        val app = layoutApp(dir, scripted, key = secret)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("No layout passed the checks.", job.error)
        assertEquals(1, scripted.calls.get(), "an answer that repeats a key is not sent back in a repair")
        assertEquals(listOf(sentence), job.events("layoutRefused").single().problems())
        assertEquals(emptyList(), app.layouts.ids(), "no design is stored")
        assertLayoutJobClean(app, client.getText("/api/jobs/${job.id}"), job)
        val file = withContext(Dispatchers.IO) { Files.readString(answerFiles(app).single()) }
        assertTrue(file.contains("[key removed]"), "the answer file says that something was removed")
        val shown = listOf(
            client.getText("/api/jobs/${job.id}"),
            client.getText("/api/layouts"),
            job.events.joinToString("\n") { it.message + " " + it.data },
            job.result.toString(),
            logs.text
        )
        // An answer file is JSON, so its text writes a backslash twice: the check reads the "answer" field of each
        // file, as it stands.
        assertNoEscapedKey(answerFields(app), "an answer file")
        for (leak in listOf(escaped, unicodeEscaped(secret, upper = true))) {
            for (text in shown) assertFalse(text.contains(leak, ignoreCase = true))
        }
    }

    /** The answer of the test above, with the key in its idea written with unicode escapes. */
    private fun escapedIdeaAnswer(): String =
        Regex("\"idea\":\"[^\"]*\"").replace(recordedText("good-split-window")) { "\"idea\":\"A picture window and ${unicodeEscaped(secret)} on the panel.\"" }

    /** The "answer" field of each answer file of the workspace, as the file reads. */
    private fun answerFields(app: StudioApp): List<String> =
        answerFiles(app).map { studioJson
            .parseToJsonElement(Files.readString(it))
            .jsonObject
            .getValue("answer")
            .jsonPrimitive.content }

    /**
     * No text of [texts] holds the key, or the key written with unicode escapes in lower or upper hexadecimal digits,
     * in any case.
     */
    private fun assertNoEscapedKey(texts: List<String>, where: String) {
        for (leak in listOf(secret, unicodeEscaped(secret), unicodeEscaped(secret, upper = true))) {
            for (text in texts) assertFalse(
                text.contains(leak, ignoreCase = true),
                "$where holds $leak: ${text.take(300)}"
            )
        }
    }

    @Test
    fun `an answer with the key in unicode escapes that the strict reader refuses for an unexpected key is not sent back, and its answer file holds the key removed`() = testApplication {
        val escaped = escapedIdeaAnswer()
        val answer = escaped.substring(0, escaped.lastIndexOf('}')) + ",\"extra\":1" + escaped.substring(escaped.lastIndexOf('}'))
        assertFalse(secret in answer, "the answer as written does not hold the key")
        assertFalse(decodePlan(answer) is PlanOk<*>, "the strict reader refuses the answer")
        val scripted = ScriptedGemini { _, _, _ -> modelReply(answer) }
        val app = layoutApp(dir, scripted, key = secret)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals(1, scripted.calls.get(), "an answer that repeats a key is not sent back in a repair")
        assertEquals("true", job.events("layoutRefused").last().data!!.getValue("final").jsonPrimitive.content)
        assertEquals(emptyList(), app.layouts.ids(), "no design is stored")
        val fields = answerFields(app)
        assertEquals(1, fields.size, "one answer file")
        assertTrue(fields.single().contains("[key removed]"), "the answer file says that something was removed")
        assertNoEscapedKey(fields, "an answer file")
        assertNoEscapedKey(scripted.inputs, "a request")
    }

    @Test
    fun `a cut-off answer with the key in unicode escapes is asked again with the key removed from what is sent back and from its answer file`() = testApplication {
        val whole = escapedIdeaAnswer()
        // What a cut-off leaves: the text stops before the plan is closed, so it is not a plan and only its escapes can
        // show the key.
        val answer = whole.substring(0, whole.lastIndexOf('}'))
        assertTrue(secret !in answer && decodePlan(answer) !is PlanOk<*>, "the cut-off text is no plan and does not hold the key as written")
        val scripted = ScriptedGemini { call, _, _ -> if (call == 1) modelReply(answer, status = "incomplete") else okRecorded("good-split-window") }
        val app = layoutApp(dir, scripted, key = secret)
        application { studioModule(app) }
        val job = app.awaitJob(client.startLayouts(GOLDEN, "{\"count\":1}"))
        assertTrue(scripted.calls.get() >= 2, "a cut-off answer is still asked again: ${job.status} ${job.error}")
        assertNoEscapedKey(scripted.inputs, "a request")
        assertNoEscapedKey(answerFields(app), "an answer file")
    }

    @Test
    fun `a session that saves, checks, replaces and removes keys leaves no piece of either key in any answer, job, file of the workspace or log line`() = testApplication {
        val echo = "https://example.invalid/key?key="
        val studio = keyedStudio(
            dir, renderer = true,
            probe = { key, value -> probeOf(key, HttpReply(401, """{"error": {"message": "Incorrect API key provided: $value. See $echo$value", "code": "invalid_api_key"}}""")) },
            generator = { name, key -> FakeGenerator(id = name.flag, failure = { ImageGenerationException("Gemini returned HTTP 400: the key $key was refused, see $echo$key, and the first was $KEY_ONE") }) }
        )
        val app = studio.app
        seedIfNeeded(app)
        application { studioModule(app) }
        val answers = mutableListOf<String>()
        suspend fun note(response: HttpResponse) = response.bodyAsText().also { answers += it }
        val request = "{\"productId\":\"hot-cake-mix\",\"shape\":\"1:1\",\"count\":2,\"provider\":\"gemini\"}"
        suspend fun generate(): Job {
            val started = client.postJson("/api/campaigns/$GOLDEN/generations", request)
            val text = note(started)
            assertEquals(HttpStatusCode.Accepted, started.status, text)
            val job = app.awaitJob(text.obj().str("jobId"))
            answers += client.getText("/api/jobs/${job.id}")
            answers += job.events.joinToString("\n") { it.message + " " + it.data } + " " + job.error + " " + job.result + " " + job.request
            assertEquals(JobStatus.FAILED, job.status)
            return job
        }
        note(client.putJson("/api/settings/keys/gemini", "{\"key\":\"$KEY_ONE\"}"))
        note(client.postJson("/api/settings/keys/gemini/check", "{}"))
        generate()
        note(client.putJson("/api/settings/keys/gemini", "{\"key\":\"$KEY_TWO\"}"))
        note(client.postJson("/api/settings/keys/gemini/check", "{}"))
        generate()
        note(client.get("/api/settings/keys"))
        note(client.delete("/api/settings/keys/gemini"))
        note(client.get("/api/providers"))
        for (text in answers) assertNoPiece(text, "an answer or a job", KEY_ONE, KEY_TWO)
        assertTrue(answers.any { it.contains("[key removed]") }, "what was removed is marked")
        for (file in withContext(Dispatchers.IO) { Files.walk(app.workspace.root).use { s -> s.filter { Files.isRegularFile(it) }.toList() } }) {
            assertNoPiece(
                String(withContext(Dispatchers.IO) { Files.readAllBytes(file) }, Charsets.ISO_8859_1),
                "the workspace file ${app.workspace.root.relativize(file)}",
                KEY_ONE,
                KEY_TWO
            )
        }
        assertNoPiece(logs.text, "the log", KEY_ONE, KEY_TWO)
        assertFalse(studio.settingsFile.startsWith(app.workspace.root), "the settings file is outside the workspace")
        assertNoPiece(
            String(withContext(Dispatchers.IO) { Files.readAllBytes(studio.settingsFile) }, Charsets.ISO_8859_1),
            "the settings file once the keys are removed",
            KEY_ONE,
            KEY_TWO
        )
    }
}
