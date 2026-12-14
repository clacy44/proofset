package io.github.clacy44.creative.studio.catalog.routes

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.FormatGroup
import io.github.clacy44.creative.pipeline.render.text.FontFamilyInfo
import io.github.clacy44.creative.pipeline.render.text.bundledFontFile
import io.github.clacy44.creative.pipeline.render.text.bundledFonts
import io.github.clacy44.creative.pipeline.template.builtInTemplateIds
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.campaignJson
import io.github.clacy44.creative.studio.catalog.model.TemplateInfo
import io.github.clacy44.creative.studio.getText
import io.github.clacy44.creative.studio.keys.model.ProviderInfo
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.seededApp
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApp
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir

class CatalogRoutesTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `templates and fonts are answered from the catalog`() = testApplication {
        application { studioModule(testApp(dir)) }
        val templates = studioJson.decodeFromString<List<TemplateInfo>>(client.getText("/api/templates"))
        assertEquals(listOf("diagonal", "orbit", "arch", "fullbleed"), templates.map { it.id })
        assertEquals(listOf("retail promotion"), templates[0].categories)
        val fonts = studioJson.decodeFromString<List<FontFamilyInfo>>(client.getText("/api/fonts"))
        assertEquals(listOf("Inter"), fonts.map { it.family })
        assertEquals("bundled", fonts[0].source)
    }

    @Test
    fun `the font list takes the id of a brand kit, and a kit that is not there or an id that is not one is refused`() = testApplication {
        application { studioModule(seededApp(dir)) }
        val plain = client.getText("/api/fonts")
        assertEquals(plain, client.getText("/api/fonts?brandId=larkwell"), "a kit with no fonts of its own adds none")
        val unknown = assertError(client.get("/api/fonts?brandId=nobody"), HttpStatusCode.NotFound, "not_found")
        assertEquals("There is no brand kit nobody.", unknown.getValue("message").jsonPrimitive.content)
        assertError(client.get("/api/fonts?brandId=Bad_Id"), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.get("/api/fonts/Inter/400?brandId=nobody"), HttpStatusCode.NotFound, "not_found")
        assertEquals(HttpStatusCode.OK, client.get("/api/fonts/Inter/400?brandId=larkwell").status)
    }

    @Test
    fun `the default catalog is the pipeline's template catalog, every standard design in its order`() {
        val found = shippedTemplates()
        assertEquals(builtInTemplateIds, found.map { it.id })
        assertTrue(found.all { it.name.isNotBlank() && it.description.isNotBlank() && it.categories.isNotEmpty() })
    }

    @Test
    fun `formats are the seventeen presets, then the custom ones`() = testApplication {
        val app = testApp(dir)
        application { studioModule(app) }
        val formats = studioJson.decodeFromString<List<Format>>(client.getText("/api/formats"))
        assertEquals(17, formats.size)
        assertEquals("social-square", formats.first().id)
        assertEquals(15, formats.count { it.inDefaultSet })

        val created = client.postJson("/api/formats", """{"name":"Tiny banner","width":600,"height":300}""")
        assertEquals(HttpStatusCode.Created, created.status, created.bodyAsText())
        val format = studioJson.decodeFromString<Format>(created.bodyAsText())
        assertEquals(Format("custom-600x300", "Tiny banner", FormatGroup.CUSTOM, 600, 300, inDefaultSet = false), format)
        val after = studioJson.decodeFromString<List<Format>>(client.getText("/api/formats"))
        assertEquals(18, after.size)
        assertEquals("custom-600x300", after.last().id)
        assertTrue(Files.isRegularFile(app.workspace.formatsFile))
    }

    @Test
    fun `a custom format needs a name and a size of 16 to 4096, and the same size twice is a conflict`() = testApplication {
        application { studioModule(testApp(dir)) }
        assertEquals(HttpStatusCode.Created, client.postJson("/api/formats", """{"name":"A","width":600,"height":300}""").status)
        assertError(client.postJson("/api/formats", """{"name":"B","width":600,"height":300}"""), HttpStatusCode.Conflict, "conflict")
        assertError(client.postJson("/api/formats", """{"name":" ","width":600,"height":301}"""), HttpStatusCode.BadRequest, "bad_request")
        assertError(
            client.postJson("/api/formats", """{"name":"Small","width":15,"height":300}"""),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.postJson("/api/formats", """{"name":"Big","width":600,"height":4097}"""),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.postJson("/api/formats", """{"name":"Odd","width":"wide","height":300}"""),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.postJson("/api/formats", """{"name":"Extra","width":600,"height":302,"id":"x"}"""),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertEquals(18, studioJson.decodeFromString<List<Format>>(client.getText("/api/formats")).size)
    }

    @Test
    fun `a preset cannot be deleted, a custom format in use cannot be deleted, an unused one can`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        assertError(client.delete("/api/formats/story"), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.delete("/api/formats/custom-1x1"), HttpStatusCode.NotFound, "not_found")
        assertError(client.delete("/api/formats/Bad_Id"), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.delete("/api/formats/con"), HttpStatusCode.BadRequest, "bad_request")

        client.postJson("/api/formats", """{"name":"A","width":600,"height":300}""")
        client.postJson("/api/formats", """{"name":"B","width":640,"height":360}""")
        val campaign = app.campaigns.require("summer-refresh")
        app.campaigns.write(campaign.copy(formatIds = campaign.formatIds + "custom-600x300"))
        val error = assertError(client.delete("/api/formats/custom-600x300"), HttpStatusCode.Conflict, "conflict")
        assertEquals(
            listOf("summer-refresh"),
            error["details"]!!.jsonObject["campaignIds"]!!.jsonArray.map { it.jsonPrimitive.content }
        )
        assertEquals(HttpStatusCode.NoContent, client.delete("/api/formats/custom-640x360").status)
        val ids = studioJson.decodeFromString<List<Format>>(client.getText("/api/formats")).map { it.id }
        assertTrue("custom-600x300" in ids)
        assertFalse("custom-640x360" in ids)
    }

    @Test
    fun `campaigns can use a custom format once it exists`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        client.postJson("/api/formats", """{"name":"A","width":600,"height":300}""")
        val body = campaignJson(
            "with-custom",
            extra = ",'formatIds':['social-square','custom-600x300']"
        )
        assertEquals(HttpStatusCode.Created, client.postJson("/api/campaigns", body).status)
        assertError(
            client.postJson(
                "/api/campaigns",
                campaignJson("without", extra = ",'formatIds':['custom-1x1']")
            ),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
    }

    @Test
    fun `providers report availability and the model, and never the key`() = testApplication {
        val secret = "test-secret-key-value-123"
        application { studioModule(testApp(dir, mapOf("GEMINI_API_KEY" to secret, "OPENAI_API_KEY" to " ", "GEMINI_IMAGE_MODEL" to "my-gemini-model"))) }
        val text = client.getText("/api/providers")
        assertFalse(text.contains(secret))
        val providers = studioJson.decodeFromString<List<ProviderInfo>>(text)
        assertEquals(listOf("gemini", "openai", "placeholder"), providers.map { it.id })
        val gemini = providers[0]
        assertTrue(gemini.available)
        assertTrue(gemini.usesReference)
        assertEquals("my-gemini-model", gemini.model)
        assertFalse(gemini.isPlaceholder)
        val openai = providers[1]
        assertFalse(openai.available)
        assertFalse(openai.usesReference)
        assertTrue(openai.note.contains("OPENAI_API_KEY"))
        val placeholder = providers[2]
        assertTrue(placeholder.available)
        assertTrue(placeholder.isPlaceholder)
        assertNull(placeholder.model)
        assertEquals("Draws a flat stand-in picture. No provider is called. A creative that uses it is marked To fix in review until a real picture replaces it.", placeholder.note)
        assertTrue(providers.all { it.note.isNotBlank() })
    }

    @Test
    fun `with no keys only the placeholder is available`() = testApplication {
        application { studioModule(testApp(dir)) }
        val providers = studioJson.decodeFromString<List<ProviderInfo>>(client.getText("/api/providers"))
        assertEquals(listOf(false, false, true), providers.map { it.available })
        assertTrue(providers[0].model!!.isNotBlank())
    }

    @Test
    fun `an unknown endpoint under api is still the JSON 404`() = testApplication {
        application { studioModule(testApp(dir)) }
        assertError(client.get("/api/campaigns/x/nonexistent-route"), HttpStatusCode.NotFound, "not_found")
    }

    // ---- the bundled font files

    private fun resourceBytes(): ByteArray = bundledFontFile("Outfit", 700)!!

    @Test
    fun `every bundled face is served as its own file, with a validator and a day of caching, and a repeat that names the validator is a 304`() = testApplication {
        application { studioModule(testApp(dir)) }
        val families = bundledFonts().families().filter { it.source == "bundled" }
        assertTrue(families.size >= 4, families.toString())
        var served = 0

        for (info in families)
            for (weight in info.weights) {
                val path = "/api/fonts/${info.family.replace(" ", "%20")}/$weight"
                val answer = client.get(path)
                assertEquals(HttpStatusCode.OK, answer.status, path)
                val bytes = answer.bodyAsBytes()
                assertEquals(listOf<Byte>(0, 1, 0, 0), bytes.take(4), "$path is a TrueType file")
                assertTrue(
                    bytes.contentEquals(bundledFontFile(info.family, weight)!!),
                    "$path is the file the renderer draws with"
                )
                assertEquals("font/ttf", answer.headers[HttpHeaders.ContentType], path)
                assertEquals("public, max-age=86400", answer.headers[HttpHeaders.CacheControl], path)
                val etag = answer.headers[HttpHeaders.ETag]!!
                assertTrue(Regex("\"[0-9a-f]{16}\"").matches(etag), etag)
                val again = client.get(path) { header(HttpHeaders.IfNoneMatch, etag) }
                assertEquals(HttpStatusCode.NotModified, again.status, path)
                assertEquals(0, again.bodyAsBytes().size)
                assertEquals(etag, again.headers[HttpHeaders.ETag])
                served++
            }

        assertEquals(families.sumOf { it.weights.size }, served)
        // Another validator is a full answer again; the family is matched without regard to case.
        val other = client.get("/api/fonts/Outfit/700") { header(HttpHeaders.IfNoneMatch, "\"0000000000000000\"") }
        assertEquals(HttpStatusCode.OK, other.status)
        assertEquals(HttpStatusCode.OK, client.get("/api/fonts/outfit/700").status)
        assertTrue(resourceBytes().contentEquals(client.get("/api/fonts/outfit/700").bodyAsBytes()))
    }

    @Test
    fun `the bytes served for a face are the bytes of the resource file the font manifest names for it`() = testApplication {
        application { studioModule(testApp(dir)) }
        val manifest = CatalogRoutesTest::class.java.getResourceAsStream("/fonts/fonts.json")!!.use { Json.parseToJsonElement(it.readBytes().decodeToString()) }
        val faces = manifest.jsonObject.getValue("fonts").jsonArray.map { it.jsonObject }.filter { it["italic"]?.jsonPrimitive?.boolean != true }
        assertTrue(faces.size >= 4, faces.toString())

        for (face in faces) {
            val family = face.getValue("family").jsonPrimitive.content
            val weight = face.getValue("weight").jsonPrimitive.int
            val file = face.getValue("file").jsonPrimitive.content
            val expected = CatalogRoutesTest::class.java.getResourceAsStream("/fonts/$file")!!.use { it.readBytes() }
            val served = client.get("/api/fonts/${family.replace(" ", "%20")}/$weight").bodyAsBytes()
            assertTrue(expected.contentEquals(served), "$family $weight is /fonts/$file")
        }
    }

    @Test
    fun `a face that is not bundled is a 404 envelope, the kit's own font is not served, and a weight or a family that cannot be one is a 400`() = testApplication {
        application { studioModule(testApp(dir)) }
        assertError(client.get("/api/fonts/Playfair%20Display/500"), HttpStatusCode.NotFound, "not_found")
        assertError(client.get("/api/fonts/Nope/400"), HttpStatusCode.NotFound, "not_found")
        assertError(client.get("/api/fonts/brand/600"), HttpStatusCode.NotFound, "not_found")

        for (weight in listOf("abc", "0", "1001", "00000", "-400", "4.5", "1e3"))
            assertError(client.get("/api/fonts/Inter/$weight"), HttpStatusCode.BadRequest, "bad_request")

        assertError(client.get("/api/fonts/${"x".repeat(65)}/400"), HttpStatusCode.BadRequest, "bad_request")
        // The list of faces is still the list.
        assertEquals(
            listOf("Inter"),
            studioJson.decodeFromString<List<FontFamilyInfo>>(client.getText("/api/fonts")).map { it.family }
        )
    }
}
