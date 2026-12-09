package io.github.clacy44.creative.studio.api

import io.github.clacy44.creative.pipeline.render.LayerMetrics
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES_PATH
import io.github.clacy44.creative.studio.builtSquare
import io.github.clacy44.creative.studio.changingLayer
import io.github.clacy44.creative.studio.decodePng
import io.github.clacy44.creative.studio.document
import io.github.clacy44.creative.studio.getBytes
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.layer
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.save
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.strings
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.with
import io.github.clacy44.creative.studio.withText
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.awt.image.BufferedImage
import java.nio.file.Path
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.io.TempDir

/**
 * The accent line over the studio's routes: the sprite the editor shows, the saved document and the picture of the
 * creative.
 */
class TextAccentRoutesTest {
    @TempDir
    lateinit var dir: Path

    private val accent = buildJsonObject { put("line", "last"); put("color", "#FF0000") }
    private val words = "Dale un toque dorado a tus mañanas de cada día, desde temprano"

    private fun isRed(rgb: Int) = (rgb shr 16 and 0xFF) > 200 && (rgb shr 8 and 0xFF) < 40 && (rgb and 0xFF) < 40

    private fun redPixels(image: BufferedImage): Int {
        var count = 0

        for (y in 0 until image.height) for (x in 0 until image.width) if (image.getRGB(x, y).let { it ushr 24 > 200 && isRed(it) }) count++

        return count
    }

    private fun layerRequest(view: JsonObject, layer: JsonObject): String = buildJsonObject {
        put("locale", "es-MX")
        put("artboard", view.document().getValue("artboard"))
        put("layer", layer)
        put("scale", 1.0)
    }.toString()

    @Test
    fun `the sprite of a headline on several lines carries the accent line, and the same layer without it carries none`() = testApplication {
        application { studioModule(realApp(dir)) }
        val view = client.builtSquare()
        val plain = view.document().layer("headline").withText("text", words)
        val accented = plain.with("accent" to accent)
        val without = client.postJson("/api/campaigns/$GOLDEN/render/layer", layerRequest(view, plain))
        val withAccent = client.postJson("/api/campaigns/$GOLDEN/render/layer", layerRequest(view, accented))
        assertEquals(HttpStatusCode.OK, withAccent.status, withAccent.bodyAsText())
        assertEquals("image/png", withAccent.headers["Content-Type"])
        val metrics = Json.decodeFromString(
            LayerMetrics.serializer(),
            String(Base64.getUrlDecoder().decode(withAccent.headers["X-Layer-Metrics"]!!))
        )
        assertTrue(assertNotNull(metrics.text).lines >= 2, "lines: " + metrics.text.lines)
        val sprite = decodePng(withAccent.bodyAsBytes())
        assertEquals(0, redPixels(decodePng(without.bodyAsBytes())), "the layer without an accent has no red")
        val red = redPixels(sprite)
        assertTrue(red > 100, "red pixels in the sprite with an accent: " + red)
        // The accent is the last line: the red starts below the first line's ink.
        var firstInk = Int.MAX_VALUE
        var firstRed = Int.MAX_VALUE

        for (y in 0 until sprite.height)
            for (x in 0 until sprite.width) {
                val argb = sprite.getRGB(x, y)

                if (argb ushr 24 < 200)
                    continue

                if (isRed(argb))
                    firstRed = minOf(firstRed, y)
                else
                    firstInk = minOf(firstInk, y)
            }

        assertTrue(firstRed > firstInk + metrics.text.fontSize / 2, "red starts at row " + firstRed + ", other ink at " + firstInk)
    }

    @Test
    fun `a saved accent is read back equal, is an override the next build keeps, and shows in the picture of the creative`() = testApplication {
        application { studioModule(realApp(dir)) }
        val view = client.builtSquare()
        val before = redPixels(decodePng(client.getBytes("$SQUARE_ES_PATH/render.png").second))
        val edited = view.document().changingLayer("headline") { it.with("accent" to accent) }
        val saved = client.save(SQUARE_ES_PATH, view, edited)
        assertEquals(HttpStatusCode.OK, saved.status, saved.bodyAsText())
        val reread = client.getJson(SQUARE_ES_PATH).document().layer("headline")
        assertEquals(accent, reread.getValue("accent").jsonObject)
        assertTrue("accent" in reread.strings("overrides"), reread.strings("overrides").toString())
        assertEquals("headline", reread.str("id"))
        val after = redPixels(decodePng(client.getBytes("$SQUARE_ES_PATH/render.png").second))
        assertTrue(after > before + 100, "red pixels in the creative: before " + before + ", after " + after)
    }
}
