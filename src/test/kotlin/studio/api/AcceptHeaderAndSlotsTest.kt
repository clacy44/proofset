package io.github.clacy44.creative.studio.api

import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES_PATH
import io.github.clacy44.creative.studio.builtSquare
import io.github.clacy44.creative.studio.document
import io.github.clacy44.creative.studio.layer
import io.github.clacy44.creative.studio.layerOrNull
import io.github.clacy44.creative.studio.layers
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.save
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.strings
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.withLayers
import io.github.clacy44.creative.studio.withText
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.github.clacy44.creative.studio.testApplication
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.io.TempDir

class AcceptHeaderAndSlotsTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `every error is the JSON envelope whatever the Accept header says`() = testApplication {
        application { studioModule(realApp(dir)) }
        val view = client.builtSquare()
        val broken = view.document().layer("headline").withText("color", "not-a-color")
        val body = buildJsonObject {
            put("locale", "es-MX"); put("artboard", view.document().getValue("artboard")); put("layer", broken); put(
                "scale",
                1.0
            )
        }.toString()
        for (accept in listOf("image/png", "image/*", "text/html", "application/json")) {
            val response = client.post("/api/campaigns/$GOLDEN/render/layer") {
                contentType(ContentType.Application.Json); header(HttpHeaders.Accept, accept); setBody(body)
            }
            assertEquals(
                HttpStatusCode.UnprocessableEntity,
                response.status,
                "Accept $accept: ${response.bodyAsText()}"
            )
            assertTrue(response.headers[HttpHeaders.ContentType]!!.startsWith("application/json"), "Accept $accept")
            assertEquals(
                "invalid",
                response.bodyAsText().obj().getValue("error").let { (it as JsonObject).str("code") }
            )
        }
        // The other kinds of failure too: not found, bad request, and an unknown path.
        for (path in listOf("/api/campaigns/no-such/matrix", "/api/campaigns/NOT_A_SLUG/matrix", "/api/nothing-here", "$SQUARE_ES_PATH/nope/render.png")) {
            val response = client.get(path) { header(HttpHeaders.Accept, "image/png") }
            assertTrue(response.status.value in 400..499, "$path: ${response.status}")
            assertTrue(
                response.headers[HttpHeaders.ContentType]!!.startsWith("application/json"),
                "$path answered ${response.headers[HttpHeaders.ContentType]}"
            )
            assertNotNull(response.bodyAsText().obj()["error"])
        }
    }

    @Test
    fun `a slot that has a layer in the saved document leaves removedSlots, so an undone deletion is not remembered`() = testApplication {
        application { studioModule(realApp(dir)) }
        val view = client.builtSquare()
        val full = view.document()
        val without = full.withLayers(full.layers().filter { it.str("id") != "subheadline" })
        val deleted = client.save(SQUARE_ES_PATH, view, without).bodyAsText().obj()
        assertEquals(listOf("subheadline"), deleted.document().strings("removedSlots"))
        // The person undoes the deletion: the next save has the layer again.
        val back = client.save(SQUARE_ES_PATH, deleted, full)
        assertEquals(HttpStatusCode.OK, back.status, back.bodyAsText())
        val saved = back.bodyAsText().obj().document()
        assertNotNull(saved.layerOrNull("subheadline"))
        assertEquals(emptyList(), saved.strings("removedSlots"))
        // A slot that is still missing stays removed.
        val again = client.save(
            SQUARE_ES_PATH,
            back.bodyAsText().obj(),
            saved.withLayers(saved.layers().filter { it.str("id") != "cta" })
        ).bodyAsText().obj()
        assertEquals(listOf("cta"), again.document().strings("removedSlots"))
        assertNull(again.document().layerOrNull("cta"))
    }
}
