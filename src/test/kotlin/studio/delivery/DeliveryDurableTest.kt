package io.github.clacy44.creative.studio.delivery

import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.delivery.model.DeliveryRecord
import io.github.clacy44.creative.studio.delivery.model.DeliveryState
import io.github.clacy44.creative.studio.delivery.model.Sent
import io.github.clacy44.creative.studio.delivery.model.SentState
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.keys.keyedStudio
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.workspace.Workspace
import io.github.clacy44.creative.studio.workspace.replaceFile
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.io.TempDir

private const val LEDGER_SENTENCE =
    "The record of the delivery could not be saved, so the delivery stopped rather than risk sending twice."

private const val SECOND_EXPORT = "exp_000000000002"

class DeliveryDurableTest {
    @TempDir
    lateinit var dir: Path

    private val stubs = Stubs()

    @AfterTest
    fun closeAll() = stubs.close()

    private val url = "/api/campaigns/$FIXTURE_CAMPAIGN/exports/$FIXTURE_EXPORT/delivery"

    private fun call() = WebhookCall(wait = {})

    private fun keyOf(stub: WebhookStub, position: Int): String =
        studioJson.parseToJsonElement(stub.received[position].body).jsonObject.str("key")

    private fun eventOf(stub: WebhookStub, position: Int): String =
        studioJson.parseToJsonElement(stub.received[position].body).jsonObject.str("event")

    @Test
    fun `a studio opened again on the same workspace sends nothing that has a receipt, and a ledger deleted sends everything again`() = runBlocking {
        val stub = stubs.receiving()
        val first = keyedStudio(dir, webhookCall = call()).app
        first.makeFixtureExport(FixtureCreative("one"), FixtureCreative("two"))
        first.useWebhook(stub)
        first.awaitJob(first.delivery.start(FIXTURE_CAMPAIGN, FIXTURE_EXPORT).id)
        assertEquals(3, stub.received.size, "two creatives and the summary")

        val second = keyedStudio(dir, webhookCall = call()).app

        assertEquals(first.webhookSettings.current()?.host, second.webhookSettings.current()?.host, "the webhook is read from the file again")
        val refused = assertFailsWith<ApiException> { second.delivery.start(FIXTURE_CAMPAIGN, FIXTURE_EXPORT) }
        assertEquals("delivered_already", refused.code)
        assertEquals(3, stub.received.size, "no new request")
        assertEquals(setOf(DeliveryState.DELIVERED), second.delivery.view(FIXTURE_CAMPAIGN, FIXTURE_EXPORT).creatives.map { it.state }.toSet())

        Files.delete(second.workspace.exportDir(FIXTURE_CAMPAIGN, FIXTURE_EXPORT).resolve("delivery.json"))
        second.awaitJob(second.delivery.start(FIXTURE_CAMPAIGN, FIXTURE_EXPORT).id)
        assertEquals(6, stub.received.size, "control: with the ledger gone everything is sent again, so the ledger is what stopped it")
    }

    @Test
    fun `after a restart only what has no receipt is sent again, and an interrupted sending reads not confirmed`() = runBlocking {
        val healed = AtomicBoolean(false)
        val stub = stubs.of { request ->
            if (!healed.get() && fixtureKey("two") in request.body.take(200)) HttpReply(503, "no")
            else if ("export.finished" in request.body.take(60)) HttpReply(200, """{"ok":true}""")
            else HttpReply(200, """{"driveFileId":"drive-${request.body.length}"}""")
        }
        val first = keyedStudio(dir, webhookCall = call()).app
        first.makeFixtureExport(FixtureCreative("one"), FixtureCreative("two"))
        first.useWebhook(stub)

        val failed = first.awaitJob(first.delivery.start(FIXTURE_CAMPAIGN, FIXTURE_EXPORT).id)

        assertEquals(JobStatus.FAILED, failed.status)
        assertEquals("1 of 2 creatives was not delivered. Not delivered: the webhook answered HTTP 503 three times.", failed.error)
        assertEquals(4, stub.received.size, "one creative once, the other three times, and no summary")

        healed.set(true)
        val second = keyedStudio(dir, webhookCall = call()).app
        second.awaitJob(second.delivery.start(FIXTURE_CAMPAIGN, FIXTURE_EXPORT).id)

        assertEquals(6, stub.received.size, "after the restart exactly two more requests")
        assertEquals("creative.exported", eventOf(stub, 4))
        assertEquals(fixtureKey("two"), keyOf(stub, 4), "exactly the creative that had no receipt")
        assertEquals("export.finished", eventOf(stub, 5), "and the summary")

        second.makeFixtureExport(FixtureCreative("three"), id = SECOND_EXPORT)
        val interrupted = Sent(SentState.SENDING, "x", "2026-12-11T10:05:00Z")
        second.delivery.writeLedger(FIXTURE_CAMPAIGN, DeliveryRecord(SECOND_EXPORT, mapOf(fixtureKey("three") to interrupted)))

        val third = keyedStudio(dir, webhookCall = call()).app

        assertEquals(DeliveryState.NOT_CONFIRMED, third.delivery.view(FIXTURE_CAMPAIGN, SECOND_EXPORT).creatives.single().state)
    }

    /** A studio whose workspace fails every move onto delivery.json once [allowed] of them have succeeded. */
    private fun failingStudio(allowed: Int) = run {
        val succeeded = AtomicInteger()
        val workspace = Workspace(dir.resolve("workspace")) { from, to ->
            if (to.fileName.toString() == "delivery.json" && succeeded.get() >= allowed)
                throw IOException("the move failed")

            replaceFile(from, to)

            if (to.fileName.toString() == "delivery.json")
                succeeded.incrementAndGet()
        }

        keyedStudio(dir, workspace = workspace, webhookCall = call()).app
    }

    @Test
    fun `a ledger write that fails stops the delivery with its sentence, after at most one post, and a working move delivers`() = runBlocking {
        for (allowed in listOf(0, 1)) {
            val stub = stubs.receiving()
            val app = failingStudio(allowed)
            val exportId = "exp_00000000000${allowed + 3}"
            app.makeFixtureExport(FixtureCreative("one"), FixtureCreative("two"), id = exportId)
            app.useWebhook(stub)

            val job = app.awaitJob(app.delivery.start(FIXTURE_CAMPAIGN, exportId).id)

            assertEquals(JobStatus.FAILED, job.status, "allowed=$allowed")
            val named = "alpha/feed-square/one was delivered, but its record could not be saved, so the delivery stopped rather than risk sending twice."
            assertEquals(if (allowed == 0) LEDGER_SENTENCE else named, job.error, "the sentence names a creative that was delivered without a record")
            assertEquals(allowed, stub.received.size, "a write that fails stops it before the next post")

            if (allowed == 1) {
                val view = app.delivery.view(FIXTURE_CAMPAIGN, exportId)
                assertEquals(DeliveryState.NOT_CONFIRMED, view.creatives[0].state, "the first was sent and its outcome was not saved")
                assertEquals(DeliveryState.WAITING, view.creatives[1].state)
            }
        }

        val control = stubs.receiving()
        val app = keyedStudio(dir, webhookCall = call()).app
        app.makeFixtureExport(FixtureCreative("one"), FixtureCreative("two"), id = "exp_000000000009")
        app.useWebhook(control)
        val job = app.awaitJob(app.delivery.start(FIXTURE_CAMPAIGN, "exp_000000000009").id)
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(3, control.received.size, "control: the same run with a working move delivers")
    }

    @Test
    fun `a cancel while a post is held ends the job within two seconds, keeps the receipt it has, and reads the cut creative not confirmed`() = testApplication {
        val app = keyedStudio(dir, webhookCall = call()).app
        application { studioModule(app) }
        val gate = CountDownLatch(1)
        val taken = AtomicInteger()
        val stub = stubs.of { request ->
            if ("export.finished" in request.body.take(60))
                HttpReply(200, """{"ok":true}""")
            else {
                if (taken.incrementAndGet() == 2)
                    gate.await(20, TimeUnit.SECONDS)

                HttpReply(200, """{"driveFileId":"drive-${taken.get()}"}""")
            }
        }
        app.makeFixtureExport(FixtureCreative("one"), FixtureCreative("two"))
        app.useWebhook(stub)
        val jobId = client.post(url).bodyAsText().obj().str("jobId")
        repeat(200) { if (stub.received.size < 2) delay(25) }
        assertEquals(2, stub.received.size, "the second post is held")

        val start = TimeSource.Monotonic.markNow()
        app.jobRunner.cancel(jobId)
        val job = app.awaitJob(jobId, seconds = 10)

        assertTrue(start.elapsedNow() < 2.seconds, "the job ended within two seconds of the cancel")
        assertEquals(JobStatus.CANCELLED, job.status)
        val view = client.get(url).bodyAsText().obj()
        val creatives = view.getValue("creatives").jsonArray.map { it.jsonObject }
        assertEquals(listOf("delivered", "notConfirmed"), creatives.map { it.str("state") })
        assertTrue(creatives[0].str("receipt").startsWith("drive-"), "the receipt that was in hand is kept")
        assertEquals("It was being sent when the delivery stopped; the webhook may have filed it.", creatives[1].str("reason"))
        assertEquals("waiting", view.str("summary"))
        assertEquals(2, stub.received.size, "no summary")

        gate.countDown()
        assertError(client.post(url), HttpStatusCode.Conflict, "confirm_needed")
        val retry = app.awaitJob(client.postJson(url, """{"confirmed":true}""").bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, retry.status, retry.error)
        assertEquals(4, stub.received.size, "control: without the cancel the post is delivered, and the summary follows")
    }

    @Test
    fun `a running delivery keeps the address it started with when the webhook is removed, and one still queued stops`() = testApplication {
        val app = keyedStudio(dir, webhookCall = call()).app
        application { studioModule(app) }
        val gate = CountDownLatch(1)
        val taken = AtomicInteger()
        val stub = stubs.of { request ->
            if ("export.finished" in request.body.take(60))
                HttpReply(200, """{"ok":true}""")
            else {
                if (taken.incrementAndGet() == 1)
                    gate.await(20, TimeUnit.SECONDS)

                HttpReply(200, """{"driveFileId":"drive-${taken.get()}"}""")
            }
        }
        app.makeFixtureExport(FixtureCreative("one"), FixtureCreative("two"))
        app.makeFixtureExport(FixtureCreative("three"), id = SECOND_EXPORT)
        app.useWebhook(stub)

        val running = client.post(url).bodyAsText().obj().str("jobId")
        repeat(200) { if (stub.received.isEmpty()) delay(25) }
        val blocker = CompletableDeferred<Unit>()
        val busy = app.jobRunner.submit(JobKind.PRODUCE, "block", buildJsonObject {}) { blocker.await(); null }
        val queued = client.post("/api/campaigns/$FIXTURE_CAMPAIGN/exports/$SECOND_EXPORT/delivery").bodyAsText().obj().str("jobId")
        assertEquals(HttpStatusCode.OK, client.delete("/api/settings/delivery").status)

        gate.countDown()
        blocker.complete(Unit)
        app.awaitJob(busy.id)

        val kept = app.awaitJob(running)
        assertEquals(JobStatus.SUCCEEDED, kept.status, kept.error)
        assertEquals(3, stub.received.size, "the running delivery went on with its address and key: two creatives and the summary")
        assertTrue(stub.received.all { it.header("x-make-apikey") == listOf(TEST_HOOK_KEY) })
        val stopped = app.awaitJob(queued)
        assertEquals(JobStatus.FAILED, stopped.status)
        assertEquals("The delivery webhook was removed before the delivery started, so nothing was sent.", stopped.error)
        assertEquals(3, stub.received.size, "nothing of the queued export was sent")
        assertError(client.post("/api/campaigns/$FIXTURE_CAMPAIGN/exports/$SECOND_EXPORT/delivery"), HttpStatusCode.Conflict, "delivery_off")
    }
}
