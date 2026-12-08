package io.github.clacy44.creative.studio.api

import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES
import io.github.clacy44.creative.studio.SQUARE_ES_PATH
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.builtSquare
import io.github.clacy44.creative.studio.changingLayer
import io.github.clacy44.creative.studio.decodePng
import io.github.clacy44.creative.studio.deleteOk
import io.github.clacy44.creative.studio.document
import io.github.clacy44.creative.studio.getBytes
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.isPng
import io.github.clacy44.creative.studio.layer
import io.github.clacy44.creative.studio.long
import io.github.clacy44.creative.studio.num
import kotlinx.serialization.json.jsonObject
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.save
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.with
import io.github.clacy44.creative.studio.withNumber
import io.github.clacy44.creative.studio.withText
import io.github.clacy44.creative.pipeline.render.LayerMetrics
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.github.clacy44.creative.studio.testApplication
import java.nio.file.Path
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

@Tag("slow")
class RenderRoutesTest {
    @TempDir
    lateinit var dir: Path

    private fun layerRequest(
        view: JsonObject,
        layer: JsonObject,
        scale: Double = 1.0,
        locale: String = "es-MX"
    ): String =
        buildJsonObject {
            put("locale", locale)
            put("artboard", view.document().getValue("artboard"))
            put("layer", layer)
            put("scale", scale)
        }.toString()

    private fun metricsOf(header: String): LayerMetrics {
        val json = String(Base64.getUrlDecoder().decode(header))
        return Json.decodeFromString(LayerMetrics.serializer(), json)
    }

    @Test
    fun `render png draws the saved creative, answers 304 for its ETag and a new ETag after a save`() = testApplication {
        application { studioModule(realApp(dir)) }
        val view = client.builtSquare()
        val brandRevision = view.long("brandRevision")
        val instance = view.getValue("brandInstance").toString().trim('"').replace("-", "").take(12)
        fun etagShape(revision: Int, scale: String) = Regex(
            "\"$revision-[0-9a-f]{12}-$instance-$brandRevision-$scale\""
        )
        val (response, bytes) = client.getBytes("$SQUARE_ES_PATH/render.png")
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(bytes.isPng())
        val image = decodePng(bytes)
        assertEquals(1080 to 1080, image.width to image.height)
        val etag = response.headers["ETag"]
        assertTrue(
            etagShape(1, "1").matches(etag!!),
            "the ETag holds the revision, the document's hash, the kit's instance and revision and the scale: $etag"
        )
        assertEquals("no-cache", response.headers["Cache-Control"])

        val (notModified, empty) = client.getBytes("$SQUARE_ES_PATH/render.png", ifNoneMatch = etag)
        assertEquals(HttpStatusCode.NotModified, notModified.status)
        assertEquals(0, empty.size)
        assertEquals(etag, notModified.headers["ETag"])

        val (half, halfBytes) = client.getBytes("$SQUARE_ES_PATH/render.png?scale=0.5")
        assertTrue(etagShape(1, "0.5").matches(half.headers["ETag"]!!), half.headers["ETag"])
        assertEquals(540, decodePng(halfBytes).width)

        val moved = view.document().changingLayer("headline") { it.withNumber("x", it.num("x") + 4) }
        client.save(SQUARE_ES_PATH, view, moved)
        val (changed, _) = client.getBytes("$SQUARE_ES_PATH/render.png", ifNoneMatch = etag)
        assertEquals(HttpStatusCode.OK, changed.status, "the old validator no longer matches")
        assertTrue(etagShape(2, "1").matches(changed.headers["ETag"]!!), changed.headers["ETag"])
        assertEquals(
            HttpStatusCode.NotFound,
            client.get("/api/campaigns/$GOLDEN/documents/hot-cake-mix/leaderboard/es-MX/render.png").status
        )
    }

    @Test
    fun `the picture shows the campaign's hero and logo, not placeholders`() = testApplication {
        application { studioModule(realApp(dir)) }
        client.builtSquare()
        val (_, bytes) = client.getBytes("$SQUARE_ES_PATH/render.png")
        val image = decodePng(bytes)
        // The arch window holds the photograph: many distinct colours; a missing image would be a two-colour hatch.
        val colours = HashSet<Int>()
        for (y in 300 until 1000 step 7) for (x in 600 until 1000 step 7) colours += image.getRGB(x, y)
        assertTrue(colours.size > 40, "only ${colours.size} colours in the hero window")
    }

    @Test
    fun `download is the creative at export size under the contract's file name`() = testApplication {
        application { studioModule(realApp(dir)) }
        client.builtSquare()
        val png = client.get("$SQUARE_ES_PATH/download")
        assertEquals(HttpStatusCode.OK, png.status)
        assertTrue(
            png.headers["Content-Disposition"]!!.contains(
                "migasol-golden-mornings_hot-cake-mix_social-square_1080x1080_es-MX.png"
            ),
            png.headers["Content-Disposition"]
        )
        assertEquals("nosniff", png.headers["X-Content-Type-Options"])
        assertTrue(png.bodyAsBytes().isPng())
        val jpeg = client.get("$SQUARE_ES_PATH/download?format=jpeg")
        assertTrue(jpeg.headers["Content-Disposition"]!!.contains("1080x1080_es-MX.jpg"))
        val bytes = jpeg.bodyAsBytes()
        assertEquals(listOf(0xFF.toByte(), 0xD8.toByte()), bytes.take(2))
        assertEquals(1080, decodePng(bytes).width)
    }

    @Test
    fun `render layer returns a PNG whose metrics header decodes, and the server caches it`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val view = client.builtSquare()
        val headline = view.document().layer("headline")
        val body = layerRequest(view, headline, scale = 1.0)
        val first = client.postJson("/api/campaigns/$GOLDEN/render/layer", body)
        assertEquals(HttpStatusCode.OK, first.status, first.bodyAsText())
        assertEquals("image/png", first.headers["Content-Type"])
        val metrics = metricsOf(first.headers["X-Layer-Metrics"]!!)
        assertEquals("headline", metrics.id)
        assertNotNull(metrics.text)
        assertTrue(first.headers["X-Render-Ms"]!!.toLong() >= 0)
        val sprite = decodePng(first.bodyAsBytes())
        assertEquals(metrics.sprite.width.toInt() to metrics.sprite.height.toInt(), sprite.width to sprite.height)
        assertEquals(1, app.renderService.spriteRenders.get())

        val second = client.postJson("/api/campaigns/$GOLDEN/render/layer", body)
        assertEquals(1, app.renderService.spriteRenders.get(), "the same layer is not drawn twice")
        assertEquals(1, app.renderService.spriteHits.get())
        assertContentEquals(first.bodyAsBytes(), second.bodyAsBytes())
        assertEquals(first.headers["X-Layer-Metrics"], second.headers["X-Layer-Metrics"])

        // Unsaved state is drawn as sent, and at scale 0.5 the picture is half the size.
        val edited = headline.withText("text", "Un titular que todavia no se guardo")
        val half = client.postJson("/api/campaigns/$GOLDEN/render/layer", layerRequest(view, edited, scale = 0.5))
        assertEquals(HttpStatusCode.OK, half.status)
        val halfMetrics = metricsOf(half.headers["X-Layer-Metrics"]!!)
        assertNotEquals(metrics.text!!.lineWidths, halfMetrics.text!!.lineWidths)
        assertEquals(Math.round(halfMetrics.sprite.width * 0.5).toInt(), decodePng(half.bodyAsBytes()).width)
    }

    @Test
    fun `render layer draws every kind of layer of a built creative and answers 204 for a group`() = testApplication {
        application { studioModule(realApp(dir)) }
        val view = client.builtSquare()
        for (layer in view.document().getValue("layers").let { (it as kotlinx.serialization.json.JsonArray).map { l -> l.jsonObject } }) {
            val response = client.postJson("/api/campaigns/$GOLDEN/render/layer", layerRequest(view, layer))
            assertEquals(
                HttpStatusCode.OK,
                response.status,
                layer.getValue("id").toString() + ": " + response.bodyAsText()
            )
            assertTrue(response.bodyAsBytes().isPng())
        }
        val group = buildJsonObject {
            put("type", "group"); put("id", "g1"); put("name", "Group"); put("x", 0.0); put("y", 0.0); put("width", 10.0); put("height", 10.0)
        }
        val answer = client.postJson("/api/campaigns/$GOLDEN/render/layer", layerRequest(view, group))
        assertEquals(HttpStatusCode.NoContent, answer.status)
        assertEquals(0, answer.bodyAsBytes().size)
    }

    @Test
    fun `render layer refuses what cannot be drawn`() = testApplication {
        application { studioModule(realApp(dir)) }
        val view = client.builtSquare()
        val headline = view.document().layer("headline")
        val path = "/api/campaigns/$GOLDEN/render/layer"
        // 16 megapixel limit, on the picture that would be made.
        val huge = headline.with("type" to JsonPrimitive("shape"), "shape" to JsonPrimitive("rect")).withNumber("width", 4000.0).withNumber("height", 4000.0)
            .let { JsonObject(it.filterKeys { k -> k in setOf("type", "id", "name", "x", "y", "width", "height", "shape") } + ("fill" to buildJsonObject { put("type", "solid"); put("color", "#FF0000") })) }
        assertError(client.postJson(path, layerRequest(view, huge, scale = 2.0)), HttpStatusCode.PayloadTooLarge, "too_large")
        assertEquals(HttpStatusCode.OK, client.postJson(path, layerRequest(view, huge, scale = 1.0)).status)
        assertError(
            client.postJson(path, layerRequest(view, headline.with("color" to JsonPrimitive("red")))),
            HttpStatusCode.UnprocessableEntity,
            "invalid"
        )
        assertError(
            client.postJson(path, layerRequest(view, headline, scale = 3.0)),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.postJson(path, layerRequest(view, headline, locale = "../x")),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(client.postJson(path, """{"locale":"en"}"""), HttpStatusCode.BadRequest, "bad_request")
        assertError(
            client.postJson("/api/campaigns/no-such-campaign/render/layer", layerRequest(view, headline)),
            HttpStatusCode.NotFound,
            "not_found"
        )
    }

    @Test
    fun `preview draws an unsaved layout, with another template when asked`() = testApplication {
        application { studioModule(realApp(dir)) }
        // Not built yet: a preview needs no document.
        val base = "/api/campaigns/$GOLDEN/preview.png?productId=hot-cake-mix&formatId=social-square&locale=es-MX"
        val (arch, archBytes) = client.getBytes(base)
        assertEquals(HttpStatusCode.OK, arch.status, String(archBytes.take(300).toByteArray()))
        assertTrue(archBytes.isPng())
        assertEquals("no-store", arch.headers["Cache-Control"])
        val (_, orbitBytes) = client.getBytes("$base&templateId=orbit&scale=0.5")
        assertEquals(540, decodePng(orbitBytes).width)
        assertNotEquals(archBytes.toList(), orbitBytes.toList())
        assertError(client.get("$base&templateId=nope"), HttpStatusCode.BadRequest, "bad_request")
        assertError(
            client.get("/api/campaigns/$GOLDEN/preview.png?productId=hot-cake-mix&formatId=social-square"),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.get("/api/campaigns/$GOLDEN/preview.png?productId=ghost&formatId=social-square&locale=en"),
            HttpStatusCode.NotFound,
            "not_found"
        )
        // Nothing was saved by looking.
        assertTrue(
            client.getJson("/api/campaigns/$GOLDEN/matrix").getValue("cells").toString().contains("\"exists\":false")
        )
    }

    @Test
    fun `a creative deleted and built again with another headline has another picture and another ETag, and the old ETag is not answered 304`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.builtSquare()
        val (first, before) = client.getBytes("$SQUARE_ES_PATH/render.png")
        val etag = first.headers["ETag"]!!
        assertEquals(HttpStatusCode.NoContent, client.deleteOk(SQUARE_ES_PATH).status)
        val c = app.campaigns.require(GOLDEN)
        app.campaigns.write(
            c.copy(
                brief = c.brief.copy(
                    translations = c.brief.translations + ("es-MX" to "Un titular completamente distinto de antes")
                )
            )
        )
        val view = client.builtSquare()
        assertEquals(1L, view.document().long("revision"), "revision 1 again, as before")
        val (second, after) = client.getBytes("$SQUARE_ES_PATH/render.png", ifNoneMatch = etag)
        assertEquals(HttpStatusCode.OK, second.status, "the old validator names another picture")
        assertNotEquals(etag, second.headers["ETag"])
        assertTrue(!before.contentEquals(after), "and the picture is the new one")
    }

    @Test
    fun `a kit made again at the same revision gives another ETag and another picture, and the sprite cache does not answer for the kit before`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val view = client.builtSquare()
        val (first, before) = client.getBytes("$SQUARE_ES_PATH/render.png")
        val body = layerRequest(view, view.document().layer("headline"))
        client.postJson("/api/campaigns/$GOLDEN/render/layer", body)
        client.postJson("/api/campaigns/$GOLDEN/render/layer", body)
        assertEquals(1, app.renderService.spriteRenders.get())
        assertEquals(1, app.renderService.spriteHits.get())
        // Another kit with the same id and the same revision number: another instance and another accent colour.
        val meta = app.brands.readMeta("migasol")!!
        app.brands.write(
            "migasol",
            app.brands.readBrand("migasol")!!.copy(accentColor = "#00AA55"),
            meta.copy(instance = "another-kit-instance")
        )
        val (second, after) = client.getBytes("$SQUARE_ES_PATH/render.png", ifNoneMatch = first.headers["ETag"])
        assertEquals(HttpStatusCode.OK, second.status)
        assertNotEquals(first.headers["ETag"], second.headers["ETag"])
        assertTrue(!before.contentEquals(after), "drawn with the new kit")
        client.postJson("/api/campaigns/$GOLDEN/render/layer", body)
        assertEquals(2, app.renderService.spriteRenders.get(), "the sprite was drawn again for the other kit")
    }
}
