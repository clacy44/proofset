package io.github.clacy44.creative.studio.run

import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES
import io.github.clacy44.creative.studio.SQUARE_ES_PATH
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.changingLayer
import io.github.clacy44.creative.studio.document
import io.github.clacy44.creative.studio.getBytes
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.layer
import io.github.clacy44.creative.studio.long
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.save
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.store.DocKey
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.with
import io.github.clacy44.creative.studio.withText
import io.github.clacy44.creative.studio.strings
import io.ktor.client.HttpClient
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.io.TempDir

/**
 * What a saved change to a brand kit does to the creatives that exist (R7). A creative keeps brand colours as
 * references ("brand:accent"), so a colour change reaches its picture with nothing to rebuild; a font change does not,
 * because the weight a face is drawn in and the width of a button are written into the document when it is built, so
 * the kit's save lays the brand's creatives out again, as a logo change does, keeping what was edited by hand.
 */
class BrandKitChangeTest {
    @TempDir
    lateinit var dir: Path

    private val square = DocKey.parse(SQUARE_ES)!!
    private val english = DocKey.parse("hot-cake-mix/social-square/en")!!

    /** PUT /api/brands/migasol with the kit as stored, its brand part changed by [change]. */
    private suspend fun HttpClient.changeKit(change: (JsonObject) -> JsonObject) {
        val view = getJson("/api/brands/migasol")
        val meta = view.getValue("meta").jsonObject
        val body = JsonObject(
            mapOf(
                "baseRevision" to meta.getValue("revision"),
                "brand" to change(view.getValue("brand").jsonObject),
                "meta" to meta
            )
        ).toString()
        val saved = putJson("/api/brands/migasol", body)
        assertEquals(HttpStatusCode.OK, saved.status, saved.bodyAsText())
    }

    private fun typography(display: String, displayWeight: Int, text: String, textWeight: Int): JsonObject = JsonObject(
        mapOf(
            "display" to JsonObject(mapOf("family" to JsonPrimitive(display), "weight" to JsonPrimitive(displayWeight))),
            "text" to JsonObject(mapOf("family" to JsonPrimitive(text), "weight" to JsonPrimitive(textWeight)))
        )
    )

    @Test
    fun `a kit's colour change reaches the picture of an existing creative and leaves its document as it was, so a rebuild finds nothing to change`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.build(GOLDEN, listOf(SQUARE_ES))
        val documentBefore = client.getJson(SQUARE_ES_PATH).document()
        val (first, pictureBefore) = client.getBytes("$SQUARE_ES_PATH/render.png")
        assertEquals(
            "brand:accent",
            documentBefore.layer("sun").getValue("fill").jsonObject.str("color"),
            "the document names the brand colour, not its value"
        )

        client.changeKit { brand ->
            val colors = brand
                .getValue("colors")
                .jsonObject
                .with("primary" to JsonPrimitive("#112233"), "secondary" to JsonPrimitive("#335577"))
            brand.with("accentColor" to JsonPrimitive("#00AA55"), "colors" to colors)
        }

        val documentAfter = client.getJson(SQUARE_ES_PATH).document()
        assertEquals(
            documentBefore,
            documentAfter,
            "the creative's document is what it was, and revision ${documentAfter.long("revision")} is the one it had"
        )
        val (second, pictureAfter) = client.getBytes("$SQUARE_ES_PATH/render.png")
        assertNotEquals(first.headers["ETag"], second.headers["ETag"])
        assertTrue(!pictureBefore.contentEquals(pictureAfter), "the picture is drawn in the new colours")
        app.documentService.rebuildKeys(app.campaigns.require(GOLDEN), listOf(square))
        assertEquals(
            1L,
            app.documents.read(GOLDEN, square)!!.revision,
            "a manual rebuild after the colour change writes nothing"
        )
    }

    @Test
    fun `a kit's font change reaches the document and the picture of existing creatives with no manual rebuild, and a rebuild after it finds nothing to change`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.build(GOLDEN, listOf(SQUARE_ES, english.toString()))
        val before = client.getJson(SQUARE_ES_PATH).document()
        val (_, pictureBefore) = client.getBytes("$SQUARE_ES_PATH/render.png")
        assertEquals(
            800L,
            before.layer("headline").getValue("font").jsonObject.long("weight"),
            "the headline is built in the kit's display weight"
        )

        // Oswald has no weight 800 and Inter's text weight is another: the weights written into the creative move with
        // the kit's faces.
        client.changeKit { it.with("typography" to typography("Oswald", 700, "Inter", 600)) }

        val after = client.getJson(SQUARE_ES_PATH).document()
        assertEquals(
            700L,
            after.layer("headline").getValue("font").jsonObject.long("weight"),
            "the display weight follows the kit"
        )
        assertEquals("brand:display", after.layer("headline").getValue("font").jsonObject.str("family"))
        assertNotEquals(
            before.layer("cta").getValue("width"),
            after.layer("cta").getValue("width"),
            "the button is as wide as its label needs in the new face"
        )
        assertEquals(2L, after.long("revision"), "one new revision, written by the kit's save")
        assertEquals(
            2L,
            client.getJson("/api/campaigns/$GOLDEN/documents/$english").document().long("revision"),
            "and so is the other creative of the brand"
        )
        val (_, pictureAfter) = client.getBytes("$SQUARE_ES_PATH/render.png")
        assertTrue(!pictureBefore.contentEquals(pictureAfter), "the picture is drawn in the new faces")
        // Nothing is left for a person to do by hand: the manual rebuild finds the document as it would make it.
        app.documentService.rebuildKeys(app.campaigns.require(GOLDEN), listOf(square, english))
        assertEquals(
            after,
            client.getJson(SQUARE_ES_PATH).document(),
            "a manual rebuild after the font change changes nothing"
        )
    }

    @Test
    fun `a font change keeps what a person changed by hand in a creative`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.build(GOLDEN, listOf(SQUARE_ES))
        val view = client.getJson(SQUARE_ES_PATH)
        client.save(
            SQUARE_ES_PATH,
            view,
            view.document().changingLayer("headline") { it.withText("text", "Mi propio titular") }
        )
        assertEquals(listOf("text"), client.getJson(SQUARE_ES_PATH).document().layer("headline").strings("overrides"))

        client.changeKit { it.with("typography" to typography("Oswald", 700, "Oswald", 500)) }

        val headline = client.getJson(SQUARE_ES_PATH).document().layer("headline")
        assertEquals("Mi propio titular", headline.str("text"), "the edited text is kept")
        assertEquals(listOf("text"), headline.strings("overrides"))
        assertEquals(700L, headline.getValue("font").jsonObject.long("weight"), "what was not edited follows the kit")
    }

    @Test
    fun `a save that changes neither the palette nor the typography rebuilds nothing`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val looks = mutableListOf<String>()
        val inner = app.hooks.brandLookChanged
        app.hooks.brandLookChanged = { looks += it; inner(it) }
        client.build(GOLDEN, listOf(SQUARE_ES))
        client.changeKit { it.with("imageStyle" to JsonPrimitive("a different style of photograph")) }
        assertEquals(1L, app.documents.read(GOLDEN, square)!!.revision)
        assertEquals(emptyList(), looks)
        client.changeKit { it.with("typography" to typography("Oswald", 700, "Inter", 600)) }
        assertEquals(2L, app.documents.read(GOLDEN, square)!!.revision)
        assertEquals(listOf("migasol"), looks)
    }
}
