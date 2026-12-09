package io.github.clacy44.creative.studio.review

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.approvalOf
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.reviewOf
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.HttpClient
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * F1: a review and an approval are sealed to the brand kit's instance as well as its revision; every kit starts at
 * revision 0.
 */
@Tag("slow")
class BrandInstanceTest {
    @TempDir
    lateinit var dir: Path

    private val key = DocKey("hot-cake-mix", "social-square", "es-MX")
    private val exports = "/api/campaigns/$GOLDEN/exports"

    private suspend fun HttpClient.approvedCreative(app: StudioApp) {
        assertEquals(HttpStatusCode.OK, build(GOLDEN, listOf(SQUARE_ES)).status)
        app.reviews.writeReview(GOLDEN, key, app.reviewOf(GOLDEN, key, Status.PASS))
        app.reviews.approve(GOLDEN, app.approvalOf(GOLDEN, key))
        assertCounts(app, counts = true)
    }

    private suspend fun exportItem(client: HttpClient, app: StudioApp, selection: String): JsonObject {
        val started = client.postJson(exports, "{\"selection\":\"$selection\"}")
        assertEquals(HttpStatusCode.Accepted, started.status, started.bodyAsText())
        val job = app.awaitJob(started.bodyAsText().obj().str("jobId"))
        val manifest = withContext(Dispatchers.IO) { Files.readString(app.workspace.exportDir(GOLDEN, job.result!!.str("exportId")).resolve("manifest.json")) }
            .obj()
        return manifest.getValue("items").jsonArray.single().jsonObject
    }

    /**
     * What every reader says about the approval of the creative: the matrix, the counts, the review, and the
     * approved-only export.
     */
    private suspend fun HttpClient.assertCounts(app: StudioApp, counts: Boolean) {
        val cell = getJson("/api/campaigns/$GOLDEN/matrix").getValue("cells").jsonArray.map { it.jsonObject }.first { it.str("key") == SQUARE_ES }
        assertEquals(counts, cell.getValue("approved").jsonPrimitive.boolean, "the matrix")
        assertEquals(
            !counts,
            cell.getValue("approvalStale").jsonPrimitive.boolean,
            "the matrix says the approval is stale"
        )
        val view = getJson("/api/campaigns/$GOLDEN")
        assertEquals(if (counts) 1 else 0, view.getValue("counts").jsonObject.getValue("approved").jsonPrimitive.int, "the campaign's counts")
        val review = getJson("/api/campaigns/$GOLDEN/documents/$SQUARE_ES/review")
        assertEquals(!counts, review.getValue("stale").jsonPrimitive.boolean, "the review")
        assertEquals(
            counts,
            review["approval"] != null && review["approval"] !is JsonNull,
            "the review carries the approval only while it counts"
        )
        if (!counts) assertEquals("brandKitChanged", review.str("staleReason"))
        if (counts) {
            assertEquals("true", exportItem(this, app, "approved").getValue("approved").toString())
        } else {
            assertError(postJson(exports, "{\"selection\":\"approved\"}"), HttpStatusCode.BadRequest, "bad_request")
            val all = exportItem(this, app, "all")
            assertEquals(
                "false",
                all.getValue("approved").toString(),
                "the manifest does not mark the picture approved"
            )
            assertEquals("not reviewed", all.str("review"), "and carries no review of an earlier kit")
        }
    }

    @Test
    fun `a kit has an instance from the day it is created, seeded or not, and a kit file without one is given one when the workspace is opened, never by a read`() {
        val app = realApp(dir)
        val instances = app.brands.ids().map { app.brands.readMeta(it)!!.instance }
        assertTrue(instances.isNotEmpty() && instances.all { it.isNotBlank() }, instances.toString())
        assertEquals(instances.size, instances.toSet().size, "no two kits share one")
        val kit = app.workspace.resolve("brands", "migasol", "kit.json")
        val given = app.brands.readMeta("migasol")!!.instance
        val withoutIt = Files.readString(kit).replace(Regex("\\s*\"instance\"\\s*:\\s*\"[^\"]*\"\\s*,?"), "")
        assertFalse(withoutIt.contains("instance"), withoutIt)
        Files.writeString(kit, withoutIt)
        // A read gives none and writes nothing.
        assertEquals("", app.brands.readMeta("migasol")!!.instance)
        app.brands.readPair("migasol")
        assertEquals(withoutIt, Files.readString(kit), "reading the kit did not change its file")
        // Opening the workspace gives it one, once.
        val reopened = realApp(dir)
        val first = reopened.brands.readMeta("migasol")!!.instance
        assertTrue(first.isNotBlank() && first != given, "a new one was given")
        assertEquals(first, realApp(dir).brands.readMeta("migasol")!!.instance, "and it stays")
        assertTrue(Files.readString(kit).contains(first), "it was written to kit.json")
    }

    @Test
    fun `a campaign whose kit file is another kit at the same revision does not keep the approval`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.approvedCreative(app)
        assertEquals(
            app.brands.readMeta("migasol")!!.revision,
            app.brands.readMeta("larkwell")!!.revision,
            "both kits are at revision 0"
        )
        // The campaign update route no longer allows this, so the campaign file is written directly.
        app.campaigns.write(app.campaigns.require(GOLDEN).copy(brandId = "larkwell"))
        client.assertCounts(app, counts = false)
    }

    @Test
    fun `a kit deleted and created again under the same id is another kit, and the approval does not count for it`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.approvedCreative(app)
        val view = client.getJson("/api/brands/migasol")
        val before = view.getValue("meta").jsonObject.str("instance")
        app.brands.delete("migasol") // the route refuses while a campaign uses it; the store does not
        val body = buildJsonObject {
            put("id", "migasol")
            put("brand", JsonObject(view.getValue("brand").jsonObject + mapOf("name" to JsonPrimitive("Migasol again"), "accentColor" to JsonPrimitive("#00AA55"))))
            put("meta", view.getValue("meta"))
        }.toString()
        val created = client.postJson("/api/brands", body)
        assertEquals(HttpStatusCode.Created, created.status, created.bodyAsText())
        val after = created.bodyAsText().obj().getValue("meta").jsonObject
        assertEquals(0, after.getValue("revision").jsonPrimitive.int, "revision 0 again")
        assertNotEquals(before, after.str("instance"), "but another kit")
        client.assertCounts(app, counts = false)
    }

    @Test
    fun `a campaign keeps the kit it was made with, and the update route says so`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val campaign = client.getJson("/api/campaigns/$GOLDEN").getValue("campaign").jsonObject
        val body = buildJsonObject {
            put("baseRevision", campaign.getValue("revision"))
            put("campaign", JsonObject(campaign + ("brandId" to JsonPrimitive("larkwell"))))
        }.toString()
        val refused = client.put("/api/campaigns/$GOLDEN") { contentType(ContentType.Application.Json); setBody(body) }
        val error = assertError(refused, HttpStatusCode.Conflict, "conflict")
        assertTrue(
            error.getValue("message").toString().contains("brand kit cannot be changed after it is created"),
            error.toString()
        )
        assertEquals("migasol", app.campaigns.require(GOLDEN).brandId)
        // The same body with the kit it has is an ordinary save.
        val same = client.put("/api/campaigns/$GOLDEN") { contentType(ContentType.Application.Json); setBody(buildJsonObject { put("baseRevision", campaign.getValue("revision")); put("campaign", campaign) }.toString()) }
        assertEquals(HttpStatusCode.OK, same.status, same.bodyAsText())
    }

    @Test
    fun `a review and an approval stored without the kit instance count for nothing, and the reason is the brand kit`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.approvedCreative(app)
        app.reviews.writeReview(GOLDEN, key, app.reviewOf(GOLDEN, key, Status.PASS).copy(brandInstance = null))
        app.reviews.approve(GOLDEN, app.approvalOf(GOLDEN, key).copy(brandInstance = null))
        client.assertCounts(app, counts = false)
    }
}
