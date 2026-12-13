package io.github.clacy44.creative.studio.delivery

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.delivery.model.DeliveryRecord
import io.github.clacy44.creative.studio.delivery.model.DeliveryState
import io.github.clacy44.creative.studio.delivery.model.Sent
import io.github.clacy44.creative.studio.delivery.model.SentState
import io.github.clacy44.creative.studio.export.model.ExportFormat
import io.github.clacy44.creative.studio.export.model.ExportItem
import io.github.clacy44.creative.studio.export.model.ExportRecord
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.keys.keyedStudio
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.review.model.Approval
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.studioModule
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.io.TempDir

private const val CAMPAIGN = "spring-tea"

private const val EXPORT = "exp_0123456789ab"

private const val NOT_APPROVED = "Not approved when it was exported."

private const val BLOCKING = "The review found a blocking problem."

private const val APPROVAL_GONE = "Its approval was removed, or given to a newer version, after this export."

class DeliveryTest {
    @TempDir
    lateinit var dir: Path

    private fun item(
        key: String,
        approved: Boolean = true,
        worst: Status = Status.PASS,
        revision: Long = 3
    ) = ExportItem(key, "files/${key.replace('/', '_')}.png", revision, worst, approved, 100)

    private fun approval(key: String, revision: Long = 3, hash: String? = null, brand: Long? = null) =
        Approval(key, revision, "2026-01-01T00:00:00Z", documentHash = hash, brandRevision = brand)

    private fun record(vararg items: ExportItem) = ExportRecord(
        id = EXPORT,
        campaignId = CAMPAIGN,
        createdAt = "2026-12-11T10:00:00Z",
        format = ExportFormat.PNG,
        items = items.toList(),
        zip = "spring-tea-exp_0123456789ab.zip"
    )

    private fun sent(state: SentState, receipt: String? = null, reason: String? = null) =
        Sent(state, "hook.example.test", "2026-12-11T10:05:00Z", receipt, reason)

    private fun keys(vararg names: String) = names.map { "alpha/feed-square/$it" }

    @Test
    fun `an item is held for the first of its three reasons and delivered otherwise, a stale approval of the same revision included`() {
        val key = "alpha/feed-square/en"
        val approved = mapOf(key to approval(key))

        assertNull(heldReason(item(key), approved), "approved and passed")
        assertNull(heldReason(item(key, worst = Status.WARNING), approved), "approved with a warning")
        assertNull(heldReason(item(key, worst = Status.INFO), approved))
        assertNull(heldReason(item(key, worst = Status.NOT_CHECKED), approved))
        assertEquals(NOT_APPROVED, heldReason(item(key, approved = false), approved))
        assertEquals(BLOCKING, heldReason(item(key, worst = Status.BLOCKING), approved))
        assertEquals(NOT_APPROVED, heldReason(item(key, approved = false, worst = Status.BLOCKING), approved), "the first reason wins")
        assertEquals(APPROVAL_GONE, heldReason(item(key), emptyMap()), "approval removed")
        assertEquals(APPROVAL_GONE, heldReason(item(key), mapOf(key to approval(key, revision = 4))), "approval given to a newer revision")
        assertEquals(APPROVAL_GONE, heldReason(item(key), mapOf(key to approval(key, revision = 2))))
        assertEquals(APPROVAL_GONE, heldReason(item(key), mapOf("other/key/en" to approval("other/key/en"))), "another creative's approval")
        assertNull(
            heldReason(item(key), mapOf(key to approval(key, hash = "an-older-document", brand = 1))),
            "control: an approval made stale by a brand-kit save is not a hold, so the rule is not hold everything that is not current"
        )
    }

    @Test
    fun `the view lists every creative in the export's order, held or waiting as the approvals say now, and the fields are the wire format's`() = testApplication {
        val studio = keyedStudio(dir)
        val app = studio.app
        application { studioModule(app) }
        val names = keys("pass", "warning", "unapproved", "blocking", "removed")
        app.exports.put(
            record(
                item(names[0]),
                item(names[1], worst = Status.WARNING),
                item(names[2], approved = false),
                item(names[3], worst = Status.BLOCKING),
                item(names[4])
            )
        )

        for (key in listOf(names[0], names[1], names[3], names[4]))
            app.reviews.approve(CAMPAIGN, approval(key))

        val url = "/api/campaigns/$CAMPAIGN/exports/$EXPORT/delivery"

        val before = client.get(url).bodyAsText().obj()
        assertEquals(setOf("configured", "creatives", "summary"), before.keys, "no webhook: no host, and no job")
        assertFalse(before.getValue("configured").jsonPrimitive.boolean)
        assertEquals("waiting", before.str("summary"))
        assertEquals(names, before.creatives().map { it.str("key") }, "in the export's order")
        assertEquals(listOf("waiting", "waiting", "held", "held", "waiting"), before.creatives().map { it.str("state") })
        assertEquals(setOf("key", "state"), before.creatives()[0].keys)
        assertEquals(setOf("key", "state", "reason"), before.creatives()[2].keys)
        assertEquals(listOf(null, null, NOT_APPROVED, BLOCKING, null), before.creatives().map { it["reason"]?.jsonPrimitive?.content })

        app.reviews.removeApproval(CAMPAIGN, names[4])
        val after = client.get(url).bodyAsText().obj()
        assertEquals("held", after.creatives()[4].str("state"), "held and waiting follow the approvals")
        assertEquals(APPROVAL_GONE, after.creatives()[4].str("reason"))
        app.reviews.approve(CAMPAIGN, approval(names[4]))
        assertEquals("waiting", client.get(url).bodyAsText().obj().creatives()[4].str("state"))

        runBlocking { app.webhookSettings.save(TEST_ADDRESS, TEST_HOOK_KEY) }
        val configured = client.get(url).bodyAsText()
        assertEquals(setOf("configured", "host", "creatives", "summary"), configured.obj().keys)
        assertEquals("hook.example.test", configured.obj().str("host"))
        assertFalse(TEST_HOOK_KEY in configured || TEST_TOKEN in configured)
    }

    @Test
    fun `a missing export is 404, a bad export id is refused, and the view is read from the record and the ledger only`() = testApplication {
        val studio = keyedStudio(dir)
        application { studioModule(studio.app) }

        assertError(client.get("/api/campaigns/$CAMPAIGN/exports/$EXPORT/delivery"), HttpStatusCode.NotFound, "not_found")
        assertError(client.get("/api/campaigns/$CAMPAIGN/exports/not-an-id/delivery"), HttpStatusCode.BadRequest, "bad_request")
        assertTrue(Files.notExists(studio.app.workspace.exportDir(CAMPAIGN, EXPORT).resolve("delivery.json")), "reading writes nothing")
    }

    @Test
    fun `the ledger says what each creative came to, a receipt stays delivered whatever the approvals say, and the view tells where it went`() = testApplication {
        val studio = keyedStudio(dir)
        val app = studio.app
        application { studioModule(app) }
        val names = keys("delivered", "failed", "unconfirmed", "waiting")
        app.exports.put(record(*names.map { item(it) }.toTypedArray()))

        for (key in names)
            app.reviews.approve(CAMPAIGN, approval(key))

        val written = DeliveryRecord(
            exportId = EXPORT,
            creatives = mapOf(
                names[0] to sent(SentState.DELIVERED, receipt = "drive-0001"),
                names[1] to sent(SentState.FAILED, reason = "Not delivered: the webhook answered HTTP 503 three times."),
                names[2] to sent(SentState.NOT_CONFIRMED, reason = "Not confirmed: no answer within 200 seconds.")
            )
        )
        app.delivery.writeLedger(CAMPAIGN, written)
        val url = "/api/campaigns/$CAMPAIGN/exports/$EXPORT/delivery"

        assertEquals(written, app.delivery.readLedger(CAMPAIGN, EXPORT))
        val file = app.workspace.exportDir(CAMPAIGN, EXPORT).resolve("delivery.json")
        assertTrue(Files.isRegularFile(file), "beside export.json")
        assertTrue(Files.isRegularFile(file.resolveSibling("export.json")))
        assertEquals(setOf("exportId", "creatives"), Files.readString(file).obj().keys, "no summary yet")

        val view = client.get(url).bodyAsText().obj()
        assertEquals(listOf("delivered", "failed", "notConfirmed", "waiting"), view.creatives().map { it.str("state") })
        assertEquals(setOf("key", "state", "host", "receipt", "at"), view.creatives()[0].keys)
        assertEquals("drive-0001", view.creatives()[0].str("receipt"))
        assertEquals("hook.example.test", view.creatives()[0].str("host"))
        assertEquals("2026-12-11T10:05:00Z", view.creatives()[0].str("at"))
        assertEquals("Not delivered: the webhook answered HTTP 503 three times.", view.creatives()[1].str("reason"))
        assertEquals("Not confirmed: no answer within 200 seconds.", view.creatives()[2].str("reason"))
        assertEquals("waiting", view.str("summary"))

        app.reviews.removeApproval(CAMPAIGN, names[0])
        assertEquals("delivered", client.get(url).bodyAsText().obj().creatives()[0].str("state"), "a creative with a receipt stays delivered")

        for ((state, word) in listOf(SentState.DELIVERED to "delivered", SentState.FAILED to "failed", SentState.NOT_CONFIRMED to "notConfirmed")) {
            app.delivery.writeLedger(CAMPAIGN, written.copy(summary = sent(state)))
            assertEquals(word, client.get(url).bodyAsText().obj().str("summary"))
        }

        assertEquals(
            setOf("waiting", "delivered", "held", "failed", "notConfirmed", "sending"),
            DeliveryState.entries.map { studioJson.encodeToString(DeliveryState.serializer(), it).trim('"') }.toSet()
        )
    }

    @Test
    fun `a creative the ledger says was sending reads not confirmed with no job, and sending while a delivery job of this export runs`() = testApplication {
        val studio = keyedStudio(dir)
        val app = studio.app
        application { studioModule(app) }
        val names = keys("one", "two")
        app.exports.put(record(*names.map { item(it) }.toTypedArray()))

        for (key in names)
            app.reviews.approve(CAMPAIGN, approval(key))

        app.delivery.writeLedger(
            CAMPAIGN,
            DeliveryRecord(EXPORT, mapOf(names[0] to sent(SentState.DELIVERED, "drive-0001"), names[1] to sent(SentState.SENDING)), sent(SentState.SENDING))
        )
        val url = "/api/campaigns/$CAMPAIGN/exports/$EXPORT/delivery"

        val stopped = client.get(url).bodyAsText().obj()
        assertNull(stopped["jobId"])
        assertEquals("notConfirmed", stopped.creatives()[1].str("state"))
        assertEquals("It was being sent when the delivery stopped; the webhook may have filed it.", stopped.creatives()[1].str("reason"))
        assertEquals("notConfirmed", stopped.str("summary"))

        val gate = CompletableDeferred<Unit>()
        val other = app.jobRunner.submit(JobKind.DELIVER, CAMPAIGN, buildJsonObject { put("exportId", "exp_ba9876543210") }) { gate.await(); null }
        assertNull(client.get(url).bodyAsText().obj()["jobId"], "a delivery of another export does not count")

        val running = app.jobRunner.submit(JobKind.DELIVER, CAMPAIGN, buildJsonObject { put("exportId", EXPORT) }) { gate.await(); null }
        val live = client.get(url).bodyAsText().obj()
        assertEquals(running.id, live.str("jobId"))
        assertEquals("sending", live.creatives()[1].str("state"), "control: the same ledger while a delivery job of this export is active")
        assertEquals("delivered", live.creatives()[0].str("state"))
        assertEquals("waiting", live.str("summary"))
        assertFalse(other.id == running.id)

        gate.complete(Unit)
        repeat(100) { if (app.jobRunner.active(CAMPAIGN).isNotEmpty()) delay(50) }
        val ended = client.get(url).bodyAsText().obj()
        assertNull(ended["jobId"])
        assertEquals("notConfirmed", ended.creatives()[1].str("state"))
    }

    @Test
    fun `a creative that failed or may have been filed keeps its state when its approval is removed, its reason says so, and a Retry never sends it`() = testApplication {
        val app = keyedStudio(dir).app
        application { studioModule(app) }
        val names = keys("failed", "unconfirmed", "sending")
        app.exports.put(record(*names.map { item(it) }.toTypedArray()))
        for (key in names) app.reviews.approve(CAMPAIGN, approval(key))
        app.delivery.writeLedger(
            CAMPAIGN,
            DeliveryRecord(
                EXPORT,
                mapOf(
                    names[0] to sent(SentState.FAILED, reason = "Not delivered: the webhook answered HTTP 503 three times."),
                    names[1] to sent(SentState.NOT_CONFIRMED, reason = "Not confirmed: no answer within 200 seconds."),
                    names[2] to sent(SentState.SENDING)
                )
            )
        )
        val url = "/api/campaigns/$CAMPAIGN/exports/$EXPORT/delivery"
        val reasons = listOf("Not delivered: the webhook answered HTTP 503 three times.", "Not confirmed: no answer within 200 seconds.", INTERRUPTED_SENTENCE)

        val standing = client.get(url).bodyAsText().obj().creatives()
        assertEquals(listOf("failed", "notConfirmed", "notConfirmed"), standing.map { it.str("state") })
        assertEquals(reasons, standing.map { it.str("reason") }, "control: while the approval stands the reason is the studio's own")

        for (key in names) app.reviews.removeApproval(CAMPAIGN, key)
        val removed = client.get(url).bodyAsText().obj().creatives()

        assertEquals(listOf("failed", "notConfirmed", "notConfirmed"), removed.map { it.str("state") })
        assertEquals(reasons.map { "$it Its approval was removed since, so Retry will not send it again." }, removed.map { it.str("reason") })
        runBlocking { app.webhookSettings.save(TEST_ADDRESS, TEST_HOOK_KEY) }
        assertError(client.post(url), HttpStatusCode.Conflict, "nothing_to_deliver")
    }

    private fun JsonObject.creatives(): List<JsonObject> = getValue("creatives").jsonArray.map { it.jsonObject }
}
