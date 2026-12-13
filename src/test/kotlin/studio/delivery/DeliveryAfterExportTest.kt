package io.github.clacy44.creative.studio.delivery

import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.StudioTestApplication
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.approvalOf
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.examplesFolder
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.keys.CapturedLogs
import io.github.clacy44.creative.studio.keys.KeyFile
import io.github.clacy44.creative.studio.keys.KeyStore
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.workspace.seed.seedIfNeeded
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

private const val BUSY_SENTENCE = "The studio already has 8 jobs queued or running. Wait for one to finish, or cancel one."

/** The delivery that follows an export, with the real exporter over the seeded workspace. */
@Tag("slow")
class DeliveryAfterExportTest {
    @TempDir
    lateinit var dir: Path

    private val stubs = Stubs()

    private val logs = CapturedLogs()

    @AfterTest
    fun closeAll() {
        logs.detach()
        stubs.close()
    }

    private val en = "hot-cake-mix/social-square/en"

    private fun openStudio(): StudioApp {
        val store = KeyStore(KeyFile(dir.resolve("settings").resolve(".env")), emptyMap(), null)
        val config = StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, examplesFolder)
        val app = StudioApp(config, store.start, keyStore = store, webhookCall = WebhookCall(wait = {}))

        return app.also { runBlocking { seedIfNeeded(it) } }
    }

    private fun StudioApp.approve(key: String) = reviews.approve(GOLDEN, approvalOf(GOLDEN, DocKey.parse(key)!!))

    private suspend fun StudioTestApplication.exportOf(app: StudioApp, key: String): Job {
        val started = client.postJson("/api/campaigns/$GOLDEN/exports", """{"selection":"keys","keys":["$key"],"format":"jpeg"}""")
        assertEquals(HttpStatusCode.Accepted, started.status, started.bodyAsText())

        return app.awaitJob(started.bodyAsText().obj().str("jobId"))
    }

    private fun Job.exportId(): String = result!!.getValue("exportId").jsonPrimitive.content

    private fun StudioApp.deliveryJobs(): List<Job> = jobs.all().filter { it.kind == JobKind.DELIVER }

    @Test
    fun `after an export, while a webhook is set, its delivery is live before the export job ends, and with none nothing is queued`() = testApplication {
        val app = openStudio()
        application { studioModule(app) }
        client.build(GOLDEN, listOf(SQUARE_ES, en))
        app.approve(SQUARE_ES)

        val plain = exportOf(app, SQUARE_ES)
        assertEquals(JobStatus.SUCCEEDED, plain.status, plain.error)
        assertTrue(app.deliveryJobs().isEmpty(), "control: with no webhook no delivery job is queued")
        assertTrue(plain.events.none { it.type == "warning" }, "and nothing is said about it")

        val gate = CountDownLatch(1)
        val stub = stubs.of { request ->
            val summary = "export.finished" in request.body.take(60)

            if (!summary)
                gate.await(20, TimeUnit.SECONDS)

            HttpReply(200, if (summary) """{"ok":true}""" else """{"driveFileId":"drive-1"}""")
        }
        app.useWebhook(stub)

        val export = exportOf(app, SQUARE_ES)

        assertEquals(JobStatus.SUCCEEDED, export.status, export.error)
        val view = client.get("/api/campaigns/$GOLDEN/exports/${export.exportId()}/delivery").bodyAsText().obj()
        val jobId = view.str("jobId")
        assertEquals(JobKind.DELIVER, app.jobRunner.find(jobId)?.kind, "the view read as the export ends already has its delivery job")
        assertTrue(export.events.none { it.type == "warning" })

        gate.countDown()
        val delivery = app.awaitJob(jobId)
        assertEquals(JobStatus.SUCCEEDED, delivery.status, delivery.error)
        assertEquals(2, stub.received.size, "the creative and the summary")
        val body = studioJson.parseToJsonElement(stub.received[0].body).jsonObject
        assertEquals("creative.exported", body.str("event"))
        assertEquals(SQUARE_ES, body.str("key"))
        assertEquals("export.finished", studioJson.parseToJsonElement(stub.received[1].body).jsonObject.str("event"))

        val before = app.deliveryJobs().size
        val none = exportOf(app, en)
        assertEquals(JobStatus.SUCCEEDED, none.status, none.error)
        assertEquals(before, app.deliveryJobs().size, "an export with nothing approved queues no delivery")
        assertTrue(none.events.none { it.type == "warning" }, "and says nothing")
    }

    @Test
    fun `a studio started with a webhook set, with earlier exports and approved creatives, sends nothing until a person exports or chooses Deliver`() {
        val stub = stubs.receiving()
        testApplication {
            val app = openStudio()
            application { studioModule(app) }
            client.build(GOLDEN, listOf(SQUARE_ES, en))
            app.approve(SQUARE_ES)
            assertEquals(JobStatus.SUCCEEDED, exportOf(app, SQUARE_ES).status)
            app.useWebhook(stub)
        }

        testApplication {
            val app = openStudio()
            application { studioModule(app) }
            assertNotNull(app.webhookSettings.current(), "the webhook was read from the file at start")

            app.approve(en)
            app.approve(SQUARE_ES)
            delay(1500.milliseconds)

            assertEquals(0, stub.received.size, "nothing was sent")
            assertTrue(app.deliveryJobs().isEmpty())
            val test = client.post("/api/settings/delivery/test").bodyAsText().obj()
            assertEquals("delivered", test.str("outcome"))
            assertEquals(1, stub.received.size, "control: Send a test reaches the stub, so it was listening")
        }
    }

    @Test
    fun `the hook is called once, after the export's record exists, with the ids of the export`() = testApplication {
        val app = openStudio()
        application { studioModule(app) }
        client.build(GOLDEN, listOf(SQUARE_ES))
        val calls = CopyOnWriteArrayList<Triple<String, String, Boolean>>()
        app.hooks.exportFinished = { campaignId, exportId -> calls += Triple(campaignId, exportId, app.exports.get(campaignId, exportId) != null) }

        val export = exportOf(app, SQUARE_ES)

        assertEquals(listOf(Triple(GOLDEN, export.exportId(), true)), calls.toList())
    }

    @Test
    fun `a refusal of the delivery is a warning of the export job, an unexpected failure is told with a fixed sentence and logged by its class name, and the export is whole`() = testApplication {
        val app = openStudio()
        application { studioModule(app) }
        client.build(GOLDEN, listOf(SQUARE_ES))
        app.hooks.exportFinished = { _, _ -> throw ApiException(HttpStatusCode.TooManyRequests, "busy", BUSY_SENTENCE) }

        val refused = exportOf(app, SQUARE_ES)

        assertEquals(JobStatus.SUCCEEDED, refused.status, refused.error)
        assertEquals(setOf("exportId"), refused.result!!.keys, "the result does not change")
        assertEquals(
            listOf("The delivery was not started: $BUSY_SENTENCE Choose Deliver on this export."),
            refused.events.filter { it.type == "warning" }.map { it.message }
        )
        assertNotNull(app.exports.get(GOLDEN, refused.exportId()), "the export is listed and whole")
        assertTrue(Files.isRegularFile(app.workspace.exportDir(GOLDEN, refused.exportId()).resolve("export.json")))

        app.hooks.exportFinished = { _, _ -> throw IllegalStateException("a message with SECRETMSG-77 in it") }
        val broken = exportOf(app, SQUARE_ES)

        assertEquals(JobStatus.SUCCEEDED, broken.status, broken.error)
        assertEquals(
            listOf("The delivery was not started: The delivery hit a problem on the server. Choose Deliver on this export."),
            broken.events.filter { it.type == "warning" }.map { it.message }
        )
        assertNotNull(app.exports.get(GOLDEN, broken.exportId()))
        assertTrue(logs.text.contains("IllegalStateException"), "control: the class name is logged")
        assertTrue("SECRETMSG-77" !in logs.text, "the message is not")
    }

    @Test
    fun `an export that is cancelled calls no hook and leaves no folder, as before`() = testApplication {
        val app = openStudio()
        application { studioModule(app) }
        client.build(GOLDEN, listOf(SQUARE_ES))
        val calls = AtomicInteger()
        app.hooks.exportFinished = { _, _ -> calls.incrementAndGet() }
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        app.exporter.beforeDrawing = {
            entered.countDown()
            release.await(20, TimeUnit.SECONDS)
        }

        val started = client.postJson("/api/campaigns/$GOLDEN/exports", """{"selection":"keys","keys":["$SQUARE_ES"],"format":"jpeg"}""")
        val jobId = started.bodyAsText().obj().str("jobId")
        assertTrue(withContext(Dispatchers.IO) { entered.await(20, TimeUnit.SECONDS) })
        app.jobRunner.cancel(jobId)
        release.countDown()
        val job = app.awaitJob(jobId)

        assertEquals(JobStatus.CANCELLED, job.status)
        assertEquals(0, calls.get(), "the hook was not called")
        assertTrue(app.exports.list(GOLDEN).isEmpty(), "no export was kept")
        assertNull(job.result)
    }
}
