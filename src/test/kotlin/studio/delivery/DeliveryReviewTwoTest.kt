package io.github.clacy44.creative.studio.delivery

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.generate.Received
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioTestApplication
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.delivery.model.DeliveryRecord
import io.github.clacy44.creative.studio.delivery.model.Sent
import io.github.clacy44.creative.studio.delivery.model.SentState
import io.github.clacy44.creative.studio.export.model.ExportFormat
import io.github.clacy44.creative.studio.export.model.ExportItem
import io.github.clacy44.creative.studio.export.model.ExportRecord
import io.github.clacy44.creative.studio.job.model.Job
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
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir

private const val HELD_BY_APPROVAL = "Its approval was removed, or given to a newer version, after this export."

/** The tests the second independent review of the delivery asked for. */
class DeliveryReviewTwoTest {
    @TempDir
    lateinit var dir: Path

    private val stubs = Stubs()

    private val logs = CapturedLogs()

    @AfterTest
    fun closeAll() {
        logs.detach()
        stubs.close()
    }

    private fun urlOf(exportId: String = FIXTURE_EXPORT) = "/api/campaigns/$FIXTURE_CAMPAIGN/exports/$exportId/delivery"

    private fun studio(call: WebhookCall = WebhookCall(wait = {})): StudioApp = keyedStudio(dir, webhookCall = call).app

    private fun isSummary(request: Received) = "export.finished" in request.body.take(60)

    private fun bodyOf(stub: WebhookStub, position: Int) = studioJson.parseToJsonElement(stub.received[position].body).jsonObject

    private suspend fun StudioTestApplication.run(app: StudioApp, exportId: String = FIXTURE_EXPORT, confirmed: Boolean = false): Job {
        val response = if (confirmed) client.postJson(urlOf(exportId), """{"confirmed":true}""") else client.post(urlOf(exportId))
        assertEquals(HttpStatusCode.Accepted, response.status, response.bodyAsText())

        return app.awaitJob(response.bodyAsText().obj().str("jobId"))
    }

    private fun states(view: String) = view.obj().getValue("creatives").jsonArray.map { it.jsonObject.str("state") }

    @Test
    fun `an approval removed or moved to a newer revision while a delivery runs stops that creative's post, which is counted as held`() = testApplication {
        val app = studio()
        application { studioModule(app) }

        for ((exportId, change) in listOf("exp_000000000001" to "removed", "exp_000000000002" to "moved", "exp_000000000003" to "none")) {
            val taken = AtomicInteger()
            val stub = stubs.of { request ->
                if (isSummary(request))
                    return@of HttpReply(200, """{"ok":true}""")

                if (taken.incrementAndGet() == 1 && change == "removed")
                    app.reviews.removeApproval(FIXTURE_CAMPAIGN, fixtureKey("b"))

                if (taken.get() == 1 && change == "moved")
                    app.reviews.approve(FIXTURE_CAMPAIGN, Approval(fixtureKey("b"), 4, "2026-01-01T00:00:00Z"))

                HttpReply(200, """{"driveFileId":"drive-${taken.get()}"}""")
            }
            app.makeFixtureExport(FixtureCreative("a"), FixtureCreative("b"), id = exportId)
            app.useWebhook(stub)

            val job = run(app, exportId)

            assertEquals(JobStatus.SUCCEEDED, job.status, job.error)

            if (change == "none") {
                assertEquals(3, stub.received.size, "control: with no change both are posted, and the summary")
                assertEquals(2, bodyOf(stub, 2).getValue("sent").jsonPrimitive.int)
                continue
            }

            assertEquals(2, stub.received.size, "$change: the first creative and the summary only")
            assertEquals(fixtureKey("a"), bodyOf(stub, 0).str("key"))
            assertEquals(1, bodyOf(stub, 1).getValue("sent").jsonPrimitive.int)
            assertEquals(1, bodyOf(stub, 1).getValue("held").jsonPrimitive.int)
            assertEquals(1, job.result!!.getValue("delivered").jsonPrimitive.int)
            assertEquals(1, job.result!!.getValue("held").jsonPrimitive.int)
            assertEquals(
                listOf("${fixtureKey("b")} was held back: $HELD_BY_APPROVAL"),
                job.events.filter { it.type == "warning" }.map { it.message }
            )
            assertEquals(setOf(fixtureKey("a")), app.delivery.readLedger(FIXTURE_CAMPAIGN, exportId).creatives.keys, "nothing was written for the held one")
            assertEquals(listOf("delivered", "held"), states(client.get(urlOf(exportId)).bodyAsText()))
        }
    }

    @Test
    fun `the summary and the result count from the ledger, so a creative filed in an earlier run is sent whatever its approval says now`() = testApplication {
        val app = studio()
        application { studioModule(app) }
        val healed = AtomicBoolean(false)
        val stub = stubs.of { request ->
            if (isSummary(request)) HttpReply(200, """{"ok":true}""")
            else if (!healed.get() && fixtureKey("b") in request.body.take(200)) HttpReply(404, "no")
            else HttpReply(200, """{"driveFileId":"drive-${request.body.length}"}""")
        }
        app.makeFixtureExport(FixtureCreative("a"), FixtureCreative("b"))
        app.useWebhook(stub)

        val first = run(app)
        assertEquals(JobStatus.FAILED, first.status)
        app.reviews.removeApproval(FIXTURE_CAMPAIGN, fixtureKey("a"))
        healed.set(true)
        val second = run(app)

        assertEquals(JobStatus.SUCCEEDED, second.status, second.error)
        val summary = bodyOf(stub, stub.received.size - 1)
        assertEquals("export.finished", summary.str("event"))
        assertEquals(2, summary.getValue("sent").jsonPrimitive.int, "a was filed in the first run and counts, though its approval is gone")
        assertEquals(0, summary.getValue("held").jsonPrimitive.int)
        assertEquals(2, second.result!!.getValue("delivered").jsonPrimitive.int)
        assertEquals(0, second.result!!.getValue("held").jsonPrimitive.int)
    }

    @Test
    fun `the failure sentence counts what is not delivered from the ledger, not from where the loop stopped`() = testApplication {
        val app = studio()
        application { studioModule(app) }
        val sentence =
            "The webhook answered only \"Accepted\": its scenario is off, or did not answer within 180 seconds. " +
                "Delivery stopped. " +
                "Make keeps what it is sent while a scenario is off: clear the webhook's queue before you switch it on, then choose Retry."

        for ((exportId, order) in listOf("exp_000000000001" to listOf("a", "b", "c"), "exp_000000000002" to listOf("b", "c", "a"))) {
            val stub = stubs.of { HttpReply(200, "Accepted") }
            app.makeFixtureExport(*order.map { FixtureCreative(it) }.toTypedArray(), id = exportId)
            app.delivery.writeLedger(
                FIXTURE_CAMPAIGN,
                DeliveryRecord(exportId, listOf("b", "c").associate { fixtureKey(it) to Sent(SentState.DELIVERED, "x", "2026-12-11T10:05:00Z", "drive-1") })
            )
            app.useWebhook(stub)

            val job = run(app, exportId)

            assertEquals("Delivery stopped at ${fixtureKey("a")}: $sentence 2 of 3 delivered.", job.error, "order $order")
        }
    }

    @Test
    fun `a receipt that echoes a held value is not kept, the creative is still delivered, and a clean one is kept`() = testApplication {
        val app = studio()
        application { studioModule(app) }
        val long = "1AbCdEfGhIjKlMnOpQrStUvWxYz0123456"

        for ((position, echo) in listOf(TEST_HOOK_KEY, "q7Vd3mXk9TzR2wLp5NbY8sHc", "drive-0001", long).withIndex()) {
            val exportId = "exp_00000000000${position + 1}"
            val stub = stubs.of { request ->
                if (isSummary(request)) HttpReply(200, """{"ok":true}""") else HttpReply(200, """{"driveFileId":"$echo"}""")
            }
            app.makeFixtureExport(FixtureCreative("a"), id = exportId)
            app.useWebhook(stub)

            val job = run(app, exportId)

            assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
            val view = client.get(urlOf(exportId)).bodyAsText()
            val ledger = Files.readString(app.workspace.exportDir(FIXTURE_CAMPAIGN, exportId).resolve("delivery.json"))
            assertEquals("delivered", view.obj().getValue("creatives").jsonArray.single().jsonObject.str("state"))

            if (position < 2) {
                assertNoPiece(ledger, "the ledger", TEST_HOOK_KEY, TEST_TOKEN)
                assertNoPiece(view, "the view", TEST_HOOK_KEY, TEST_TOKEN)
                assertTrue("receipt" !in view.obj().getValue("creatives").jsonArray.single().jsonObject, "no receipt is kept")
            } else
                assertEquals(echo, view.obj().getValue("creatives").jsonArray.single().jsonObject.str("receipt"), "control: a clean receipt is kept")
        }
    }

    @Test
    fun `a 2xx that is not a 200 with a receipt, or a gateway answer, stops the delivery after one request and leaves it not confirmed, where a 404 goes on`() = testApplication {
        val app = studio()
        application { studioModule(app) }
        val rows = listOf(
            Triple(HttpReply(201, """{"driveFileId":"drive-1"}"""), "notConfirmed", 1),
            Triple(HttpReply(202, """{"queued":true}"""), "notConfirmed", 1),
            Triple(HttpReply(204, ""), "notConfirmed", 1),
            Triple(HttpReply(504, "no"), "notConfirmed", 1),
            Triple(HttpReply(524, "no"), "notConfirmed", 1),
            Triple(HttpReply(404, "no"), "failed", 2)
        )

        for ((position, row) in rows.withIndex()) {
            val exportId = "exp_00000000000${position + 1}"
            val stub = stubs.replying(row.first)
            app.makeFixtureExport(FixtureCreative("a"), FixtureCreative("b"), id = exportId)
            app.useWebhook(stub)

            val job = run(app, exportId)

            assertEquals(JobStatus.FAILED, job.status)
            assertEquals(row.third, stub.received.size, "${row.first.status}")
            assertEquals(row.second, states(client.get(urlOf(exportId)).bodyAsText()).first(), "${row.first.status}")

            if (row.first.status == 201)
                assertTrue("answered HTTP 201 without a receipt" in job.error.orEmpty(), job.error)

            if (row.first.status == 504)
                assertTrue("a gateway answered HTTP 504" in job.error.orEmpty(), job.error)
        }
    }

    @Test
    fun `a bare POST is refused when something may already be filed, with the counts, and posts nothing, and the flag lets it through`() = testApplication {
        val app = studio()
        application { studioModule(app) }
        val stub = stubs.receiving()
        val at = "2026-12-11T10:05:00Z"
        app.useWebhook(stub)

        fun ledger(exportId: String, creatives: Map<String, Sent>, summary: Sent? = null) =
            app.delivery.writeLedger(FIXTURE_CAMPAIGN, DeliveryRecord(exportId, creatives, summary))

        app.makeFixtureExport(FixtureCreative("a"), FixtureCreative("b"), id = "exp_000000000001")
        ledger("exp_000000000001", mapOf(fixtureKey("a") to Sent(SentState.NOT_CONFIRMED, "x", at, reason = "r")))
        app.makeFixtureExport(FixtureCreative("a"), id = "exp_000000000002")
        ledger("exp_000000000002", mapOf(fixtureKey("a") to Sent(SentState.DELIVERED, "x", at, "drive-1")), Sent(SentState.NOT_CONFIRMED, "x", at, reason = "r"))
        app.makeFixtureExport(FixtureCreative("a"), FixtureCreative("b"), id = "exp_000000000003")
        ledger(
            "exp_000000000003",
            mapOf(fixtureKey("a") to Sent(SentState.NOT_CONFIRMED, "x", at), fixtureKey("b") to Sent(SentState.SENDING, "x", at)),
            Sent(SentState.SENDING, "x", at)
        )
        app.makeFixtureExport(FixtureCreative("a"), FixtureCreative("b"), id = "exp_000000000004")
        ledger("exp_000000000004", mapOf(fixtureKey("a") to Sent(SentState.FAILED, "x", at, reason = "r")))

        val one = assertError(client.post(urlOf("exp_000000000001")), HttpStatusCode.Conflict, "confirm_needed")
        assertEquals("1 creative may already be in the scenario. Choose Retry to send it again.", one.str("message"))
        assertEquals(1, one.getValue("details").jsonObject.getValue("creatives").jsonPrimitive.int)
        val summary = assertError(client.post(urlOf("exp_000000000002")), HttpStatusCode.Conflict, "confirm_needed")
        assertEquals("The summary may already be in the scenario. Choose Retry to send it again.", summary.str("message"))
        assertEquals("true", summary.getValue("details").jsonObject.getValue("summary").jsonPrimitive.content)
        val both = assertError(client.post(urlOf("exp_000000000003")), HttpStatusCode.Conflict, "confirm_needed")
        assertEquals("2 creatives and the summary may already be in the scenario. Choose Retry to send them again.", both.str("message"))
        assertEquals(0, stub.received.size, "nothing was posted")

        assertError(client.postJson(urlOf("exp_000000000001"), """{"confirmed":false}"""), HttpStatusCode.Conflict, "confirm_needed")
        assertError(client.postJson(urlOf("exp_000000000001"), """{"confirmed":"yes"}"""), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.postJson(urlOf("exp_000000000001"), """{"confirmed":true,"x":1}"""), HttpStatusCode.BadRequest, "bad_request")
        assertEquals(0, stub.received.size)

        assertEquals(JobStatus.SUCCEEDED, run(app, "exp_000000000001", confirmed = true).status)
        assertEquals(JobStatus.SUCCEEDED, run(app, "exp_000000000002", confirmed = true).status)
        assertEquals(JobStatus.SUCCEEDED, run(app, "exp_000000000004").status, "control: only a failed creative needs no confirmation")
    }

    @Test
    fun `the ledger holds sending while each post is in flight, and delivered after it`() = testApplication {
        val app = studio()
        application { studioModule(app) }
        val seen = CopyOnWriteArrayList<Pair<String, SentState?>>()
        val stub = stubs.of { request ->
            val ledger = app.delivery.readLedger(FIXTURE_CAMPAIGN, FIXTURE_EXPORT)

            if (isSummary(request)) {
                seen += "summary" to ledger.summary?.state
                HttpReply(200, """{"ok":true}""")
            } else {
                val key = studioJson.parseToJsonElement(request.body).jsonObject.str("key")
                seen += key to ledger.creatives[key]?.state
                HttpReply(200, """{"driveFileId":"drive-1"}""")
            }
        }
        app.makeFixtureExport(FixtureCreative("a"), FixtureCreative("b"))
        app.useWebhook(stub)

        run(app)

        assertEquals(listOf(fixtureKey("a"), fixtureKey("b"), "summary"), seen.map { it.first })
        assertEquals(setOf<SentState?>(SentState.SENDING), seen.map { it.second }.toSet(), "each post found its entry written as sending")
        val after = app.delivery.readLedger(FIXTURE_CAMPAIGN, FIXTURE_EXPORT)
        assertEquals(setOf(SentState.DELIVERED), (after.creatives.values + after.summary!!).map { it.state }.toSet(), "control: afterwards delivered")
    }

    @Test
    fun `a file outside the export, an unplain name or a missing file fails only that creative, with its sentence, and posts nothing of it`() = testApplication {
        val app = studio()
        application { studioModule(app) }
        val stub = stubs.receiving()
        val outside = Files.createDirectories(dir.resolve("other")).resolve("x.jpg")
        Files.write(outside, ByteArray(10))
        val folder = app.workspace.exportDir(FIXTURE_CAMPAIGN, FIXTURE_EXPORT)
        Files.createDirectories(folder.resolve("files"))
        Files.write(folder.resolve("files/good.jpg"), ByteArray(10))
        val files = listOf("../../other/x.jpg", outside.toString().replace('\\', '/'), "files/missing.jpg", "files/a.jpg:x", "files/con", "files/good.jpg")
        val items = files.mapIndexed { position, file ->
            val key = fixtureKey("n$position")
            app.reviews.approve(FIXTURE_CAMPAIGN, Approval(key, 3, "2026-01-01T00:00:00Z"))
            ExportItem(key, file, 3, Status.PASS, true, 10)
        }
        app.exports.put(ExportRecord(FIXTURE_EXPORT, FIXTURE_CAMPAIGN, "2026-12-11T10:00:00Z", ExportFormat.JPEG, items, "z.zip"))
        app.useWebhook(stub)

        val job = run(app)

        assertEquals(JobStatus.FAILED, job.status)
        assertEquals(1, stub.received.size, "only the file inside the export was posted")
        assertEquals(fixtureKey("n5"), bodyOf(stub, 0).str("key"))
        val view = client.get(urlOf()).bodyAsText().obj().getValue("creatives").jsonArray.map { it.jsonObject }
        val outsideSentence = "Not sent: the picture is not inside the export."
        assertEquals(listOf(outsideSentence, outsideSentence, "Not sent: the picture could not be read.", outsideSentence, outsideSentence), view.take(5).map { it.str("reason") })
        assertEquals("delivered", view[5].str("state"))
        assertEquals("waiting", client.get(urlOf()).bodyAsText().obj().str("summary"), "no summary")
    }

    @Test
    fun `eight clicks at once are one job, and a click while the job is only queued is refused too`() = testApplication {
        val app = studio()
        application { studioModule(app) }
        val gate = CountDownLatch(1)
        val taken = AtomicInteger()
        val stub = stubs.of { request ->
            if (isSummary(request))
                HttpReply(200, """{"ok":true}""")
            else {
                if (taken.incrementAndGet() == 1)
                    gate.await(20, TimeUnit.SECONDS)

                HttpReply(200, """{"driveFileId":"drive-${taken.get()}"}""")
            }
        }
        app.makeFixtureExport(FixtureCreative("a"), FixtureCreative("b"))
        app.useWebhook(stub)
        val answers = coroutineScope {
            val start = CompletableDeferred<Unit>()
            val pending = (0 until 8).map { async(Dispatchers.Default) { start.await(); client.post(urlOf()) } }
            start.complete(Unit)
            pending.awaitAll()
        }
        val statuses = answers.map { it.status }
        gate.countDown()
        val jobIds = answers.filter { it.status == HttpStatusCode.Accepted }.map { it.bodyAsText().obj().str("jobId") }

        assertEquals(1, statuses.count { it == HttpStatusCode.Accepted }, "exactly one is accepted")
        assertEquals(7, statuses.count { it == HttpStatusCode.Conflict }, "the others are refused")
        app.awaitJob(jobIds.single())
        assertEquals(listOf(fixtureKey("a"), fixtureKey("b")), (0..1).map { bodyOf(stub, it).str("key") }.sorted(), "each key once")
        assertEquals(3, stub.received.size)

        val blockers = CompletableDeferred<Unit>()
        val queuedStub = stubs.replying(HttpReply(404, "no"))
        app.makeFixtureExport(FixtureCreative("c"), id = "exp_000000000002")
        app.useWebhook(queuedStub)
        val busy = (0 until 2).map { app.jobRunner.submit(JobKind.PRODUCE, "block$it", buildJsonObject {}) { blockers.await(); null } }
        val queued = client.post(urlOf("exp_000000000002"))
        assertEquals(HttpStatusCode.Accepted, queued.status)
        assertEquals("queued", app.jobRunner.find(queued.bodyAsText().obj().str("jobId"))!!.status.name.lowercase())
        assertError(client.post(urlOf("exp_000000000002")), HttpStatusCode.Conflict, "delivery_running")
        blockers.complete(Unit)
        busy.forEach { app.awaitJob(it.id) }
        app.awaitJob(queued.bodyAsText().obj().str("jobId"))

        val again = client.post(urlOf("exp_000000000002"))
        assertEquals(HttpStatusCode.Accepted, again.status, "control: after the job ended a click is accepted")
        app.awaitJob(again.bodyAsText().obj().str("jobId"))
    }

    @Test
    fun `an export recorded unapproved is held though an approval is on record now, and so is one whose approval names a newer revision`() = testApplication {
        val app = studio()
        application { studioModule(app) }
        val stub = stubs.receiving()
        app.makeFixtureExport(
            FixtureCreative("pass"),
            FixtureCreative("recordedUnapproved", approved = false, approve = true),
            FixtureCreative("moved", approvalRevision = 4)
        )
        app.useWebhook(stub)

        assertEquals(listOf("waiting", "held", "held"), states(client.get(urlOf()).bodyAsText()), "control: the view lists both as held before the click")
        val job = run(app)

        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(2, stub.received.size)
        assertEquals(fixtureKey("pass"), bodyOf(stub, 0).str("key"))
        assertEquals(1, bodyOf(stub, 1).getValue("sent").jsonPrimitive.int)
        assertEquals(2, bodyOf(stub, 1).getValue("held").jsonPrimitive.int)
    }

    @Test
    fun `nothing a receiver answers approves, edits or starts anything, whatever the answer carries`() = testApplication {
        val app = studio()
        application { studioModule(app) }
        val hostile = """{"driveFileId":"drive-1","approved":true,"approvals":{"alpha/feed-square/b":{"revision":3}},"job":{"kind":"export"},"selection":"all"}"""
        val replies = listOf(
            HttpReply(200, hostile),
            HttpReply(302, "", mapOf("Location" to "/api/jobs/job_000000000000/cancel")),
            HttpReply(503, hostile),
            HttpReply(200, "Accepted")
        )

        for ((position, reply) in replies.withIndex()) {
            val exportId = "exp_00000000000${position + 1}"
            val stub = stubs.of { request -> if (isSummary(request)) HttpReply(200, """{"ok":true,"approved":true}""") else reply }
            app.makeFixtureExport(FixtureCreative("a"), FixtureCreative("b"), id = exportId)
            app.useWebhook(stub)
            val approvals = app.workspace.resolve("campaigns", FIXTURE_CAMPAIGN, "approvals.json")
            val exportJson = app.workspace.exportDir(FIXTURE_CAMPAIGN, exportId).resolve("export.json")
            val before = Files.readAllBytes(approvals) to Files.readAllBytes(exportJson)

            run(app, exportId)

            assertContentEquals(before.first, Files.readAllBytes(approvals), "approvals after ${reply.status}")
            assertContentEquals(before.second, Files.readAllBytes(exportJson))
            assertEquals(setOf(JobKind.DELIVER), app.jobRunner.forCampaign(FIXTURE_CAMPAIGN).map { it.kind }.toSet(), "only delivery jobs")
        }
    }

    @Test
    fun `one line per run holds the counts and no host, beside the line of each post`() = testApplication {
        val app = studio()
        application { studioModule(app) }
        val stub = stubs.receiving()
        app.makeFixtureExport(FixtureCreative("a"), FixtureCreative("b"))
        app.useWebhook(stub)

        run(app)

        val lines = logs.messages.distinct()
        assertEquals(listOf("Delivery $FIXTURE_EXPORT: 2 delivered, 0 held, 0 not delivered, 0 not sent."), lines.filter { it.startsWith("Delivery $FIXTURE_EXPORT: ") })
        assertTrue(lines.any { it.startsWith("Delivery $FIXTURE_EXPORT ${fixtureKey("a")}: HTTP 200, delivered") }, "control: the lines of the posts are still there")
        assertFalse("127.0.0.1" in logs.text)
    }

    @Test
    fun `a ledger that names another export is refused as unreadable, and nothing is written to the other export's folder`() = testApplication {
        val app = studio()
        application { studioModule(app) }
        val stub = stubs.receiving()
        app.makeFixtureExport(FixtureCreative("a"))
        app.useWebhook(stub)
        val folder = app.workspace.exportDir(FIXTURE_CAMPAIGN, FIXTURE_EXPORT)
        Files.writeString(folder.resolve("delivery.json"), """{"exportId":"exp_ba9876543210","creatives":{}}""")

        assertError(client.post(urlOf()), HttpStatusCode.Conflict, "delivery_record_unreadable")
        assertError(client.get(urlOf()), HttpStatusCode.Conflict, "delivery_record_unreadable")

        assertEquals(0, stub.received.size)
        assertTrue(Files.notExists(app.workspace.exportDir(FIXTURE_CAMPAIGN, "exp_ba9876543210")), "no folder of another export was made")
        Files.delete(folder.resolve("delivery.json"))
        assertEquals(JobStatus.SUCCEEDED, run(app).status, "control: without the planted file it delivers")
    }

    @Test
    fun `a picture that is not the size the export recorded is not posted, and one of the recorded size is`() = testApplication {
        val app = studio()
        application { studioModule(app) }
        val stub = stubs.receiving()
        app.makeFixtureExport(FixtureCreative("a"), FixtureCreative("b"))
        Files.write(app.workspace.exportDir(FIXTURE_CAMPAIGN, FIXTURE_EXPORT).resolve("files/b.jpg"), ByteArray(3_500_001))
        app.useWebhook(stub)

        val job = run(app)

        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("1 of 2 creatives was not delivered. Not sent: the picture changed since the export.", job.error)
        assertEquals(1, stub.received.size, "control: the creative of the recorded size was posted")
        assertEquals(fixtureKey("a"), bodyOf(stub, 0).str("key"))
    }

    private val acceptedSentence =
        "The webhook answered only \"Accepted\": its scenario is off, or did not answer within 180 seconds. " +
            "Delivery stopped. " +
            "Make keeps what it is sent while a scenario is off: clear the webhook's queue before you switch it on, then choose Retry."

    @Test
    fun `a delivery that stopped says where, then how many were delivered and how many were never sent, and the log says the same`() = testApplication {
        val app = studio()
        application { studioModule(app) }

        val firstOfThree = stubs.of { HttpReply(200, "Accepted") }
        app.makeFixtureExport(FixtureCreative("a"), FixtureCreative("b"), FixtureCreative("c"), id = "exp_000000000001")
        app.useWebhook(firstOfThree)
        val atFirst = run(app, "exp_000000000001")

        assertEquals("Delivery stopped at ${fixtureKey("a")}: $acceptedSentence 2 not sent.", atFirst.error)
        assertEquals(1, firstOfThree.received.size, "one was posted, two were never sent")
        assertTrue("Delivery exp_000000000001: 0 delivered, 0 held, 1 not delivered, 2 not sent." in logs.messages)

        val taken = AtomicInteger()
        val middle = stubs.of { if (taken.incrementAndGet() == 1) HttpReply(200, """{"driveFileId":"drive-1"}""") else HttpReply(200, "Accepted") }
        app.makeFixtureExport(FixtureCreative("a"), FixtureCreative("b"), FixtureCreative("c"), id = "exp_000000000002")
        app.useWebhook(middle)
        val inMiddle = run(app, "exp_000000000002")

        assertEquals("Delivery stopped at ${fixtureKey("b")}: $acceptedSentence 1 of 3 delivered; 1 not sent.", inMiddle.error)
        assertTrue("Delivery exp_000000000002: 1 delivered, 0 held, 1 not delivered, 1 not sent." in logs.messages)

        val goesOn = stubs.of { request -> if (fixtureKey("b") in request.body.take(200)) HttpReply(404, "no") else HttpReply(200, """{"driveFileId":"drive-1"}""") }
        app.makeFixtureExport(FixtureCreative("a"), FixtureCreative("b"), FixtureCreative("c"), id = "exp_000000000003")
        app.useWebhook(goesOn)
        val withOneFailure = run(app, "exp_000000000003")

        assertEquals("1 of 3 creatives was not delivered. Not delivered: the webhook answered HTTP 404.", withOneFailure.error)
        assertEquals(3, goesOn.received.size, "control: a failure that does not stop goes on to the last creative")
        assertTrue("Delivery exp_000000000003: 2 delivered, 0 held, 1 not delivered, 0 not sent." in logs.messages)

        val summaryFails = stubs.of { request -> if (isSummary(request)) HttpReply(404, "no") else HttpReply(200, """{"driveFileId":"drive-1"}""") }
        app.makeFixtureExport(FixtureCreative("a"), FixtureCreative("b"), id = "exp_000000000004")
        app.useWebhook(summaryFails)
        val atSummary = run(app, "exp_000000000004")

        assertEquals("The summary was not delivered. Not delivered: the webhook answered HTTP 404.", atSummary.error)
        assertTrue("Delivery exp_000000000004: 2 delivered, 0 held, 0 not delivered, 0 not sent." in logs.messages)
    }
}
