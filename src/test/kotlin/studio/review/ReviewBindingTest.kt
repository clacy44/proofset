package io.github.clacy44.creative.studio.review

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES
import io.github.clacy44.creative.studio.SQUARE_ES_PATH
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.brand.model.BrandView
import io.github.clacy44.creative.studio.brand.model.UpdateBrandRequest
import io.github.clacy44.creative.studio.brand.model.seal
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.builtSquare
import io.github.clacy44.creative.studio.changingLayer
import io.github.clacy44.creative.studio.document
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.layer
import io.github.clacy44.creative.studio.long
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.review.model.Approval
import io.github.clacy44.creative.studio.review.model.ReviewResult
import io.github.clacy44.creative.studio.reviewOf
import io.github.clacy44.creative.studio.save
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.withText
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * S2: a review and an approval hold for the creative as it is now (its saved bytes and its brand kit), not for its
 * revision number alone.
 */
@Tag("slow")
class ReviewBindingTest {
    @TempDir
    lateinit var dir: Path

    private val approvedExport = "/api/campaigns/$GOLDEN/exports"
    private val key = DocKey("hot-cake-mix", "social-square", "es-MX")

    private suspend fun HttpClient.cell(): JsonObject =
        getJson("/api/campaigns/$GOLDEN/matrix").getValue("cells").jsonArray.map { it.jsonObject }.first { it.str("key") == SQUARE_ES }

    private suspend fun HttpClient.approveCurrent(note: String? = null): Long {
        val revision = getJson(SQUARE_ES_PATH).document().long("revision")
        assertEquals(HttpStatusCode.OK, postJson("$SQUARE_ES_PATH/review", "").status)
        val body = "{\"revision\":$revision" + (note?.let { ",\"note\":\"$it\"" } ?: "") + "}"
        val answer = postJson("$SQUARE_ES_PATH/approval", body)
        assertEquals(HttpStatusCode.OK, answer.status, answer.bodyAsText())
        return revision
    }

    /** Saves the brand kit with [word] added to its prohibited words, as the editor does. */
    private suspend fun HttpClient.prohibit(word: String) {
        val view = studioJson.decodeFromString(BrandView.serializer(), get("/api/brands/migasol").bodyAsText())
        val request = UpdateBrandRequest(
            view.meta.revision,
            view.brand.copy(prohibitedWords = view.brand.prohibitedWords + word),
            view.meta
        )
        val saved = putJson("/api/brands/migasol", studioJson.encodeToString(UpdateBrandRequest.serializer(), request))
        assertEquals(HttpStatusCode.OK, saved.status, saved.bodyAsText())
    }

    @Test
    fun `a brand kit saved after an approval takes the approval and the review's standing away, and the approved export has nothing to take`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val headline = client.builtSquare().document().layer("headline").str("text")
        val word = headline.split(Regex("[^\\p{L}]+")).first { it.length >= 4 }.lowercase()
        val revision = client.approveCurrent("Looks right")
        assertTrue(client.cell().getValue("approved").jsonPrimitive.content.toBoolean())
        val exported = client.postJson(approvedExport, "{\"selection\":\"approved\"}")
        assertEquals(HttpStatusCode.Accepted, exported.status, exported.bodyAsText())
        app.awaitJob(exported.bodyAsText().obj().str("jobId"))

        client.prohibit(word)

        val cell = client.cell()
        assertFalse(cell.getValue("approved").jsonPrimitive.content.toBoolean(), cell.toString())
        assertTrue(cell.getValue("approvalStale").jsonPrimitive.content.toBoolean(), cell.toString())
        assertTrue(
            cell["worst"] == null || cell["worst"] is JsonNull,
            "no status is shown for a result that was drawn for another brand kit: $cell"
        )
        val review = client.getJson("$SQUARE_ES_PATH/review")
        assertTrue(review.getValue("stale").jsonPrimitive.content.toBoolean())
        assertEquals("brandKitChanged", review.str("staleReason"))
        assertEquals(revision, review.long("revision"), "the creative itself did not change")
        assertTrue(
            review["approval"] == null || review["approval"] is JsonNull,
            "an approval that no longer counts is not shown"
        )
        assertError(
            client.postJson(approvedExport, "{\"selection\":\"approved\"}"),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.postJson("$SQUARE_ES_PATH/approval", "{\"revision\":$revision}"),
            HttpStatusCode.Conflict,
            "not_reviewed"
        )
        // A new review draws it with the new kit: the headline now holds a prohibited word, so it cannot be approved.
        val again = client.postJson("$SQUARE_ES_PATH/review", "").bodyAsText().obj()
        assertEquals("blocking", again.str("worst"))
        assertFalse(again.getValue("stale").jsonPrimitive.content.toBoolean())
    }

    @Test
    fun `a creative that was edited and whose brand kit was saved is stale because of the creative`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.builtSquare()
        client.approveCurrent()
        client.prohibit("zzzz")
        val view = client.getJson(SQUARE_ES_PATH)
        client.save(
            SQUARE_ES_PATH,
            view,
            view.document().changingLayer("headline") { it.withText("text", "Mañanas doradas") }
        )
        assertEquals("creativeChanged", client.getJson("$SQUARE_ES_PATH/review").str("staleReason"))
    }

    @Test
    fun `a creative that is deleted and built again is not approved, and the approved export has nothing to take`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.builtSquare()
        client.approveCurrent()
        assertTrue(client.cell().getValue("approved").jsonPrimitive.content.toBoolean())
        // The delete is asked for with another spelling of the locale; it takes the review and the approval of the
        // creative all the same.
        assertEquals(
            HttpStatusCode.NoContent,
            client.delete("/api/campaigns/$GOLDEN/documents/hot-cake-mix/social-square/ES-mx").status
        )
        assertNull(app.reviews.readReview(GOLDEN, key))
        assertTrue(app.reviews.approvals(GOLDEN).isEmpty(), "the approval went with the creative")
        assertEquals(HttpStatusCode.OK, client.build(GOLDEN, listOf(SQUARE_ES)).status)
        val cell = client.cell()
        assertFalse(cell.getValue("approved").jsonPrimitive.content.toBoolean(), cell.toString())
        assertFalse(cell.getValue("approvalStale").jsonPrimitive.content.toBoolean(), cell.toString())
        assertError(
            client.postJson(approvedExport, "{\"selection\":\"approved\"}"),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(client.get("$SQUARE_ES_PATH/review"), HttpStatusCode.NotFound, "not_found")
    }

    @Test
    fun `a result or approval stored without the binding does not count`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.builtSquare()
        val doc = app.documents.read(GOLDEN, key)!!
        app.reviews.writeReview(
            GOLDEN,
            key,
            ReviewResult(
                SQUARE_ES,
                doc.revision,
                "2026-01-01T00:00:00Z",
                Status.PASS,
                emptyList()
            )
        )
        app.reviews.approve(
            GOLDEN,
            Approval(SQUARE_ES, doc.revision, "2026-01-01T00:00:00Z")
        )
        val cell = client.cell()
        assertFalse(cell.getValue("approved").jsonPrimitive.content.toBoolean())
        assertTrue(cell["worst"] == null || cell["worst"] is JsonNull)
        assertTrue(client.getJson("$SQUARE_ES_PATH/review").getValue("stale").jsonPrimitive.content.toBoolean())
        assertError(
            client.postJson(approvedExport, "{\"selection\":\"approved\"}"),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
    }

    @Test
    fun `a result carries its approval, the date and the note, only while the approval counts`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.builtSquare()
        val revision = client.approveCurrent("Looks right")
        for (review in listOf(client.getJson("$SQUARE_ES_PATH/review"), client.postJson("$SQUARE_ES_PATH/review", "").bodyAsText().obj())) {
            val approval = review.getValue("approval").jsonObject
            assertEquals(setOf("revision", "approvedAt", "note"), approval.keys)
            assertEquals(revision, approval.long("revision"))
            assertEquals("Looks right", approval.str("note"))
            assertTrue(approval.str("approvedAt").endsWith("Z"), approval.toString())
        }
        // Without a note the field is absent, and a withdrawn approval is absent altogether.
        client.delete("$SQUARE_ES_PATH/approval")
        assertNull(client.getJson("$SQUARE_ES_PATH/review")["approval"])
        client.approveCurrent()
        assertEquals(
            setOf("revision", "approvedAt"),
            client.getJson("$SQUARE_ES_PATH/review").getValue("approval").jsonObject.keys
        )
    }

    @Test
    fun `the reviews of a campaign are read in one request, as stored, with no check run again`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.build(GOLDEN, listOf(SQUARE_ES, "hot-cake-mix/social-square/en", "hot-cake-mix/leaderboard/es-MX"))
        assertEquals(
            emptyList(),
            client.getJson("/api/campaigns/$GOLDEN/reviews").getValue("results").jsonArray.toList(),
            "nothing is reviewed yet"
        )
        // A result with a time nothing could make up now: it comes back with that time, so the checks were not run
        // again.
        val en = DocKey("hot-cake-mix", "social-square", "en")
        app.reviews.writeReview(GOLDEN, en, app.reviewOf(GOLDEN, en, Status.WARNING))
        client.postJson("$SQUARE_ES_PATH/review", "")
        client.approveCurrent("fine")
        val before = app.reviews.readReview(GOLDEN, key)!!.reviewedAt
        val results = client
            .getJson("/api/campaigns/$GOLDEN/reviews")
            .getValue("results")
            .jsonArray
            .map { it.jsonObject }
            .associateBy { it.str("key") }
        assertEquals(setOf(SQUARE_ES, en.toString()), results.keys, "the creative with no stored result is absent")
        assertEquals("2026-01-01T00:00:00Z", results.getValue(en.toString()).str("reviewedAt"))
        assertEquals(before, results.getValue(SQUARE_ES).str("reviewedAt"))
        assertFalse(results.getValue(SQUARE_ES).getValue("stale").jsonPrimitive.content.toBoolean())
        assertEquals("fine", results.getValue(SQUARE_ES).getValue("approval").jsonObject.str("note"))
        assertNull(results.getValue(en.toString())["approval"])
        // A change is shown at read time.
        client.prohibit("zzzz")
        val stale = client.getJson("/api/campaigns/$GOLDEN/reviews").getValue("results").jsonArray.map { it.jsonObject }
        assertTrue(stale.all { it.getValue("stale").jsonPrimitive.content.toBoolean() && it.str("staleReason") == "brandKitChanged" }, stale.toString())
        assertTrue(stale.all { it["approval"] == null })
        assertError(client.get("/api/campaigns/no-such/reviews"), HttpStatusCode.NotFound, "not_found")
    }

    @Test
    fun `a brand kit sent back as it was read changes nothing, so approvals and reviews still count, a field nothing draws moves only the revision, and a drawn one the seal too`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.builtSquare()
        client.approveCurrent("Looks right")
        val view = studioJson.decodeFromString(BrandView.serializer(), client.get("/api/brands/migasol").bodyAsText())
        val unchanged = UpdateBrandRequest(view.meta.revision, view.brand, view.meta)
        val sent = client.putJson(
            "/api/brands/migasol",
            studioJson.encodeToString(UpdateBrandRequest.serializer(), unchanged)
        )
        assertEquals(HttpStatusCode.OK, sent.status, sent.bodyAsText())
        assertEquals(view.meta.revision, app.brands.readMeta("migasol")!!.revision, "the revision did not move")
        assertEquals(view.meta.updatedAt, app.brands.readMeta("migasol")!!.updatedAt, "nothing was written")
        assertTrue(
            client.cell().getValue("approved").jsonPrimitive.content.toBoolean(),
            "the approval still counts in the matrix"
        )
        assertEquals(
            1L,
            client.getJson("/api/campaigns/$GOLDEN").getValue("counts").jsonObject.long("approved"),
            "and in the campaign's counts"
        )
        assertFalse(client.getJson("$SQUARE_ES_PATH/review").getValue("stale").jsonPrimitive.content.toBoolean())
        // A save that changes a field nothing draws or reviews moves the revision and not the seal: the approval still
        // counts.
        val styled = UpdateBrandRequest(
            view.meta.revision,
            view.brand.copy(imageStyle = view.brand.imageStyle + ", one more word"),
            view.meta
        )
        assertEquals(
            HttpStatusCode.OK,
            client
                .putJson("/api/brands/migasol", studioJson.encodeToString(UpdateBrandRequest.serializer(), styled))
                .status
        )
        assertEquals(view.meta.revision + 1, app.brands.readMeta("migasol")!!.revision)
        assertEquals(view.meta.seal, app.brands.readMeta("migasol")!!.seal, "the seal did not move")
        assertTrue(client.cell().getValue("approved").jsonPrimitive.content.toBoolean())
        assertEquals(1L, client.getJson("/api/campaigns/$GOLDEN").getValue("counts").jsonObject.long("approved"))
        // A save that changes a field that is drawn moves both, and takes the approval away.
        val now = studioJson.decodeFromString(BrandView.serializer(), client.get("/api/brands/migasol").bodyAsText())
        val changed = UpdateBrandRequest(now.meta.revision, now.brand.copy(accentColor = "#00AA55"), now.meta)
        assertEquals(
            HttpStatusCode.OK,
            client
                .putJson("/api/brands/migasol", studioJson.encodeToString(UpdateBrandRequest.serializer(), changed))
                .status
        )
        assertEquals(now.meta.revision + 1, app.brands.readMeta("migasol")!!.revision)
        assertEquals(now.meta.seal + 1, app.brands.readMeta("migasol")!!.seal)
        assertFalse(client.cell().getValue("approved").jsonPrimitive.content.toBoolean())
        assertEquals(0L, client.getJson("/api/campaigns/$GOLDEN").getValue("counts").jsonObject.long("approved"))
    }

    @Test
    fun `a review drawn with an older brand kit that finishes last does not replace a newer one, and is reported as stale`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.builtSquare()
        // While the review is being drawn the brand kit is saved and a review sealed with the new kit is stored.
        app.reviewService.beforeStoring = {
            val meta = app.brands.readMeta("migasol")!!
            app.brands.write(
                "migasol",
                app.brands.readBrand("migasol")!!,
                meta.copy(revision = meta.revision + 1, sealRevision = meta.seal + 1)
            )
            app.reviews.writeReview(GOLDEN, key, app.reviewOf(GOLDEN, key, Status.WARNING))
        }
        val answer = client.postJson("$SQUARE_ES_PATH/review", "").bodyAsText().obj()
        assertTrue(answer.getValue("stale").jsonPrimitive.content.toBoolean(), answer.toString())
        assertEquals("brandKitChanged", answer.str("staleReason"))
        val stored = app.reviews.readReview(GOLDEN, key)!!
        assertEquals("2026-01-01T00:00:00Z", stored.reviewedAt, "the newer review was not replaced")
        assertEquals(Status.WARNING, stored.worst)
    }
}
