package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES
import io.github.clacy44.creative.studio.SQUARE_ES_PATH
import io.github.clacy44.creative.studio.api.withBrandLock
import io.github.clacy44.creative.studio.approvalOf
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.builtSquare
import io.github.clacy44.creative.studio.campaignJson
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.reviewOf
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.io.TempDir

/**
 * F7: every route that meets a campaign whose brand kit is gone answers with a plain sentence (409 or 422), never a
 * 500.
 */
class MissingBrandKitTest {
    @TempDir
    lateinit var dir: Path

    private val key = DocKey("hot-cake-mix", "social-square", "es-MX")

    private suspend fun HttpResponse.assertPlainRefusal(what: String) {
        val text = bodyAsText()
        assertTrue(
            status == HttpStatusCode.Conflict || status == HttpStatusCode.UnprocessableEntity,
            "$what: $status $text"
        )
        val message = text.obj().getValue("error").jsonObject.str("message")
        assertTrue(message.contains("brand kit"), "$what: $message")
        assertTrue(
            !Regex("Exception|\\bat [a-z]+\\.|kotlin|java\\.").containsMatchIn(message),
            "$what: no class names or stack in $message"
        )
    }

    @Test
    fun `a campaign whose brand kit is gone is refused plainly on its matrix, render, review, approval, build, production run, generation, export and save`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.builtSquare()
        app.reviews.writeReview(GOLDEN, key, app.reviewOf(GOLDEN, key, Status.PASS))
        app.reviews.approve(GOLDEN, app.approvalOf(GOLDEN, key))
        val campaign = client.getJson("/api/campaigns/$GOLDEN").getValue("campaign").jsonObject
        // the gap that is left on purpose: a campaign created while its kit was being deleted
        app.brands.delete("migasol")

        // Reading what is stored still works: the matrix and the campaign say the approval does not count.
        assertEquals(HttpStatusCode.OK, client.get("/api/campaigns/$GOLDEN/matrix").status)
        assertEquals(HttpStatusCode.OK, client.get("/api/campaigns/$GOLDEN").status)
        assertEquals(HttpStatusCode.OK, client.get("/api/campaigns").status)
        client.get("$SQUARE_ES_PATH/render.png").assertPlainRefusal("render.png")
        client.get(SQUARE_ES_PATH).assertPlainRefusal("the editor's document")
        client.get("$SQUARE_ES_PATH/download").assertPlainRefusal("download")
        client.postJson("$SQUARE_ES_PATH/review", "{}").assertPlainRefusal("review")
        client.postJson("$SQUARE_ES_PATH/approval", "{\"revision\":1}").assertPlainRefusal("approval")
        client.build(GOLDEN, listOf(SQUARE_ES), mode = "rebuild").assertPlainRefusal("build")
        client.postJson("/api/campaigns/$GOLDEN/produce", "{\"provider\":\"placeholder\"}").assertPlainRefusal(
            "production run"
        )
        client.postJson(
            "/api/campaigns/$GOLDEN/generations",
            "{\"productId\":\"hot-cake-mix\",\"shape\":\"1:1\",\"count\":1,\"provider\":\"placeholder\"}"
        ).assertPlainRefusal("hero generation")
        client.putJson(
            "/api/campaigns/$GOLDEN",
            buildJsonObject { put("baseRevision", campaign.getValue("revision")); put("campaign", campaign) }.toString()
        ).assertPlainRefusal("saving the campaign")
        // An export is a job: it is accepted and then ends FAILED with a sentence, with no creative written.
        val started = client.postJson("/api/campaigns/$GOLDEN/exports", "{\"selection\":\"all\"}")
        assertEquals(HttpStatusCode.Accepted, started.status, started.bodyAsText())
        val job = app.awaitJob(started.bodyAsText().obj().str("jobId"))
        assertEquals("FAILED", job.status.name)
        assertTrue(job.error!!.contains("brand kit"), job.error)
    }

    @Test
    fun `a campaign whose brand kit is gone still shows what is stored, so a stored review reads and the counts say how many creatives are stored, and a duplicate is refused`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        assertEquals(HttpStatusCode.OK, client.build(GOLDEN, null).status)
        val stored = app.documents.keys(GOLDEN).size
        assertTrue(stored >= 2, "the control: several creatives are stored ($stored)")
        app.reviews.writeReview(GOLDEN, key, app.reviewOf(GOLDEN, key, Status.PASS))
        app.reviews.approve(GOLDEN, app.approvalOf(GOLDEN, key))
        fun documents(view: JsonObject) = view
            .getValue("counts")
            .jsonObject
            .getValue("documents")
            .toString()
            .toInt()
        val before = client.getJson("/api/campaigns/$GOLDEN")
        assertEquals(stored, documents(before))
        assertEquals(1, before.getValue("counts").jsonObject.getValue("approved").toString().toInt())
        app.brands.delete("migasol")

        val after = client.getJson("/api/campaigns/$GOLDEN")
        assertEquals(stored, documents(after), "the counts say what is stored, not what can be drawn")
        assertEquals(
            0,
            after.getValue("counts").jsonObject.getValue("approved").toString().toInt(),
            "and an approval does not count without its kit"
        )
        val review = client.get("$SQUARE_ES_PATH/review")
        assertEquals(HttpStatusCode.OK, review.status, review.bodyAsText())
        val body = review.bodyAsText().obj()
        assertEquals("true", body.getValue("stale").toString())
        assertEquals("brandKitChanged", body.str("staleReason"))
        // A creative that does not exist is still not found.
        assertEquals(
            HttpStatusCode.NotFound,
            client.get("/api/campaigns/$GOLDEN/documents/hot-cake-mix/leaderboard/xx-XX/review").status
        )
        // Duplicating it would make one more campaign that can draw nothing.
        val copy = client.postJson(
            "/api/campaigns/$GOLDEN/duplicate",
            "{\"id\":\"golden-copy\",\"name\":\"Golden copy\"}"
        )
        assertEquals(HttpStatusCode.Conflict, copy.status, copy.bodyAsText())
        assertEquals("brand_kit_missing", copy.bodyAsText().obj().getValue("error").jsonObject.str("code"))
        assertTrue(!app.campaigns.exists("golden-copy"), "no campaign was written")
    }

    @Test
    fun `a campaign is not made on a kit while the kit is being deleted, the creating waits for the kit's lock and then finds the kit gone`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val created = CompletableDeferred<HttpResponse>()
        app.workspace.withBrandLock("larkwell") {
            // The deletion is under way (it holds the kit's lock); a campaign is asked for on that kit.
            CoroutineScope(Dispatchers.Default).launch {
                created.complete(client.postJson("/api/campaigns", campaignJson("on-a-dying-kit", "larkwell")))
            }
            withContext(Dispatchers.IO) { Thread.sleep(400) } // real time
            assertTrue(!created.isCompleted, "the creating waits while the kit's lock is held")
            assertTrue(!app.campaigns.exists("on-a-dying-kit"))
            app.brands.delete("larkwell")
        }
        val answer = created.await()
        assertEquals(HttpStatusCode.NotFound, answer.status, answer.bodyAsText())
        assertTrue(!app.campaigns.exists("on-a-dying-kit"), "no campaign refers to the kit that is gone")
    }

    @Test
    fun `deleting a campaign takes its finished jobs with it, and a later campaign under the same id lists none of them`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        assertEquals(
            HttpStatusCode.Created,
            client.postJson("/api/campaigns", campaignJson("short-lived", "larkwell")).status
        )
        app.jobs.put(
            Job(
                id = "job_aaaaaaaaaaaa",
                kind = JobKind.EXPORT,
                campaignId = "short-lived",
                status = JobStatus.SUCCEEDED,
                request = JsonObject(emptyMap()),
                createdAt = "2026-01-01T00:00:00Z"
            )
        )
        assertEquals(1, app.jobs.forCampaign("short-lived").size)
        assertEquals(HttpStatusCode.NoContent, client.delete("/api/campaigns/short-lived").status)
        assertEquals(
            HttpStatusCode.Created,
            client.postJson("/api/campaigns", campaignJson("short-lived", "larkwell")).status
        )
        assertEquals(emptyList(), app.jobs.forCampaign("short-lived"))
        assertEquals("[]", client.get("/api/campaigns/short-lived/jobs").bodyAsText())
    }
}
