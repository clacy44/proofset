package io.github.clacy44.creative.studio.api

import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES
import io.github.clacy44.creative.studio.SQUARE_ES_PATH
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.builtSquare
import io.github.clacy44.creative.studio.changingLayer
import io.github.clacy44.creative.studio.document
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.layer
import io.github.clacy44.creative.studio.long
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.run.awaitJob
import io.github.clacy44.creative.studio.save
import io.github.clacy44.creative.studio.store.DocKey
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.withText
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.io.TempDir

/**
 * S4: a locale in another letter case is the campaign's locale, and everything is kept under the campaign's spelling.
 */
class LocaleCaseTest {
    @TempDir
    lateinit var dir: Path

    private val cased = "/api/campaigns/$GOLDEN/documents/hot-cake-mix/social-square/ES-mx"
    private val key = DocKey("hot-cake-mix", "social-square", "es-MX")
    private val missing = "This campaign has no \"xx\" version."

    @Test
    fun `every creative route takes the locale in another letter case and keeps the campaign's spelling`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.builtSquare()
        val view = client.getJson(cased)
        assertEquals(client.getJson(SQUARE_ES_PATH), view, "the same creative")
        val saved = client.save(
            cased,
            view,
            view.document().changingLayer("headline") { it.withText("text", "Mañanas doradas") }
        )
        assertEquals(HttpStatusCode.OK, saved.status, saved.bodyAsText())
        assertEquals(2L, app.documents.revision(GOLDEN, key))
        val review = client.postJson("$cased/review", "").bodyAsText().obj()
        assertEquals(SQUARE_ES, review.str("key"), "the stored key is the campaign's spelling")
        assertNotNull(app.reviews.readReview(GOLDEN, key))
        assertEquals(SQUARE_ES, client.getJson("$cased/review").str("key"))
        assertEquals(HttpStatusCode.OK, client.postJson("$cased/approval", "{\"revision\":2}").status)
        assertEquals(listOf(SQUARE_ES), app.reviews.approvals(GOLDEN).keys.toList())
        // A sprite and a preview for the creative as the editor draws it.
        val layer = view.document().layer("headline")
        val sprite = client.postJson("/api/campaigns/$GOLDEN/render/layer", buildJsonObject {
            put("locale", "ES-MX"); put("artboard", view.document().getValue("artboard")); put("layer", layer); put(
                "scale",
                1.0
            )
        }.toString())
        assertEquals(HttpStatusCode.OK, sprite.status, sprite.bodyAsText())
        val preview = client.get(
            "/api/campaigns/$GOLDEN/preview.png?productId=hot-cake-mix&formatId=social-square&locale=es-mx"
        )
        assertEquals(HttpStatusCode.OK, preview.status)
        // Deleting under the other spelling removes the creative and its review and approval.
        assertEquals(HttpStatusCode.NoContent, client.delete(cased).status)
        assertEquals(null, app.documents.read(GOLDEN, key))
        assertEquals(null, app.reviews.readReview(GOLDEN, key))
        assertTrue(app.reviews.approvals(GOLDEN).isEmpty())
    }

    @Test
    fun `keys inside build, review and export requests are taken in any letter case and answered in the campaign's spelling`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val built = client.build(GOLDEN, listOf("hot-cake-mix/social-square/ES-MX"))
        assertEquals(HttpStatusCode.OK, built.status, built.bodyAsText())
        assertEquals(
            listOf(SQUARE_ES),
            built.bodyAsText().obj().getValue("built").jsonArray.map { it.toString().trim('"') }
        )
        assertEquals(listOf(key), app.documents.keys(GOLDEN))
        val reviewed = client.postJson(
            "/api/campaigns/$GOLDEN/review",
            "{\"keys\":[\"hot-cake-mix/social-square/es-mx\"]}"
        )
        assertEquals(HttpStatusCode.OK, reviewed.status, reviewed.bodyAsText())
        assertEquals(
            listOf(SQUARE_ES),
            reviewed.bodyAsText().obj().getValue("results").jsonArray.map { it.jsonObject.str("key") }
        )
        val export = client.postJson(
            "/api/campaigns/$GOLDEN/exports",
            "{\"selection\":\"keys\",\"keys\":[\"hot-cake-mix/social-square/ES-mx\"]}"
        )
        assertEquals(HttpStatusCode.Accepted, export.status, export.bodyAsText())
        app.awaitJob(export.bodyAsText().obj().str("jobId"))
        val exportId = app.jobRunner.find(export.bodyAsText().obj().str("jobId"))!!.result!!.str("exportId")
        val items = client.getJson("/api/campaigns/$GOLDEN/exports/$exportId").getValue("items").jsonArray.map { it.jsonObject.str("key") }
        assertEquals(listOf(SQUARE_ES), items, "the record names the creative as the campaign spells it")
    }

    @Test
    fun `a locale the campaign does not have is a 404 in the build route's words, on every route`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.builtSquare()
        val base = "/api/campaigns/$GOLDEN/documents/hot-cake-mix/social-square/xx"
        for (response in listOf(client.get(base), client.get("$base/review"), client.postJson("$base/review", ""), client.postJson("$base/approval", "{\"revision\":1}"), client.delete(base), client.delete("$base/approval"))) {
            val error = assertError(response, HttpStatusCode.NotFound, "not_found")
            assertEquals(missing, error.str("message"))
        }
        assertEquals(missing, assertError(client.build(GOLDEN, listOf("hot-cake-mix/social-square/xx")), HttpStatusCode.NotFound, "not_found").str("message"))
        assertEquals(missing, assertError(client.postJson("/api/campaigns/$GOLDEN/review", "{\"keys\":[\"hot-cake-mix/social-square/xx\"]}"), HttpStatusCode.NotFound, "not_found").str("message"))
        assertEquals(missing, assertError(client.postJson("/api/campaigns/$GOLDEN/exports", "{\"selection\":\"keys\",\"keys\":[\"hot-cake-mix/social-square/xx\"]}"), HttpStatusCode.NotFound, "not_found").str("message"))
        assertEquals(missing, assertError(client.get("/api/campaigns/$GOLDEN/preview.png?productId=hot-cake-mix&formatId=social-square&locale=xx"), HttpStatusCode.NotFound, "not_found").str("message"))
        assertEquals(listOf(key), app.documents.keys(GOLDEN), "nothing was made under the wrong name")
    }
}
