package io.github.clacy44.creative.studio.delivery

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.delivery.model.DeliveryRecord
import io.github.clacy44.creative.studio.delivery.model.Sent
import io.github.clacy44.creative.studio.delivery.model.SentState
import io.github.clacy44.creative.studio.export.model.ExportFormat
import io.github.clacy44.creative.studio.export.model.ExportItem
import io.github.clacy44.creative.studio.export.model.ExportRecord
import io.github.clacy44.creative.studio.export.model.ExportSkipped
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.keys.CapturedLogs
import io.github.clacy44.creative.studio.keys.assertNoPiece
import io.github.clacy44.creative.studio.keys.keyedStudio
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.review.model.Approval
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir

private const val CAMPAIGN = "spring-tea"

private const val EXPORT = "exp_0123456789ab"

/** What one creative of a test export is: its name, how the export recorded it, and the size of its picture. */
private class Spec(
    val name: String,
    val approved: Boolean = true,
    val worst: Status = Status.PASS,
    val size: Int = 64,
    val approve: Boolean = true
)

class DeliveryRunTest {
    @TempDir
    lateinit var dir: Path

    private val stubs = Stubs()

    private val logs = CapturedLogs()

    @AfterTest
    fun closeAll() {
        logs.detach()
        stubs.close()
    }

    private val url = "/api/campaigns/$CAMPAIGN/exports/$EXPORT/delivery"

    private fun urlOf(exportId: String) = "/api/campaigns/$CAMPAIGN/exports/$exportId/delivery"

    private fun keyOf(name: String) = "alpha/feed-square/$name"

    private fun pictureOf(spec: Spec) = ByteArray(spec.size) { ((it * 31 + spec.name.hashCode()) % 251).toByte() }

    private fun approval(key: String) = Approval(key, 3, "2026-01-01T00:00:00Z")

    /** Writes an export of [specs] (its record, its pictures and the approvals they say) and returns its items. */
    private fun StudioApp.makeExport(
        vararg specs: Spec,
        id: String = EXPORT,
        skipped: List<ExportSkipped> = emptyList()
    ): List<ExportItem> {
        val folder = workspace.exportDir(CAMPAIGN, id)
        Files.createDirectories(folder.resolve("files"))
        val items = specs.map { spec ->
            val key = keyOf(spec.name)
            Files.write(folder.resolve("files/${spec.name}.jpg"), pictureOf(spec))

            if (spec.approve)
                reviews.approve(CAMPAIGN, approval(key))

            ExportItem(key, "files/${spec.name}.jpg", 3, spec.worst, spec.approved, spec.size.toLong())
        }
        exports.put(ExportRecord(id, CAMPAIGN, "2026-12-11T10:00:00Z", ExportFormat.JPEG, items, "spring-tea.zip", skipped))

        return items
    }

    /** A receiver that gives a receipt for each creative and {"ok": true} for the summary. */
    private fun receivingStub(): WebhookStub = stubs.of { request ->
        if ("export.finished" in request.body.take(60)) HttpReply(200, """{"ok":true}""")
        else HttpReply(200, """{"driveFileId":"drive-${request.body.length}"}""")
    }

    private suspend fun StudioApp.setWebhook(stub: WebhookStub) {
        webhookSettings.save(stub.baseUrl + STUB_PATH, TEST_HOOK_KEY)
    }

    private fun bodyOf(stub: WebhookStub, position: Int): JsonObject = studioJson.parseToJsonElement(stub.received[position].body).jsonObject

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun `only what the export recorded as approved and what is still approved is posted, then the summary, with each picture as it is on disk`() = testApplication {
        val studio = keyedStudio(dir)
        val app = studio.app
        application { studioModule(app) }
        val stub = receivingStub()
        val specs = arrayOf(
            Spec("pass"),
            Spec("warning", worst = Status.WARNING, size = 300),
            Spec("unapproved", approved = false, approve = false),
            Spec("blocking", worst = Status.BLOCKING),
            Spec("removed")
        )
        app.makeExport(*specs)
        app.setWebhook(stub)

        val before = client.get(url).bodyAsText().obj().getValue("creatives").jsonArray.map { it.jsonObject.str("state") }
        assertEquals(listOf("waiting", "waiting", "held", "held", "waiting"), before, "control: three are waiting before the removal")
        app.reviews.removeApproval(CAMPAIGN, keyOf("removed"))

        val started = client.post(url)
        assertEquals(HttpStatusCode.Accepted, started.status, started.bodyAsText())
        val jobId = started.bodyAsText().obj().str("jobId")
        val job = app.awaitJob(jobId)

        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(2, job.result?.get("delivered")?.jsonPrimitive?.int)
        assertEquals(3, job.result?.get("held")?.jsonPrimitive?.int)
        assertEquals(3, stub.received.size, "two creatives and the summary")
        assertEquals(listOf(keyOf("pass"), keyOf("warning")), listOf(0, 1).map { bodyOf(stub, it).str("key") })

        for ((position, spec) in specs.take(2).withIndex()) {
            val sent = Base64.getDecoder().decode(bodyOf(stub, position).str("imageBase64"))
            assertEquals(sha256(pictureOf(spec)), sha256(sent), "the picture is the file")
        }

        val summary = bodyOf(stub, 2)
        assertEquals("export.finished", summary.str("event"))
        assertEquals(2, summary.getValue("sent").jsonPrimitive.int)
        assertEquals(3, summary.getValue("held").jsonPrimitive.int)
        assertTrue(stub.received.all { it.header("x-make-apikey") == listOf(TEST_HOOK_KEY) })

        val view = client.get(url).bodyAsText().obj()
        assertEquals("delivered", view.str("summary"))
        assertEquals(listOf("delivered", "delivered", "held", "held", "held"), view.getValue("creatives").jsonArray.map { it.jsonObject.str("state") })
        val ledger = Files.readString(app.workspace.exportDir(CAMPAIGN, EXPORT).resolve("delivery.json"))
        assertNoPiece(ledger, "the ledger", TEST_HOOK_KEY, TEST_TOKEN)
        assertTrue("127.0.0.1" in ledger, "the ledger names the host it went to")
    }

    @Test
    fun `the job tells what it does in the events of the progress card, word for word`() = testApplication {
        val app = keyedStudio(dir).app
        application { studioModule(app) }
        val stub = receivingStub()
        app.makeExport(Spec("one"), Spec("two"), Spec("held", approved = false, approve = false))
        app.setWebhook(stub)

        val job = app.awaitJob(client.post(url).bodyAsText().obj().str("jobId"))

        val told = job.events.filter { it.stage == "deliver" || it.stage == "summary" }.map { Triple(it.type, it.stage, it.message) }
        assertEquals(
            listOf(
                Triple("stageStarted", "deliver", "Delivering 2 approved creatives; 1 held back."),
                Triple("creativeDone", "deliver", "Delivered ${keyOf("one")}."),
                Triple("creativeDone", "deliver", "Delivered ${keyOf("two")}."),
                Triple("stageStarted", "summary", "Sending the summary."),
                Triple("stageFinished", "summary", "Summary sent.")
            ),
            told
        )
        val done = job.events.first { it.type == "creativeDone" }.data!!
        assertEquals(keyOf("one"), done.str("key"))
        assertEquals(1, done.getValue("index").jsonPrimitive.int)
        assertEquals(2, done.getValue("total").jsonPrimitive.int)
    }

    @Test
    fun `a picture of 3,500,000 bytes is posted and one of 3,500,001 never is, failed with the cap sentence and no summary`() = testApplication {
        val app = keyedStudio(dir).app
        application { studioModule(app) }
        val stub = receivingStub()
        app.makeExport(Spec("cap", size = 3_500_000), Spec("over", size = 3_500_001))
        app.setWebhook(stub)

        val job = app.awaitJob(client.post(url).bodyAsText().obj().str("jobId"))

        val sentence = "Not sent: the picture is 3.6 MB, over the 3.5 MB a webhook call can carry. Export it as JPEG to deliver it."
        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("1 of 2 creatives was not delivered. $sentence", job.error)
        assertEquals(1, stub.received.size, "the second is never posted and there is no summary")
        assertEquals(3_500_000, Base64.getDecoder().decode(bodyOf(stub, 0).str("imageBase64")).size, "control: the first is posted whole")
        val view = client.get(url).bodyAsText().obj()
        assertEquals(listOf("delivered", "failed"), view.getValue("creatives").jsonArray.map { it.jsonObject.str("state") })
        assertEquals(sentence, view.getValue("creatives").jsonArray[1].jsonObject.str("reason"))
        assertEquals("waiting", view.str("summary"))
        val failed = job.events.first { it.type == "creativeFailed" }
        assertEquals("${keyOf("over")} was not delivered: $sentence", failed.message)
        assertEquals(sentence, failed.data!!.str("reason"))
    }

    @Test
    fun `an answer that may mean it was filed, or a refused key, stops the delivery after one request, and a Retry delivers everything`() = testApplication {
        val app = keyedStudio(dir).app
        application { studioModule(app) }
        val accepted =
            "The webhook answered only \"Accepted\": its scenario is off, or did not answer within 180 seconds. " +
                "Delivery stopped. " +
                "Make keeps what it is sent while a scenario is off: clear the webhook's queue before you switch it on, then choose Retry."
        val rows = listOf(
            Triple(HttpReply(200, "Accepted"), accepted, "notConfirmed"),
            Triple(HttpReply(401, "no"), "The webhook refused the key (HTTP 401). Replace the key in Settings, then choose Retry.", "failed"),
            Triple(
                HttpReply(200, "{}"),
                "Not confirmed: the webhook answered HTTP 200 without a receipt, so its scenario may have filed it. Delivery stopped; check the scenario's Webhook response.",
                "notConfirmed"
            )
        )

        for ((position, row) in rows.withIndex()) {
            val exportId = "exp_00000000000${position + 1}"
            val healed = AtomicBoolean(false)
            val stub = stubs.of { request ->
                if (!healed.get()) row.first
                else if ("export.finished" in request.body.take(60)) HttpReply(200, """{"ok":true}""")
                else HttpReply(200, """{"driveFileId":"drive-${request.body.length}"}""")
            }
            app.makeExport(Spec("one"), Spec("two"), id = exportId)
            app.setWebhook(stub)

            val first = app.awaitJob(client.post(urlOf(exportId)).bodyAsText().obj().str("jobId"))

            assertEquals(JobStatus.FAILED, first.status)
            assertEquals("Delivery stopped at ${keyOf("one")}: ${row.second} 1 not sent.", first.error)
            assertEquals(1, stub.received.size, "one request and no more")
            val stopped = client.get(urlOf(exportId)).bodyAsText().obj()
            assertEquals(listOf(row.third, "waiting"), stopped.getValue("creatives").jsonArray.map { it.jsonObject.str("state") })
            assertNull(stopped.getValue("creatives").jsonArray[0].jsonObject["receipt"], "no receipt")
            assertEquals("waiting", stopped.str("summary"))

            healed.set(true)

            if (row.third == "notConfirmed")
                assertError(client.post(urlOf(exportId)), HttpStatusCode.Conflict, "confirm_needed")

            assertEquals(1, stub.received.size, "a refused Retry posts nothing")

            val retry = app.awaitJob(client.postJson(urlOf(exportId), """{"confirmed":true}""").bodyAsText().obj().str("jobId"))

            assertEquals(JobStatus.SUCCEEDED, retry.status, retry.error)
            assertEquals(4, stub.received.size, "both creatives and the summary")
            assertEquals("delivered", client.get(urlOf(exportId)).bodyAsText().obj().str("summary"))
        }
    }

    @Test
    fun `a second click while a delivery of the export runs is 409 delivery_running, and is accepted once the first has ended`() = testApplication {
        val app = keyedStudio(dir).app
        application { studioModule(app) }
        val gate = CountDownLatch(1)
        val taken = AtomicInteger()
        val stub = stubs.of { request ->
            if (taken.getAndIncrement() == 0) {
                gate.await(20, TimeUnit.SECONDS)
                HttpReply(404, "")
            } else if ("export.finished" in request.body.take(60)) HttpReply(200, """{"ok":true}""")
            else HttpReply(200, """{"driveFileId":"drive-1"}""")
        }
        app.makeExport(Spec("one"))
        app.setWebhook(stub)

        val first = client.post(url).bodyAsText().obj().str("jobId")
        repeat(200) { if (stub.received.isEmpty()) delay(25) }
        assertEquals(1, stub.received.size)

        val refused = assertError(client.post(url), HttpStatusCode.Conflict, "delivery_running")
        assertEquals("A delivery of this export is already running.", refused.str("message"))
        assertEquals(1, stub.received.size)
        assertEquals(first, client.get(url).bodyAsText().obj().str("jobId"), "the view names the running job")

        gate.countDown()
        val ended = app.awaitJob(first)
        assertEquals(JobStatus.FAILED, ended.status)
        assertEquals("1 of 1 creative was not delivered. Not delivered: the webhook answered HTTP 404.", ended.error)

        val again = client.post(url)
        assertEquals(HttpStatusCode.Accepted, again.status, "control: after the first ended a click is accepted")
        app.awaitJob(again.bodyAsText().obj().str("jobId"))
    }

    @Test
    fun `a delivery never writes an approval, and the bytes of approvals json are as they were`() = testApplication {
        val app = keyedStudio(dir).app
        application { studioModule(app) }
        app.makeExport(Spec("one"), Spec("two"))
        app.setWebhook(receivingStub())
        val file = app.workspace.resolve("campaigns", CAMPAIGN, "approvals.json")
        val before = Files.readAllBytes(file)

        app.awaitJob(client.post(url).bodyAsText().obj().str("jobId"))

        assertContentEquals(before, Files.readAllBytes(file))
        app.reviews.approve(CAMPAIGN, approval(keyOf("another")))
        assertNotEquals(before.toList(), Files.readAllBytes(file).toList(), "control: an approval does change the file")
    }

    @Test
    fun `the POST needs the studio's own header, answers 202 with the job, and every refusal has its code and sentence`() = testApplication {
        val app = keyedStudio(dir).app
        application { studioModule(app) }
        val stub = receivingStub()

        val off = assertError(client.post(url), HttpStatusCode.Conflict, "delivery_off")
        assertEquals("No delivery webhook is set. Save an address and a key in Settings first.", off.str("message"))

        app.setWebhook(stub)
        val missing = assertError(client.post(url), HttpStatusCode.NotFound, "not_found")
        assertEquals("There is no such export.", missing.str("message"))
        assertError(client.post("/api/campaigns/$CAMPAIGN/exports/not-an-id/delivery"), HttpStatusCode.BadRequest, "bad_request")

        app.makeExport(Spec("held", approved = false, approve = false))
        val nothing = assertError(client.post(url), HttpStatusCode.Conflict, "nothing_to_deliver")
        assertEquals("Nothing in this export can be delivered: no creative was approved when it was exported and still has its approval.", nothing.str("message"))
        assertEquals(0, stub.received.size)

        app.makeExport(Spec("one"), id = "exp_000000000002")
        assertError(bare.post(urlOf("exp_000000000002")), HttpStatusCode.Forbidden, "forbidden")
        val accepted = client.post(urlOf("exp_000000000002"))
        assertEquals(HttpStatusCode.Accepted, accepted.status, "control: with the header it is accepted")
        assertEquals(setOf("jobId"), accepted.bodyAsText().obj().keys)
        app.awaitJob(accepted.bodyAsText().obj().str("jobId"))

        val done = assertError(client.post(urlOf("exp_000000000002")), HttpStatusCode.Conflict, "delivered_already")
        assertEquals("This export was delivered already.", done.str("message"))
    }

    @Test
    fun `a full queue is 429 busy and leaves no record, and removing the webhook stops a delivery that is still queued`() = testApplication {
        val app = keyedStudio(dir).app
        application { studioModule(app) }
        val stub = receivingStub()
        app.makeExport(Spec("one"))
        app.setWebhook(stub)
        val gate = CompletableDeferred<Unit>()
        val gates = (0 until 8).map { app.jobRunner.submit(JobKind.PRODUCE, "gate${it}", buildJsonObject {}) { gate.await(); null } }

        val busy = assertError(client.post(url), HttpStatusCode.TooManyRequests, "busy")
        assertTrue(busy.str("message").startsWith("The studio already has 8 jobs queued or running."))
        assertTrue(Files.notExists(app.workspace.exportDir(CAMPAIGN, EXPORT).resolve("delivery.json")))

        gate.complete(Unit)
        gates.forEach { app.awaitJob(it.id) }

        val second = CompletableDeferred<Unit>()
        val blockers = (0 until 2).map { app.jobRunner.submit(JobKind.PRODUCE, "block${it}", buildJsonObject {}) { second.await(); null } }
        val queued = client.post(url).bodyAsText().obj().str("jobId")
        client.delete("/api/settings/delivery")
        second.complete(Unit)
        blockers.forEach { app.awaitJob(it.id) }

        val ended = app.awaitJob(queued)
        assertEquals(JobStatus.FAILED, ended.status)
        assertEquals("The delivery webhook was removed before the delivery started, so nothing was sent.", ended.error)
        assertEquals(0, stub.received.size)
    }

    @Test
    fun `a creative the ledger says was sending is sent again by a click, one with a receipt is not, and the events say which`() = testApplication {
        val app = keyedStudio(dir).app
        application { studioModule(app) }
        val stub = receivingStub()
        app.makeExport(Spec("one"), Spec("two"))
        app.setWebhook(stub)
        val at = "2026-12-11T10:05:00Z"
        app.delivery.writeLedger(
            CAMPAIGN,
            DeliveryRecord(
                EXPORT,
                mapOf(keyOf("one") to Sent(SentState.SENDING, "x", at), keyOf("two") to Sent(SentState.DELIVERED, "x", at, "drive-0001"))
            )
        )
        val view = client.get(url).bodyAsText().obj()
        assertEquals(listOf("notConfirmed", "delivered"), view.getValue("creatives").jsonArray.map { it.jsonObject.str("state") })

        assertError(client.post(url), HttpStatusCode.Conflict, "confirm_needed")
        assertEquals(0, stub.received.size)
        val job = app.awaitJob(client.postJson(url, """{"confirmed":true}""").bodyAsText().obj().str("jobId"))

        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(keyOf("one"), bodyOf(stub, 0).str("key"), "only the creative with no receipt is posted")
        assertEquals(2, stub.received.size, "that creative and the summary")
        val told = job.events.filter { it.type == "creativeDone" }.map { it.message }
        assertEquals(listOf("Delivered ${keyOf("one")}.", "${keyOf("two")} was delivered earlier."), told)
        assertEquals("drive-0001", app.delivery.readLedger(CAMPAIGN, EXPORT).creatives.getValue(keyOf("two")).receipt)
    }

    @Test
    fun `the skipped reasons of the summary pass through the redaction of what is held, and the raw record holds the key`() = testApplication {
        val app = keyedStudio(dir).app
        application { studioModule(app) }
        val stub = receivingStub()
        val reason = "It was left out and said so with $TEST_HOOK_KEY in it."
        app.makeExport(Spec("one"), skipped = listOf(ExportSkipped(keyOf("left"), reason)))
        app.setWebhook(stub)

        app.awaitJob(client.post(url).bodyAsText().obj().str("jobId"))

        assertTrue(TEST_HOOK_KEY in app.exports.get(CAMPAIGN, EXPORT)!!.skipped.single().reason, "control: the record holds the key")
        val body = stub.received.last().body
        assertTrue("export.finished" in body)
        assertNoPiece(body.substringAfter("\"skipped\""), "the summary", TEST_HOOK_KEY)
        assertFalse(TEST_HOOK_KEY in body.substringAfter("\"skipped\""))
        assertNoPiece(logs.text, "the log", TEST_HOOK_KEY, TEST_TOKEN)
        assertFalse("127.0.0.1" in logs.text, "the log names no host")
    }
}
