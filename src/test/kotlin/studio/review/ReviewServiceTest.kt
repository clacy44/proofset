package io.github.clacy44.creative.studio.review

import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.document.SqueezedSlot
import io.github.clacy44.creative.pipeline.model.AdCopy
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES
import io.github.clacy44.creative.studio.SQUARE_ES_PATH
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.builtSquare
import io.github.clacy44.creative.studio.changingLayer
import io.github.clacy44.creative.studio.document
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.layers
import io.github.clacy44.creative.studio.long
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.save
import io.github.clacy44.creative.studio.str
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
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

@Tag("slow")
class ReviewServiceTest {
    @TempDir
    lateinit var dir: Path

    private fun approval(revision: Long, note: String? = null) = "{\"revision\":$revision" + (note?.let { ",\"note\":\"$it\"" } ?: "") + "}"

    private suspend fun HttpClient.cell(): JsonObject =
        getJson("/api/campaigns/$GOLDEN/matrix").getValue("cells").jsonArray.map { it.jsonObject }.first { it.str("key") == SQUARE_ES }

    /** Saves the headline text of the square creative and returns the saved view. */
    private suspend fun HttpClient.say(text: String): JsonObject {
        val view = getJson(SQUARE_ES_PATH)
        val saved = save(SQUARE_ES_PATH, view, view.document().changingLayer("headline") { it.withText("text", text) })
        assertEquals(HttpStatusCode.OK, saved.status, saved.bodyAsText())
        return getJson(SQUARE_ES_PATH)
    }

    @Test
    fun `a prohibited word in the brand's default legal line is blocking in the review of a creative that has no legal line of its own`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        // The campaign has no legal line in Spanish, so the creative draws the brand's default one, which has a word
        // the kit prohibits there.
        val campaign = app.campaigns.require(GOLDEN)
        app.campaigns.write(
            campaign.copy(copy = campaign.copy + ("es-MX" to campaign.copy.getValue("es-MX").copy(legal = null)))
        )
        val brand = app.brands.readBrand("migasol")!!
        app.brands.write("migasol", brand.copy(adCopy = brand.adCopy + ("es-MX" to AdCopy(cta = "Compra ahora", legal = "Oferta gratis mientras duren las existencias."))), app.brands.readMeta("migasol")!!)
        assertEquals(HttpStatusCode.OK, client.build(GOLDEN, listOf(SQUARE_ES)).status)
        val legalLayer = client.getJson(SQUARE_ES_PATH).document().layers().single { it["slot"]?.jsonPrimitive?.content == "legal" }
        assertEquals("Oferta gratis mientras duren las existencias.", legalLayer.str("text"))
        val reviewed = client.postJson("$SQUARE_ES_PATH/review", "").bodyAsText().obj()
        assertEquals("blocking", reviewed.str("worst"))
        val prohibited = reviewed.getValue("outcomes").jsonArray.map { it.jsonObject }.single { it.str("check") == "legal_prohibited_word" && it.str("status") == "blocking" }
        assertEquals(legalLayer.str("id"), prohibited.str("layerId"))
    }

    @Test
    fun `approval of a creative with two things to fix is refused in the plural, with the first of them`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val campaign = app.campaigns.require(GOLDEN)
        app.campaigns.write(
            campaign.copy(copy = campaign.copy + ("es-MX" to campaign.copy.getValue("es-MX").copy(legal = null)))
        )
        val brand = app.brands.readBrand("migasol")!!
        app.brands.write("migasol", brand.copy(adCopy = brand.adCopy + ("es-MX" to AdCopy(cta = "Compra ahora", legal = "Oferta gratis mientras duren las existencias."))), app.brands.readMeta("migasol")!!)
        assertEquals(HttpStatusCode.OK, client.build(GOLDEN, listOf(SQUARE_ES)).status)
        val revision = client.say("Gratis para todos").document().long("revision")
        val reviewed = client.postJson("$SQUARE_ES_PATH/review", "").bodyAsText().obj()
        val blocking = reviewed.getValue("outcomes").jsonArray.map { it.jsonObject }.filter { it.str("status") == "blocking" }
        assertEquals(2, blocking.size, "the headline and the legal line each hold the prohibited word")
        val refused = assertError(
            client.postJson("$SQUARE_ES_PATH/approval", approval(revision)),
            HttpStatusCode.Conflict,
            "blocking_issues"
        )
        assertEquals(
            "This creative has 2 things to fix and cannot be approved yet: ${blocking.first().str("message")}",
            refused.str("message")
        )
        assertEquals(2, refused.getValue("details").jsonObject.getValue("outcomes").jsonArray.size)
    }

    @Test
    fun `approval is refused with a blocking issue and accepted after the fix`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val view = client.builtSquare()
        val revision = view.document().long("revision")
        val review = "$SQUARE_ES_PATH/review"
        val approvalPath = "$SQUARE_ES_PATH/approval"

        // Nothing is approved without a review of exactly that revision.
        assertError(client.get(review), HttpStatusCode.NotFound, "not_found")
        assertError(client.postJson(approvalPath, approval(revision)), HttpStatusCode.Conflict, "not_reviewed")
        assertError(client.postJson(approvalPath, approval(revision + 5)), HttpStatusCode.Conflict, "revision_conflict")

        // A prohibited word in the headline is a blocking legal outcome.
        val bad = client.say("Gratis para todos")
        val badRevision = bad.document().long("revision")
        val reviewed = client.postJson(review, "").bodyAsText().obj()
        assertEquals("blocking", reviewed.str("worst"))
        assertEquals(badRevision, reviewed.long("revision"))
        val legal = reviewed.getValue("outcomes").jsonArray.map { it.jsonObject }.single { it.str("check") == "legal_prohibited_word" && it.str("status") == "blocking" }
        assertEquals("headline", legal.str("layerId"))
        val refused = assertError(
            client.postJson(approvalPath, approval(badRevision)),
            HttpStatusCode.Conflict,
            "blocking_issues"
        )
        val listed = refused.getValue("details").jsonObject.getValue("outcomes").jsonArray.map { it.jsonObject }
        assertTrue(listed.isNotEmpty() && listed.all { it.str("status") == "blocking" } && listed.any { it.str("check") == "legal_prohibited_word" })
        assertEquals("This creative has 1 thing to fix and cannot be approved yet: ${listed.single().str("message")}", refused.str("message"))
        assertFalse(client.cell().getValue("approved").jsonPrimitive.content.toBoolean())

        // Fix it, review the new revision, and the approval is accepted.
        val fixed = client.say("Dale un toque dorado a tus mañanas")
        val fixedRevision = fixed.document().long("revision")
        assertEquals(badRevision + 1, fixedRevision)
        val after = client.postJson(review, "").bodyAsText().obj()
        assertNotEquals("blocking", after.str("worst"), after.toString())
        assertTrue(after.getValue("outcomes").jsonArray.any { it.jsonObject.str("check") == "legal_prohibited_word" && it.jsonObject.str("status") == "pass" }, "a pass is shown, so a reviewer can see why")
        val ok = client.postJson(approvalPath, approval(fixedRevision, "Looks right"))
        assertEquals(HttpStatusCode.OK, ok.status, ok.bodyAsText())
        assertEquals(fixedRevision, ok.bodyAsText().obj().long("revision"))
        assertEquals("Looks right", ok.bodyAsText().obj().str("note"))
        assertTrue(client.cell().getValue("approved").jsonPrimitive.content.toBoolean())
        // Withdrawing it.
        assertEquals(HttpStatusCode.NoContent, client.delete(approvalPath).status)
        assertFalse(client.cell().getValue("approved").jsonPrimitive.content.toBoolean())
        assertEquals(
            HttpStatusCode.NoContent,
            client.delete(approvalPath).status,
            "withdrawing what is not there is not an error"
        )
    }

    @Test
    fun `a stale review does not count, and a change after approval makes the approval stale`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val revision = client.builtSquare().document().long("revision")
        client.postJson("$SQUARE_ES_PATH/review", "")
        assertFalse(client.getJson("$SQUARE_ES_PATH/review").getValue("stale").jsonPrimitive.content.toBoolean())
        assertNotNull(client.cell()["worst"], "the matrix shows the status of the reviewed revision")
        assertEquals(HttpStatusCode.OK, client.postJson("$SQUARE_ES_PATH/approval", approval(revision)).status)

        // An edit: the old result is still there, says it is stale, and the matrix does not show it as the creative's
        // status.
        val edited = client.say("Mañanas doradas con MigaSol")
        val newRevision = edited.document().long("revision")
        assertEquals(revision + 1, newRevision)
        val old = client.getJson("$SQUARE_ES_PATH/review")
        assertEquals(revision, old.long("revision")); assertTrue(
            old.getValue("stale").jsonPrimitive.content.toBoolean()
        )
        val cell = client.cell()
        assertTrue(
            cell["worst"] == null || cell["worst"]!!.jsonPrimitive.content == "null",
            "no status for a revision that was not reviewed: $cell"
        )
        assertFalse(cell.getValue("approved").jsonPrimitive.content.toBoolean())
        assertTrue(cell.getValue("approvalStale").jsonPrimitive.content.toBoolean())
        assertError(
            client.postJson("$SQUARE_ES_PATH/approval", approval(newRevision)),
            HttpStatusCode.Conflict,
            "not_reviewed"
        )
        assertError(
            client.postJson("$SQUARE_ES_PATH/approval", approval(revision)),
            HttpStatusCode.Conflict,
            "revision_conflict"
        )
        client.postJson("$SQUARE_ES_PATH/review", "")
        assertFalse(client.getJson("$SQUARE_ES_PATH/review").getValue("stale").jsonPrimitive.content.toBoolean())
        assertEquals(HttpStatusCode.OK, client.postJson("$SQUARE_ES_PATH/approval", approval(newRevision)).status)
        assertTrue(client.cell().getValue("approved").jsonPrimitive.content.toBoolean())
    }

    @Test
    fun `reviewing a campaign reviews the creatives named, or every creative that exists`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val keys = listOf(SQUARE_ES, "hot-cake-mix/leaderboard/en", "maple-style-syrup/social-square/en")
        client.build(GOLDEN, keys)
        val some = client.postJson("/api/campaigns/$GOLDEN/review", "{\"keys\":[\"${keys[1]}\"]}").bodyAsText().obj()
        assertEquals(listOf(keys[1]), some.getValue("results").jsonArray.map { it.jsonObject.str("key") })
        val all = client.postJson("/api/campaigns/$GOLDEN/review", "{}").bodyAsText().obj()
        assertEquals(keys.sorted(), all.getValue("results").jsonArray.map { it.jsonObject.str("key") }.sorted())
        assertEquals(keys.size, app.documents.keys(GOLDEN).count { app.reviews.readReview(GOLDEN, it)?.revision == app.documents.revision(GOLDEN, it) })
        assertError(client.postJson("/api/campaigns/$GOLDEN/review", "{\"keys\":[\"hot-cake-mix/billboard/en\"]}"), HttpStatusCode.NotFound, "not_found")
        assertError(client.postJson("/api/campaigns/$GOLDEN/review", "{\"keys\":[\"nonsense\"]}"), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.postJson("$SQUARE_ES_PATH/../../nope/x/en/review", ""), HttpStatusCode.NotFound, "not_found")
    }

    @Test
    fun `a squeezed slot is a warning on its layer and does not stop an approval, an omitted slot is information`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val revision = client.builtSquare().document().long("revision")
        val key = DocKey.parse(SQUARE_ES)!!
        val doc = app.documents.read(GOLDEN, key)!!
        val origin = doc.origin!!
        app.documents.write(
            GOLDEN,
            key,
            doc.copy(
                origin = origin.copy(
                    squeezed = listOf(SqueezedSlot("headline", 12.0, 14.0)),
                    dropped = listOf(DroppedSlot("legal", "no room below the button"))
                )
            ),
            revision
        )
        val result = client.postJson("$SQUARE_ES_PATH/review", "").bodyAsText().obj()
        val outcomes = result.getValue("outcomes").jsonArray.map { it.jsonObject }
        val squeezed = outcomes.single { it.str("check") == "text_squeezed" && it.str("status") == "warning" }
        assertEquals("headline", squeezed.str("layerId")); assertTrue(
            squeezed.str("measured").startsWith("12") && squeezed.str("limit").startsWith("14"),
            squeezed.toString()
        )
        assertEquals(
            1,
            outcomes.count { it.str("check") == "text_squeezed" },
            "one outcome, not a copy from the studio as well"
        )
        assertEquals("info", outcomes.single { it.str("check") == "layout_dropped" }.str("status"))
        assertEquals(0, outcomes.count { it.str("check") == "layout_squeezed" })
        assertNotEquals("blocking", result.str("worst"), result.toString())
        assertEquals(HttpStatusCode.OK, client.postJson("$SQUARE_ES_PATH/approval", approval(revision + 1)).status)
    }
}
