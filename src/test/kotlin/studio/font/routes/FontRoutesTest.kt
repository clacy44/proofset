package io.github.clacy44.creative.studio.font.routes

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.TextAccent
import io.github.clacy44.creative.pipeline.model.Typography
import io.github.clacy44.creative.pipeline.utils.sha256Hex
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.font.StudioLog
import io.github.clacy44.creative.studio.font.bundledBytes
import io.github.clacy44.creative.studio.font.marble
import io.github.clacy44.creative.studio.font.model.FontScope
import io.github.clacy44.creative.studio.font.quartz
import io.github.clacy44.creative.studio.font.syntheticFont
import io.github.clacy44.creative.studio.font.tableOf
import io.github.clacy44.creative.studio.font.windowsNames
import io.github.clacy44.creative.studio.font.withTag
import io.github.clacy44.creative.studio.font.withU16
import io.github.clacy44.creative.studio.font.withWeight
import io.github.clacy44.creative.studio.getText
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir

private const val MIB = 1024 * 1024

internal val square = DocKey("hot-cake-mix", "social-square", "en")

internal fun documentSetIn(font: FontRef, accent: FontRef? = null) = CreativeDocument(
    artboard = Artboard(1080, 1080, null, Insets(64.8, 64.8, 64.8, 64.8)),
    layers = listOf(
        Layer.Text(
            id = "headline",
            name = "Headline",
            x = 100.0,
            y = 100.0,
            width = 800.0,
            height = 300.0,
            text = "Fresh and bold",
            font = font,
            fontSize = 96.0,
            color = "#000000",
            accent = accent?.let { TextAccent(line = AccentLine.FIRST, color = "#FF0000", font = it) }
        )
    )
)

class FontRoutesTest {
    @TempDir
    lateinit var dir: Path

    private suspend fun HttpClient.postFont(
        url: String,
        bytes: ByteArray,
        rights: String? = "confirmed",
        fileName: String = "upload.ttf"
    ): HttpResponse = submitFormWithBinaryData(
        url = url,
        formData = formData {
            append("file", bytes, Headers.build {
                append(HttpHeaders.ContentType, "application/octet-stream")
                append(HttpHeaders.ContentDisposition, "filename=\"$fileName\"")
            })

            if (rights != null)
                append("rights", rights)
        }
    )

    private suspend fun HttpClient.studioFonts(): JsonArray = get("/api/studio-fonts").bodyAsText().let { studioArray(it) }

    private fun studioArray(text: String): JsonArray = studioJson.parseToJsonElement(text).jsonArray

    private fun JsonObject.text(name: String) = getValue(name).jsonPrimitive.content

    private fun foldersOf(app: StudioApp) = Files.walk(app.workspace.root.resolve("fonts")).use { s ->
        s.filter { Files.isRegularFile(it) }.map { it.fileName.toString() }.sorted().toList()
    }

    @Test
    fun `a font is added with its family, weight and digest read from the file, and listed ready`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val bytes = marble()
        val answer = client.postFont("/api/studio-fonts", bytes)
        val text = answer.bodyAsText()
        assertEquals(HttpStatusCode.Created, answer.status, text)
        val added = text.obj()

        val fields = listOf("family", "weight", "italic", "sha256", "bytes", "rightsConfirmed", "state")
        val values = listOf("Marble", "500", "false", sha256Hex(bytes), bytes.size.toString(), "true", "ready")

        assertEquals(values, fields.map { added.text(it) })
        assertTrue(Regex("font_[a-z0-9]{12}").matches(added.text("id")))
        assertTrue(added.text("addedAt").endsWith("Z"))

        val listed = client.studioFonts().map { it.jsonObject }
        assertEquals(emptyList(), added.getValue("changed").jsonArray.toList())
        assertEquals(listOf(JsonObject(added - "changed")), listed)
        assertEquals(emptyList(), studioArray(client.getText("/api/brands/larkwell/fonts")))
    }

    @Test
    fun `the stored name is the studio's own and the uploaded name is neither kept nor logged`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }

        StudioLog().use { log ->
            val answer = client.postFont("/api/studio-fonts", marble(), fileName = "../../Secret Name Of A File.otf").bodyAsText()
            val id = answer.obj().text("id")

            assertEquals(listOf("$id.ttf", "fonts.json"), foldersOf(app))
            assertFalse(Files.readString(app.workspace.root.resolve("fonts/fonts.json")).contains("Secret"))
            assertFalse(answer.contains("Secret"))
            assertTrue(log.messages.isNotEmpty())
            assertTrue(log.messages.none { it.contains("Secret") || it.contains(".otf") }, log.messages.toString())
        }
    }

    @Test
    fun `the bytes of a refused file are not in the log`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val odd = "UNIQUE-MARKER-IN-A-FILE".toByteArray() + ByteArray(40)

        StudioLog().use { log ->
            val refused = client.postFont("/api/studio-fonts", odd, fileName = "Marker File.ttf")

            assertError(refused, HttpStatusCode.UnsupportedMediaType, "unsupported_media")

            assertTrue(log.messages.any { it == "INFO Refused a font file (${odd.size} bytes): not_truetype." }, log.messages.toString())
            assertTrue(log.messages.none { it.contains("UNIQUE") || it.contains("Marker") }, log.messages.toString())
        }
    }

    @Test
    fun `a request that is not the upload of a file and a confirmation is refused in words`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val notUpload = "Adding a font is a multipart/form-data request with a \"file\" part and a \"rights\" field."

        val json = client.post("/api/studio-fonts") {
            contentType(ContentType.Application.Json)
            setBody("{}")
        }
        assertEquals(notUpload, assertError(json, HttpStatusCode.BadRequest, "bad_request")["message"]!!.jsonPrimitive.content)

        val noFile = client.submitFormWithBinaryData("/api/studio-fonts", formData { append("rights", "confirmed") })
        val noFileError = assertError(noFile, HttpStatusCode.BadRequest, "bad_request")
        assertEquals("The request has no \"file\" part.", noFileError["message"]!!.jsonPrimitive.content)

        val license = "Confirm the font's license first: the studio adds a font only when you confirm that your license lets you use it in the ads you make and publish."

        for (rights in listOf(null, "", "yes", "Confirmed", "true")) {
            val refusal = assertError(client.postFont("/api/studio-fonts", marble(), rights), HttpStatusCode.BadRequest, "bad_request")

            assertEquals(license, refusal["message"]!!.jsonPrimitive.content)
        }

        assertFalse(Files.exists(app.workspace.root.resolve("fonts")))
    }

    @Test
    fun `a file over 10 MB is refused while it is read, before anything looks at it`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }

        // One byte over the limit, in a request small enough to pass the declared-length limit: it is the reading that refuses it.
        val big = marble().let { it + ByteArray(10 * MIB + 1 - it.size) }
        val error = assertError(client.postFont("/api/studio-fonts", big), HttpStatusCode.PayloadTooLarge, "too_large")
        assertEquals("That file is larger than 10 MB.", error["message"]!!.jsonPrimitive.content)

        val limit = marble().let { it + ByteArray(10 * MIB - it.size) }
        assertEquals(HttpStatusCode.Created, client.postFont("/api/studio-fonts", limit).status)
    }

    @Test
    fun `each kind of file the studio does not add is refused with its own sentence and status`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val header = { tag: String -> tag.toByteArray() + ByteArray(40) }
        val variable = marble().withTag("post", "fvar")
        val italic = marble().let { it.withU16(it.tableOf("OS/2").offset + 62, 1) }
        val cases = listOf(
            Triple(ByteArray(0), HttpStatusCode.UnsupportedMediaType, "That file is empty."),
            Triple("not a font at all".toByteArray(), HttpStatusCode.UnsupportedMediaType, "Only TrueType font files (.ttf) can be added."),
            Triple(header("wOFF"), HttpStatusCode.UnsupportedMediaType, "This is a web font (WOFF). Add the font's .ttf file instead."),
            Triple(header("wOF2"), HttpStatusCode.UnsupportedMediaType, "This is a web font (WOFF). Add the font's .ttf file instead."),
            Triple(
                header("ttcf"),
                HttpStatusCode.UnsupportedMediaType,
                "This file holds several fonts (a font collection). Add one .ttf file for each weight."
            ),
            Triple(
                header("OTTO"),
                HttpStatusCode.UnsupportedMediaType,
                "This font has PostScript outlines (an OpenType .otf file). The studio adds TrueType outlines only for now: add the font's .ttf file."
            ),
            Triple(
                variable,
                HttpStatusCode.UnprocessableEntity,
                "This is a variable font. The studio draws each weight from a file of its own and cannot choose a weight inside a variable font, so the pictures would not match what you chose. Add the static .ttf file of each weight you need; most font families include them beside the variable file."
            ),
            Triple(
                italic,
                HttpStatusCode.UnprocessableEntity,
                "This is an italic font. The studio does not add italic fonts yet: add the upright file."
            ),
            Triple(
                marble().copyOf(marble().size / 2),
                HttpStatusCode.UnprocessableEntity,
                "That font file could not be read; it may be damaged or incomplete."
            ),
            Triple(
                syntheticFont(windowsNames("Plain")),
                HttpStatusCode.UnprocessableEntity,
                "That font file could not be read; it may be damaged or incomplete."
            ),
            Triple(syntheticFont(emptyList()), HttpStatusCode.UnprocessableEntity, "The font file does not say the name of its family."),
            Triple(
                syntheticFont(windowsNames("a".repeat(65))),
                HttpStatusCode.UnprocessableEntity,
                "The font's family name is longer than 64 characters."
            ),
            Triple(
                syntheticFont(windowsNames("Bad/Name")),
                HttpStatusCode.UnprocessableEntity,
                "The font's family name has a character the studio does not take: \"/\"."
            ),
            Triple(
                marble().withWeight(0),
                HttpStatusCode.UnprocessableEntity,
                "The font file says its weight is 0; a weight from 1 to 1000 is needed."
            )
        )

        for ((bytes, status, sentence) in cases) {
            val response = client.postFont("/api/studio-fonts", bytes)
            val text = response.bodyAsText()
            assertEquals(status, response.status, text)
            assertEquals(sentence, text.obj()["error"]!!.jsonObject["message"]!!.jsonPrimitive.content)
        }

        assertFalse(Files.exists(app.workspace.root.resolve("fonts")))
    }

    @Test
    fun `the name rules answer 409 with their sentences`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        assertEquals(HttpStatusCode.Created, client.postFont("/api/studio-fonts", marble()).status)
        assertEquals(HttpStatusCode.Created, client.postFont("/api/brands/larkwell/fonts", quartz()).status)

        suspend fun conflictOf(url: String, bytes: ByteArray): String {
            val refusal = assertError(client.postFont(url, bytes), HttpStatusCode.Conflict, "conflict")

            return refusal["message"]!!.jsonPrimitive.content
        }

        val kit = app.brands.readMeta("larkwell")!!.name

        assertEquals(
            "Inter is one of the studio's own fonts, so a font with that name cannot be added.",
            conflictOf("/api/studio-fonts", bundledBytes("Inter", 400))
        )
        assertEquals("This file is already added, as Marble, weight 500.", conflictOf("/api/studio-fonts", marble()))
        assertEquals(
            "Marble, weight 500, is already added. Remove it first to replace it.",
            conflictOf("/api/studio-fonts", marble().withU16(marble().tableOf("head").offset + 20, 3))
        )
        assertEquals(
            "Marble is one of the studio's added fonts; every brand kit can use it already.",
            conflictOf("/api/brands/migasol/fonts", marble(700))
        )
        assertEquals(
            "$kit has its own font named Quartz. Remove it there first, or add this font to a brand kit instead.",
            conflictOf("/api/studio-fonts", quartz(700))
        )
    }

    @Test
    fun `a brand kit's routes answer 404 for a kit that is not there, and a bad id or font id is a 400`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }

        val unknown = assertError(client.get("/api/brands/nobody/fonts"), HttpStatusCode.NotFound, "not_found")
        assertEquals("There is no brand kit nobody.", unknown["message"]!!.jsonPrimitive.content)
        assertError(client.postFont("/api/brands/nobody/fonts", marble()), HttpStatusCode.NotFound, "not_found")
        assertError(client.delete("/api/brands/nobody/fonts/font_aaaaaaaaaaaa"), HttpStatusCode.NotFound, "not_found")
        assertError(client.get("/api/brands/Bad_Id/fonts"), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.delete("/api/studio-fonts/not-a-font"), HttpStatusCode.BadRequest, "bad_request")
        assertEquals(
            "There is no added font font_aaaaaaaaaaaa.",
            assertError(client.delete("/api/studio-fonts/font_aaaaaaaaaaaa"), HttpStatusCode.NotFound, "not_found")
                .getValue("message").jsonPrimitive.content
        )
    }

    @Test
    fun `the font list has the bundled families, then the studio's, then the kit's, and the file route serves each one with its own caching`() =
        testApplication {
            val app = realApp(dir)
            application { studioModule(app) }
            val studio = client.postFont("/api/studio-fonts", marble()).bodyAsText().obj()
            client.postFont("/api/brands/larkwell/fonts", quartz())

            fun sources(text: String) = studioArray(text).map { it.jsonObject.text("family") to it.jsonObject.text("source") }

            val plain = sources(client.getText("/api/fonts"))
            assertEquals(listOf("Marble" to "studio"), plain.filter { it.second != "bundled" })
            val larkwellSources = sources(client.getText("/api/fonts?brandId=larkwell"))
            assertEquals(listOf("Marble" to "studio", "Quartz" to "kit"), larkwellSources.filter { it.second != "bundled" })
            val migasolSources = sources(client.getText("/api/fonts?brandId=migasol"))
            assertEquals(listOf("Marble" to "studio"), migasolSources.filter { it.second != "bundled" })
            assertEquals(plain.take(plain.size - 1), sources(client.getText("/api/fonts?brandId=larkwell")).take(plain.size - 1))
            assertError(client.get("/api/fonts?brandId=nobody"), HttpStatusCode.NotFound, "not_found")
            assertError(client.get("/api/fonts?brandId=Bad_Id"), HttpStatusCode.BadRequest, "bad_request")

            val served = client.get("/api/fonts/Marble/500")
            assertEquals(HttpStatusCode.OK, served.status)
            assertContentEquals(marble(), served.bodyAsBytes())
            assertEquals("font/ttf", served.headers[HttpHeaders.ContentType])
            assertEquals("no-cache", served.headers[HttpHeaders.CacheControl])
            assertEquals("\"" + studio.text("sha256").take(16) + "\"", served.headers[HttpHeaders.ETag])
            assertEquals("attachment; filename=${studio.text("id")}.ttf", served.headers[HttpHeaders.ContentDisposition])
            assertEquals("nosniff", served.headers["X-Content-Type-Options"])
            assertEquals("same-origin", served.headers["Cross-Origin-Resource-Policy"])

            val again = client.get("/api/fonts/marble/500") { header(HttpHeaders.IfNoneMatch, served.headers[HttpHeaders.ETag]!!) }
            assertEquals(HttpStatusCode.NotModified, again.status)
            assertEquals(0, again.bodyAsBytes().size)

            assertError(client.get("/api/fonts/Quartz/500"), HttpStatusCode.NotFound, "not_found")
            assertContentEquals(quartz(), client.get("/api/fonts/Quartz/500?brandId=larkwell").bodyAsBytes())
            assertError(client.get("/api/fonts/Quartz/500?brandId=migasol"), HttpStatusCode.NotFound, "not_found")
            assertError(client.get("/api/fonts/Quartz/500?brandId=nobody"), HttpStatusCode.NotFound, "not_found")
            assertError(client.get("/api/fonts/Marble/400"), HttpStatusCode.NotFound, "not_found")
            assertEquals("public, max-age=86400", client.get("/api/fonts/Inter/400?brandId=larkwell").headers[HttpHeaders.CacheControl])
        }

    @Test
    fun `a font whose file changed on disk is shown missing and neither listed for a picker nor served`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val id = client.postFont("/api/studio-fonts", marble()).bodyAsText().obj().text("id")
        Files.write(app.workspace.root.resolve("fonts/$id.ttf"), ByteArray(33))

        assertEquals("missing", client.studioFonts().single().jsonObject.text("state"))
        assertTrue(studioArray(client.getText("/api/fonts")).none { it.jsonObject.text("family") == "Marble" })
        assertError(client.get("/api/fonts/Marble/500"), HttpStatusCode.NotFound, "not_found")
        assertEquals(HttpStatusCode.NoContent, client.delete("/api/studio-fonts/$id").status)
        assertEquals(emptyList(), client.studioFonts().toList())
    }

    @Test
    fun `a font that nothing uses is removed, its file with it, and a font in use is not`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val id = client.postFont("/api/studio-fonts", marble()).bodyAsText().obj().text("id")
        val before = app.fontLibrary.generation

        assertEquals(HttpStatusCode.NoContent, client.delete("/api/studio-fonts/$id").status)
        assertEquals(emptyList(), client.studioFonts().toList())
        assertEquals(listOf("fonts.json"), foldersOf(app))
        assertTrue(app.fontLibrary.generation > before)
        assertError(client.get("/api/fonts/Marble/500"), HttpStatusCode.NotFound, "not_found")
    }

    @Test
    fun `a font that is the headline or body font of a kit is not removed, and the answer says which`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val id = client.postFont("/api/studio-fonts", marble()).bodyAsText().obj().text("id")
        val kit = app.brands.readBrand("larkwell")!!
        val meta = app.brands.readMeta("larkwell")!!
        app.brands.write("larkwell", kit.copy(typography = Typography(FontRef("Marble", 500), FontRef("Inter", 400))), meta)

        val error = assertError(client.delete("/api/studio-fonts/$id"), HttpStatusCode.Conflict, "font_in_use")
        val headline = "Marble, weight 500, is the headline font of ${meta.name}. Choose another font there first."
        assertEquals(headline, error["message"]!!.jsonPrimitive.content)
        assertEquals(listOf("larkwell"), error["details"]!!.jsonObject["brandIds"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("ready", client.studioFonts().single().jsonObject.text("state"))
        assertTrue(Files.exists(app.workspace.root.resolve("fonts/$id.ttf")))

        app.brands.write("larkwell", kit.copy(typography = Typography(FontRef("Inter", 700), FontRef("Marble", 500))), meta)
        val body = assertError(client.delete("/api/studio-fonts/$id"), HttpStatusCode.Conflict, "font_in_use")
        assertTrue(body["message"]!!.jsonPrimitive.content.contains("the body font of"), body.toString())

        app.brands.write("larkwell", kit, meta)
        assertEquals(HttpStatusCode.NoContent, client.delete("/api/studio-fonts/$id").status)
    }

    @Test
    fun `a kit's own font that its typography names is not removed`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val id = client.postFont("/api/brands/larkwell/fonts", quartz()).bodyAsText().obj().text("id")
        val kit = app.brands.readBrand("larkwell")!!
        val meta = app.brands.readMeta("larkwell")!!
        app.brands.write("larkwell", kit.copy(typography = Typography(FontRef("Quartz", 500), FontRef("Quartz", 500))), meta)

        val error = assertError(client.delete("/api/brands/larkwell/fonts/$id"), HttpStatusCode.Conflict, "font_in_use")
        assertEquals("Quartz, weight 500, is the headline and body font of ${meta.name}. Choose another font there first.", error["message"]!!.jsonPrimitive.content)
        assertEquals(HttpStatusCode.NotFound, client.delete("/api/studio-fonts/$id").status)
    }

    @Test
    fun `a font that a creative names is not removed, whether it is the text's font, the accent's font or one the nearest weight reaches`() =
        testApplication {
            val app = realApp(dir)
            application { studioModule(app) }
            val light = client.postFont("/api/studio-fonts", marble(400)).bodyAsText().obj().text("id")
            val heavy = client.postFont("/api/studio-fonts", marble(500)).bodyAsText().obj().text("id")
            val campaign = app.campaigns.require(GOLDEN)
            val name = campaign.name

            // Asking for 450 is answered by the heavier of the two nearest weights (500); the lighter one is not in use.
            app.documents.write(GOLDEN, square, documentSetIn(FontRef("Marble", 450)))
            val nearest = assertError(client.delete("/api/studio-fonts/$heavy"), HttpStatusCode.Conflict, "font_in_use")
            assertEquals("Marble, weight 500, is used by 1 creative of $name; removing it would change how they are drawn. Choose another font for them first.", nearest["message"]!!.jsonPrimitive.content)
            assertEquals(listOf(GOLDEN), nearest["details"]!!.jsonObject["campaignIds"]!!.jsonArray.map { it.jsonPrimitive.content })

            // Asking for 450 when only 400 is left is answered by 400: the first removal changed nothing, the second would.
            assertEquals(HttpStatusCode.NoContent, client.delete("/api/studio-fonts/$light").status)
            assertEquals(HttpStatusCode.Conflict, client.delete("/api/studio-fonts/$heavy").status)

            app.documents.write(GOLDEN, square, documentSetIn(FontRef("Inter", 700), accent = FontRef("Marble", 500)))
            assertEquals(HttpStatusCode.Conflict, client.delete("/api/studio-fonts/$heavy").status, "the accent's font counts")

            app.documents.write(GOLDEN, square, documentSetIn(FontRef("Inter", 700)))
            assertEquals(HttpStatusCode.NoContent, client.delete("/api/studio-fonts/$heavy").status)
        }

    @Test
    fun `a creative of another kit than the one the font belongs to does not hold the font`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val id = client.postFont("/api/brands/larkwell/fonts", quartz()).bodyAsText().obj().text("id")
        // The golden campaign is MigaSol's: its creatives cannot see a font of Larkwell, they draw it in Inter already.
        app.documents.write(GOLDEN, square, documentSetIn(FontRef("Quartz", 500)))

        assertEquals(HttpStatusCode.NoContent, client.delete("/api/brands/larkwell/fonts/$id").status)
    }

    @Test
    fun `a save of a creative between the first look and the change is seen by the second look, and the font is put back`() =
        testApplication {
            val app = realApp(dir)
            application { studioModule(app) }
            val id = client.postFont("/api/studio-fonts", marble()).bodyAsText().obj().text("id")
            val before = app.fontLibrary.generation
            app.hooks.fontRemovalChecked = { app.documents.write(GOLDEN, square, documentSetIn(FontRef("Marble", 500))) }

            val error = assertError(client.delete("/api/studio-fonts/$id"), HttpStatusCode.Conflict, "font_in_use")

            assertTrue(error["message"]!!.jsonPrimitive.content.startsWith("Marble, weight 500, is used by 1 creative of "))
            assertEquals("ready", client.studioFonts().single().jsonObject.text("state"))
            assertTrue(Files.isRegularFile(app.workspace.root.resolve("fonts/$id.ttf")))
            assertEquals(before + 2, app.fontLibrary.generation)
            assertEquals(1, app.fontLibrary.views(FontScope.Studio).count { it.family == "Marble" })
        }
}
