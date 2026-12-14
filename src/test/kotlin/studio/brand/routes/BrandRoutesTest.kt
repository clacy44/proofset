package io.github.clacy44.creative.studio.brand.routes

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.pipeline.model.AdCopy
import io.github.clacy44.creative.pipeline.model.BrandColors
import io.github.clacy44.creative.pipeline.model.InputProblem
import io.github.clacy44.creative.pipeline.model.ProblemKind
import io.github.clacy44.creative.pipeline.model.Typography
import io.github.clacy44.creative.pipeline.model.loadBrandKit
import io.github.clacy44.creative.pipeline.template.builtInTemplateIds
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.approvalOf
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.brand.model.BrandInput
import io.github.clacy44.creative.studio.brand.model.BrandKitMeta
import io.github.clacy44.creative.studio.brand.model.BrandSaveCheck
import io.github.clacy44.creative.studio.brand.model.BrandSaveImpact
import io.github.clacy44.creative.studio.brand.model.BrandView
import io.github.clacy44.creative.studio.brand.model.CreateBrandRequest
import io.github.clacy44.creative.studio.brand.model.UpdateBrandRequest
import io.github.clacy44.creative.studio.brand.model.seal
import io.github.clacy44.creative.studio.campaignJson
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import io.github.clacy44.creative.studio.design.layout.layoutApp
import io.github.clacy44.creative.studio.design.layout.okRecorded
import io.github.clacy44.creative.studio.design.layout.recordedText
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.documentReferencing
import io.github.clacy44.creative.studio.font.marble
import io.github.clacy44.creative.studio.font.model.FontScope
import io.github.clacy44.creative.studio.font.quartz
import io.github.clacy44.creative.studio.getText
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.pngBytes
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.reviewOf
import io.github.clacy44.creative.studio.seededApp
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApp
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.upload
import io.github.clacy44.creative.studio.uploadMeta
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

@Tag("slow")
class BrandRoutesTest {
    @TempDir
    lateinit var dir: Path

    private fun input(
        name: String = "Newbrand",
        textColor: String = "#FFFFFF",
        extra: BrandInput.() -> BrandInput = { this }
    ) = BrandInput(name = name, textColor = textColor, accentColor = "#FF7A1A", imageStyle = "bright light, clean background").extra()

    private fun meta(id: String, primary: String?, name: String = "Newbrand") = BrandKitMeta(
        id = id, name = name, logoAssets = if (primary == null) emptyMap() else mapOf(LogoVariant.PRIMARY to primary),
        createdAt = "2026-01-01T00:00:00Z", updatedAt = "2026-01-01T00:00:00Z"
    )

    private suspend fun HttpClient.uploadLogo(brandId: String): Asset {
        val response = upload(pngBytes(120, 60, 0x112233), "logo.png", uploadMeta(brandId = brandId, kind = "logo"))
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        return studioJson.decodeFromString(response.bodyAsText())
    }

    private fun create(id: String, input: BrandInput, meta: BrandKitMeta) = studioJson.encodeToString(
        CreateBrandRequest(id, input, meta)
    )

    @Test
    fun `the seeded brands come back with their tokens, typefaces and kit data`() = testApplication {
        application { studioModule(seededApp(dir)) }
        val brands = studioJson.decodeFromString<List<BrandView>>(client.getText("/api/brands"))
        assertEquals(listOf("larkwell", "migasol"), brands.map { it.id })
        val larkwell = brands[0]
        assertEquals("Larkwell", larkwell.brand.name)
        assertEquals(setOf("primary", "secondary", "accent", "surface", "ink", "onPrimary", "onAccent"), larkwell.tokens.keys)
        assertTrue(larkwell.tokens.values.all { it.matches(Regex("#[0-9A-F]{6}")) }, larkwell.tokens.toString())
        assertEquals("#FF7A1A", larkwell.tokens.getValue("accent"))
        assertEquals(1, larkwell.meta.logoAssets.size)
        assertEquals(0L, larkwell.meta.revision)
        assertEquals("larkwell", larkwell.meta.id)
        val one = studioJson.decodeFromString<BrandView>(client.getText("/api/brands/migasol"))
        assertEquals("MigaSol", one.brand.name)
        assertError(client.get("/api/brands/ghost"), HttpStatusCode.NotFound, "not_found")
        assertError(client.get("/api/brands/Bad_Id"), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.get("/api/brands/con"), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.delete("/api/brands/Bad_Id"), HttpStatusCode.BadRequest, "bad_request")
    }

    @Test
    fun `a save may name a font added for the studio or for this kit, and not a font added for another kit`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        app.fontLibrary.add(FontScope.Studio, marble())
        app.fontLibrary.add(FontScope.Kit("larkwell"), quartz())

        val larkwell = client.brandView("larkwell")
        val named = Typography(FontRef("Quartz", 500), FontRef("marble", 500))
        val saved = client.saveKit("larkwell", larkwell, larkwell.brand.copy(typography = named))
        assertEquals(HttpStatusCode.OK, saved.status, saved.bodyAsText())
        assertEquals(named, client.brandView("larkwell").brand.typography, "the kit loads with the fonts it names")

        val migasol = client.brandView("migasol")
        val foreign = Typography(FontRef("Quartz", 500), FontRef("Marble", 500))
        val refused = client.saveKit("migasol", migasol, migasol.brand.copy(typography = foreign))
        val error = assertError(refused, HttpStatusCode.UnprocessableEntity, "invalid")
        assertEquals(listOf("typography.display family \"Quartz\" is not one of the fonts this brand kit can use; use one of Inter, Outfit, Oswald, Playfair Display, Marble"), problemsOf(error))
        assertEquals(listOf("typography.display" to ProblemKind.UNKNOWN), issuesOf(error).map { it.field to it.kind })

        val light = Typography(FontRef("Marble", 400), FontRef("Inter", 400))
        val weight = client.saveKit("migasol", migasol, migasol.brand.copy(typography = light))
        assertEquals(
            listOf("typography.display weight 400 is not available in Marble; use one of 500"),
            problemsOf(assertError(weight, HttpStatusCode.UnprocessableEntity, "invalid"))
        )
    }

    @Test
    fun `a kit that cannot get the default font is refused 422 in words that name no folder of this machine`() = testApplication {
        val emptyExamples = dir.resolve("no-examples-here")
        withContext(Dispatchers.IO) { Files.createDirectories(emptyExamples) }
        val app = testApp(dir, examples = emptyExamples)
        application { studioModule(app) }
        val logo = client.uploadLogo("newbrand")
        val response = client.postJson("/api/brands", create("newbrand", input(), meta("newbrand", logo.id)))
        val text = response.bodyAsText()
        assertEquals(HttpStatusCode.UnprocessableEntity, response.status, text)
        assertTrue(text.contains("\"code\":\"invalid\""), text)
        assertFalse(text.contains("no-examples-here") || text.contains(dir.fileName.toString()) || text.contains(":\\\\") || text.contains("examples/fonts"), text)
        assertFalse(Files.exists(app.brands.dir("newbrand")), "nothing of the refused kit is left")
    }

    @Test
    fun `a brand kit is created from an uploaded logo, with the server writing the paths`() = testApplication {
        val app = testApp(dir)
        application { studioModule(app) }
        val logo = client.uploadLogo("newbrand")
        val response = client.postJson("/api/brands", create("newbrand", input(), meta("newbrand", logo.id)))
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        val view = studioJson.decodeFromString<BrandView>(response.bodyAsText())
        assertEquals("newbrand", view.id)
        assertEquals(0L, view.meta.revision)
        assertEquals(mapOf(LogoVariant.PRIMARY to logo.id), view.meta.logoAssets)
        val brand = app.brands.readBrand("newbrand")!!
        assertEquals("../../assets/${logo.id}/original.png", brand.logo)
        assertEquals("fonts/brand.ttf", brand.font)
        assertTrue(Files.isRegularFile(app.brands.fontFile("newbrand")))
        assertEquals("Newbrand", loadBrandKit(app.brands.brandFile("newbrand")).brand.name)
        assertFalse(Files.exists(app.brands.dir("newbrand").resolve("brand.candidate.json")))
        assertEquals(
            listOf("newbrand"),
            studioJson.decodeFromString<List<BrandView>>(client.getText("/api/brands")).map { it.id }
        )
    }

    @Test
    fun `the server ignores what the client says about revision, dates and file paths`() = testApplication {
        val app = testApp(dir)
        application { studioModule(app) }
        val logo = client.uploadLogo("newbrand")
        val sent = meta("other-id", logo.id).copy(revision = 9, createdAt = "1999-01-01T00:00:00Z", name = "")
        val view = studioJson.decodeFromString<BrandView>(
            client.postJson("/api/brands", create("newbrand", input(), sent)).bodyAsText()
        )
        assertEquals("newbrand", view.meta.id)
        assertEquals(0L, view.meta.revision)
        assertEquals("Newbrand", view.meta.name)
        assertTrue(view.meta.createdAt > "2000")
    }

    @Test
    fun `creating checks the id, the primary logo, the assets, the template and the pipeline's own rules, and leaves nothing behind`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val logo = client.uploadLogo("newbrand")
        assertError(
            client.postJson("/api/brands", create("larkwell", input(), meta("larkwell", logo.id))),
            HttpStatusCode.Conflict,
            "conflict"
        )
        assertError(
            client.postJson("/api/brands", create("Bad Id", input(), meta("x", logo.id))),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.postJson("/api/brands", create("nul", input(), meta("x", logo.id))),
            HttpStatusCode.BadRequest,
            "bad_request"
        )

        fun problems(error: JsonObject) = error["details"]!!.jsonObject["problems"]!!.jsonArray.map { it.jsonPrimitive.content }
        val noLogo = assertError(
            client.postJson("/api/brands", create("newbrand", input(), meta("newbrand", null))),
            HttpStatusCode.UnprocessableEntity,
            "invalid"
        )
        assertTrue(problems(noLogo).any { it.contains("primary logo") }, problems(noLogo).toString())
        val ghost = assertError(
            client.postJson("/api/brands", create("newbrand", input(), meta("newbrand", "ast_k2m9q4x1c8p7"))),
            HttpStatusCode.UnprocessableEntity,
            "invalid"
        )
        assertTrue(problems(ghost).any { it.contains("ast_k2m9q4x1c8p7") }, problems(ghost).toString())
        val badColor = assertError(
            client.postJson("/api/brands", create("newbrand", input(textColor = "white"), meta("newbrand", logo.id))),
            HttpStatusCode.UnprocessableEntity,
            "invalid"
        )
        assertTrue(
            problems(badColor).any { it == "textColor must be #RRGGBB, but is \"white\"" },
            problems(badColor).toString()
        )
        val badTemplate = assertError(
            client.postJson(
                "/api/brands",
                create("newbrand", input { copy(template = "block") }, meta("newbrand", logo.id))
            ),
            HttpStatusCode.UnprocessableEntity,
            "invalid"
        )
        assertTrue(problems(badTemplate).any { it.contains("template \"block\"") }, problems(badTemplate).toString())
        val badFormat = assertError(
            client.postJson(
                "/api/brands",
                create("newbrand", input { copy(formats = listOf("nonesuch")) }, meta("newbrand", logo.id))
            ),
            HttpStatusCode.UnprocessableEntity,
            "invalid"
        )
        assertTrue(problems(badFormat).any { it.contains("nonesuch") }, problems(badFormat).toString())
        val blankStyle = assertError(
            client.postJson(
                "/api/brands",
                create("newbrand", input { copy(imageStyle = " ") }, meta("newbrand", logo.id))
            ),
            HttpStatusCode.UnprocessableEntity,
            "invalid"
        )
        assertTrue(problems(blankStyle).any { it == "imageStyle must not be blank" }, problems(blankStyle).toString())
        assertFalse(Files.exists(app.brands.dir("newbrand")), "a rejected brand kit must leave no folder")
        assertEquals(listOf("larkwell", "migasol"), app.brands.ids())
    }

    @Test
    fun `an update bumps the revision, rewrites brand json, tells the production code, and refuses a stale revision`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val saved = mutableListOf<Pair<BrandKitMeta?, BrandKitMeta>>()
        app.hooks.brandSaved = { before, after -> saved += before to after }
        val current = studioJson.decodeFromString<BrandView>(client.getText("/api/brands/larkwell"))
        val newBrand = current.brand.copy(
            imageStyle = "moody evening light",
            prohibitedWords = listOf("guaranteed", "miracle")
        )
        val body = studioJson.encodeToString(
            UpdateBrandRequest(0, newBrand, current.meta.copy(voice = "Plain and warm"))
        )
        val response = client.putJson("/api/brands/larkwell", body)
        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        val view = studioJson.decodeFromString<BrandView>(response.bodyAsText())
        assertEquals(1L, view.meta.revision)
        assertEquals("Plain and warm", view.meta.voice)
        assertEquals("moody evening light", app.brands.readBrand("larkwell")!!.imageStyle)
        assertEquals(listOf("guaranteed", "miracle"), view.brand.prohibitedWords)
        assertEquals(current.meta.createdAt, view.meta.createdAt)
        assertEquals(1, saved.size)
        assertEquals(0L, saved[0].first!!.revision)
        assertEquals(1L, saved[0].second.revision)

        val error = assertError(client.putJson("/api/brands/larkwell", body), HttpStatusCode.Conflict, "revision_conflict")
        assertEquals(1L, error["details"]!!.jsonObject["currentRevision"]!!.jsonPrimitive.content.toLong())
        assertEquals(1, saved.size)
    }

    @Test
    fun `an invalid update is 422 and leaves the stored kit untouched`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val current = studioJson.decodeFromString<BrandView>(client.getText("/api/brands/larkwell"))
        val before = withContext(Dispatchers.IO) { Files.readString(app.brands.brandFile("larkwell")) }
        val body = studioJson.encodeToString(
            UpdateBrandRequest(0, current.brand.copy(accentColor = "orange"), current.meta)
        )
        assertError(client.putJson("/api/brands/larkwell", body), HttpStatusCode.UnprocessableEntity, "invalid")
        assertEquals(before, withContext(Dispatchers.IO) { Files.readString(app.brands.brandFile("larkwell")) })
        assertEquals(0L, app.brands.readMeta("larkwell")!!.revision)
        assertFalse(Files.exists(app.brands.dir("larkwell").resolve("brand.candidate.json")))
        assertError(
            client.putJson(
                "/api/brands/ghost",
                studioJson.encodeToString(UpdateBrandRequest(0, current.brand, current.meta))
            ),
            HttpStatusCode.NotFound,
            "not_found"
        )
    }

    @Test
    fun `a made layout that is accepted is still no template of a brand kit, and the kit is left as it was`() = testApplication {
        val app = layoutApp(dir, ScriptedGemini { _, _, _ -> okRecorded("good-split-window") })
        application { studioModule(app) }
        val imported = client.postJson("/api/campaigns/$GOLDEN/layouts", "{\"plan\":" + recordedText("good-split-window") + "}")
        assertEquals(HttpStatusCode.Created, imported.status, imported.bodyAsText())
        val id = imported.bodyAsText().obj().str("id")
        assertEquals("accepted", client.postJson("/api/layouts/$id/accept", "").bodyAsText().obj().str("status"))
        assertTrue(client.getText("/api/templates?campaignId=$GOLDEN").contains(id), "it is a choice for a campaign")

        val current = studioJson.decodeFromString<BrandView>(client.getText("/api/brands/larkwell"))
        val before = withContext(Dispatchers.IO) { Files.readString(app.brands.brandFile("larkwell")) }
        val body = studioJson.encodeToString(UpdateBrandRequest(0, current.brand.copy(template = id), current.meta))
        val refused = assertError(client.putJson("/api/brands/larkwell", body), HttpStatusCode.UnprocessableEntity, "invalid")
        val problems = refused["details"]!!.jsonObject["problems"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("template \"$id\" is not one of: ${builtInTemplateIds.joinToString()}"), problems)
        assertEquals(before, withContext(Dispatchers.IO) { Files.readString(app.brands.brandFile("larkwell")) })
        assertEquals(0L, app.brands.readMeta("larkwell")!!.revision)

        // A new kit is refused the same way.
        val logo = client.uploadLogo("newbrand")
        val created = assertError(client.postJson("/api/brands", create("newbrand", input { copy(template = id) }, meta("newbrand", logo.id))), HttpStatusCode.UnprocessableEntity, "invalid")
        assertTrue(created["details"]!!.jsonObject["problems"]!!.jsonArray.any { it.jsonPrimitive.content.contains("template \"$id\"") })
        assertFalse(Files.exists(app.brands.dir("newbrand")))
    }

    @Test
    fun `changing the primary logo rewrites the logo path`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val replacement = client.uploadLogo("larkwell")
        val current = studioJson.decodeFromString<BrandView>(client.getText("/api/brands/larkwell"))
        val body = studioJson.encodeToString(
            UpdateBrandRequest(
                0,
                current.brand,
                current.meta.copy(
                    logoAssets = mapOf(LogoVariant.PRIMARY to replacement.id, LogoVariant.DARK to replacement.id)
                )
            )
        )
        assertEquals(HttpStatusCode.OK, client.putJson("/api/brands/larkwell", body).status)
        val brand = app.brands.readBrand("larkwell")!!
        assertEquals("../../assets/${replacement.id}/original.png", brand.logo)
        assertEquals(mapOf("dark" to "../../assets/${replacement.id}/original.png"), brand.logos)
    }

    @Test
    fun `a brand kit that campaigns use cannot be deleted, an unused one can`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val error = assertError(client.delete("/api/brands/larkwell"), HttpStatusCode.Conflict, "brand_in_use")
        assertEquals(
            listOf("summer-refresh"),
            error["details"]!!.jsonObject["campaignIds"]!!.jsonArray.map { it.jsonPrimitive.content }
        )
        assertTrue(app.brands.exists("larkwell"))

        val logo = client.uploadLogo("newbrand")
        client.postJson("/api/brands", create("newbrand", input(), meta("newbrand", logo.id)))
        assertEquals(HttpStatusCode.NoContent, client.delete("/api/brands/newbrand").status)
        assertFalse(Files.exists(app.brands.dir("newbrand")))
        assertNotNull(app.assets.get(logo.id), "the library keeps the assets")
        assertError(client.delete("/api/brands/newbrand"), HttpStatusCode.NotFound, "not_found")
    }

    @Test
    fun `the palette suggestion finds the main colors of a picture and says how`() = testApplication {
        application { studioModule(seededApp(dir)) }
        val image = BufferedImage(100, 50, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.color = Color(0xFF0000)
        g.fillRect(0, 0, 50, 50)
        g.color = Color(0x0000FF)
        g.fillRect(50, 0, 50, 50)
        g.dispose()
        val png = withContext(Dispatchers.IO) { ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray() }
        val asset = studioJson.decodeFromString<Asset>(client.upload(png, "two.png", uploadMeta()).bodyAsText())
        val response = client.get("/api/brands/larkwell/palette-suggestion?assetId=${asset.id}")
        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        val body = response.bodyAsText().let { studioJson.parseToJsonElement(it).jsonObject }
        assertEquals("k-means on opaque pixels", body["method"]!!.jsonPrimitive.content)
        assertEquals(setOf("#FF0000", "#0000FF"), body["colors"]!!.jsonArray.map { it.jsonPrimitive.content }.toSet())

        assertError(client.get("/api/brands/ghost/palette-suggestion?assetId=${asset.id}"), HttpStatusCode.NotFound, "not_found")
        assertError(client.get("/api/brands/larkwell/palette-suggestion?assetId=ast_k2m9q4x1c8p7"), HttpStatusCode.NotFound, "not_found")
        assertError(client.get("/api/brands/larkwell/palette-suggestion?assetId=nope"), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.get("/api/brands/larkwell/palette-suggestion"), HttpStatusCode.BadRequest, "bad_request")
        val clearImage = withContext(Dispatchers.IO) { ByteArrayOutputStream().also { ImageIO.write(BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB), "png", it) }.toByteArray() }
        val clear = studioJson.decodeFromString<Asset>(client.upload(clearImage, "clear.png", uploadMeta()).bodyAsText())
        assertError(client.get("/api/brands/larkwell/palette-suggestion?assetId=${clear.id}"), HttpStatusCode.UnprocessableEntity, "invalid")
    }

    // ---- S1: what reviews and approvals are sealed to

    private val logoRef = "ast_k2m9q4x1c8p7"
    private val summer = "summer-refresh"

    private suspend fun HttpClient.brandView(id: String) = studioJson.decodeFromString<BrandView>(
        getText("/api/brands/$id")
    )

    private suspend fun HttpClient.saveKit(
        id: String,
        view: BrandView,
        brand: BrandInput = view.brand,
        meta: BrandKitMeta = view.meta,
        base: Long = view.meta.revision
    ) = putJson("/api/brands/$id", studioJson.encodeToString(UpdateBrandRequest(base, brand, meta)))

    private suspend fun HttpClient.checkKit(
        id: String,
        view: BrandView,
        brand: BrandInput = view.brand,
        meta: BrandKitMeta = view.meta,
        base: Long = view.meta.revision
    ) = postJson("/api/brands/$id/save-check", studioJson.encodeToString(UpdateBrandRequest(base, brand, meta)))

    /**
     * Three creatives of the Larkwell campaign are built, two reviewed (one passing, one with a warning) and the first
     * approved.
     */
    private fun reviewedAndApproved(app: StudioApp): List<DocKey> {
        val c = app.campaigns.require(summer)
        val keys = app.campaignViews.expectedKeys(c).take(3)
        keys.forEach { app.documents.write(c.id, it, documentReferencing(logoRef)) }
        stamp(app, keys)
        return keys
    }

    /**
     * The reviews and the approval written again for the brand kit as it is now (what a person doing a new review and
     * approval leaves).
     */
    private fun stamp(app: StudioApp, keys: List<DocKey>) {
        app.reviews.writeReview(summer, keys[0], app.reviewOf(summer, keys[0], Status.PASS))
        app.reviews.writeReview(summer, keys[1], app.reviewOf(summer, keys[1], Status.WARNING))
        app.reviews.approve(summer, app.approvalOf(summer, keys[0]))
    }

    private fun jsonOf(text: String) = studioJson.parseToJsonElement(text).jsonObject

    @Test
    fun `a kit and what the page needs of it carry a seal revision, which is 0 when the kit is made and is never taken from the client`() = testApplication {
        val app = testApp(dir)
        application { studioModule(app) }
        val logo = client.uploadLogo("newbrand")
        val sent = meta("newbrand", logo.id).copy(sealRevision = 41)
        val view = studioJson.decodeFromString<BrandView>(
            client.postJson("/api/brands", create("newbrand", input(), sent)).bodyAsText()
        )
        assertEquals(0L, view.meta.revision)
        assertEquals(0L, view.meta.sealRevision)
        val saved = studioJson.decodeFromString<BrandView>(
            client.saveKit("newbrand", view, meta = view.meta.copy(voice = "Plain", sealRevision = 99)).bodyAsText()
        )
        assertEquals(1L, saved.meta.revision)
        assertEquals(0L, saved.meta.sealRevision, "a value from the client is ignored")
    }

    @Test
    fun `a change to a field nothing draws or reviews moves the revision and not the seal, and every review and approval still counts`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val keys = reviewedAndApproved(app)
        val reference = app.brands.readMeta("migasol")!!.logoAssets.values.first()
        val changes = listOf<Pair<String, (BrandView) -> Pair<BrandInput, BrandKitMeta>>>(
            "voice" to { v -> v.brand to v.meta.copy(voice = "Plain and warm") },
            "tone" to { v -> v.brand to v.meta.copy(tone = "Friendly") },
            "guidelines" to { v -> v.brand to v.meta.copy(guidelines = "Keep it short") },
            "approvedMessaging" to { v -> v.brand to v.meta.copy(approvedMessaging = listOf("Made with care")) },
            "packagingReferences" to { v -> v.brand to v.meta.copy(packagingReferences = listOf(reference)) },
            "meta.name" to { v -> v.brand to v.meta.copy(name = "Larkwell Studio") },
            "brand.name" to { v -> v.brand.copy(name = "Larkwell Foods") to v.meta },
            "imageStyle" to { v -> v.brand.copy(imageStyle = v.brand.imageStyle + ", one more word") to v.meta },
            "promptTemplate" to { v -> v.brand.copy(promptTemplate = "A photo of {product}. Style: {style}.") to v.meta },
            "template" to { v -> v.brand.copy(template = "orbit") to v.meta },
            "formats" to { v -> v.brand.copy(formats = listOf("story")) to v.meta }
        )

        for ((label, change) in changes) {
            val before = client.brandView("larkwell")
            val (brand, meta) = change(before)
            val answer = client.saveKit("larkwell", before, brand, meta)
            assertEquals(HttpStatusCode.OK, answer.status, "$label: " + answer.bodyAsText())
            val after = studioJson.decodeFromString<BrandView>(answer.bodyAsText())
            assertEquals(before.meta.revision + 1, after.meta.revision, "$label: the revision moved")
            assertEquals(before.meta.seal, after.meta.seal, "$label: the seal did not")
            assertEquals(before.meta.sealRevision, after.meta.sealRevision, label)
            val counts = jsonOf(client.getText("/api/campaigns/$summer")).getValue("counts").jsonObject
            assertEquals("1", counts.getValue("approved").jsonPrimitive.content, "$label: the approval counts in the campaign's counts")
            assertEquals("2", counts.getValue("reviewed").jsonPrimitive.content, "$label: the reviews count")
            val cells = jsonOf(client.getText("/api/campaigns/$summer/matrix"))
                .getValue("cells")
                .jsonArray
                .map { it.jsonObject }
                .associateBy { it.getValue("key").jsonPrimitive.content }
            assertEquals(
                "true",
                cells.getValue(keys[0].toString()).getValue("approved").jsonPrimitive.content,
                "$label: approved in the matrix"
            )
            val review = jsonOf(client.getText("/api/campaigns/$summer/documents/${keys[0]}/review"))
            assertEquals("false", review.getValue("stale").jsonPrimitive.content, "$label: GET review is not stale")
        }
    }

    @Test
    fun `a change to a field that drawing, layout or review reads moves the revision and the seal, and takes every approval and review away as a kit change`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val keys = reviewedAndApproved(app)
        val second = client.uploadLogo("larkwell")
        // A palette and a pair of typefaces to change one field of, set first.
        val start = client.brandView("larkwell")
        client.saveKit(
            "larkwell",
            start,
            start.brand.copy(
                colors = BrandColors("#112233", "#445566", "#FFFFFF", "#101010", "#FFFFFF"),
                typography = Typography(FontRef("Inter", 600), FontRef("Inter", 400))
            ),
            start.meta
        )
        val changes = listOf<Pair<String, (BrandView) -> Pair<BrandInput, BrandKitMeta>>>(
            "textColor" to { v -> v.brand.copy(textColor = "#EEEEEE") to v.meta },
            "accentColor" to { v -> v.brand.copy(accentColor = "#00AA55") to v.meta },
            "colors.ink" to { v -> v.brand.copy(colors = v.brand.colors!!.copy(ink = "#202020")) to v.meta },
            "typography.display weight" to { v -> v.brand.copy(typography = v.brand.typography!!.copy(display = FontRef("Inter", 700))) to v.meta },
            "prohibitedWords" to { v -> v.brand.copy(prohibitedWords = v.brand.prohibitedWords + "zzzz") to v.meta },
            "prohibitedWordsByLocale" to { v -> v.brand.copy(prohibitedWordsByLocale = mapOf("es-MX" to listOf("zzzz"))) to v.meta },
            "adCopy" to { v -> v.brand.copy(adCopy = v.brand.adCopy + ("en" to AdCopy(cta = "Buy it now"))) to v.meta },
            "logoAssets.secondary" to { v -> v.brand to v.meta.copy(logoAssets = v.meta.logoAssets + (LogoVariant.SECONDARY to second.id)) }
        )

        for ((label, change) in changes) {
            stamp(app, keys)
            assertEquals(
                "1",
                jsonOf(client.getText("/api/campaigns/$summer"))
                    .getValue("counts")
                    .jsonObject
                    .getValue("approved")
                    .jsonPrimitive.content,
                "$label: approved before"
            )
            val before = client.brandView("larkwell")
            val (brand, meta) = change(before)
            val answer = client.saveKit("larkwell", before, brand, meta)
            assertEquals(HttpStatusCode.OK, answer.status, "$label: " + answer.bodyAsText())
            val after = studioJson.decodeFromString<BrandView>(answer.bodyAsText())
            assertEquals(before.meta.revision + 1, after.meta.revision, "$label: the revision moved")
            assertEquals(before.meta.seal + 1, after.meta.seal, "$label: and so did the seal")
            val counts = jsonOf(client.getText("/api/campaigns/$summer")).getValue("counts").jsonObject
            assertEquals("0", counts.getValue("approved").jsonPrimitive.content, "$label: the approval no longer counts")
            assertEquals("0", counts.getValue("reviewed").jsonPrimitive.content, "$label: nor do the reviews")
            val review = jsonOf(client.getText("/api/campaigns/$summer/documents/${keys[0]}/review"))
            assertEquals("true", review.getValue("stale").jsonPrimitive.content, label)
            assertEquals("brandKitChanged", review.getValue("staleReason").jsonPrimitive.content, label)
        }
    }

    @Test
    fun `a save that changes nothing writes nothing and moves neither number, and two saves on one revision are a conflict even when both are meta only`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        reviewedAndApproved(app)
        val view = client.brandView("larkwell")
        val (brandBefore, kitBefore) = withContext(Dispatchers.IO) {
            Files.readAllBytes(app.brands.brandFile("larkwell")) to Files.readAllBytes(app.brands.dir("larkwell").resolve("kit.json"))
        }
        assertEquals(HttpStatusCode.OK, client.saveKit("larkwell", view).status)
        val (brandAfter, kitAfter) = withContext(Dispatchers.IO) {
            Files.readAllBytes(app.brands.brandFile("larkwell")) to Files.readAllBytes(app.brands.dir("larkwell").resolve("kit.json"))
        }
        assertTrue(
            brandBefore.contentEquals(brandAfter),
            "brand.json is the same bytes"
        )
        assertTrue(
            kitBefore.contentEquals(kitAfter),
            "kit.json is the same bytes"
        )
        assertEquals(
            view.meta.revision to view.meta.seal,
            app.brands.readMeta("larkwell")!!.let { it.revision to it.seal }
        )
        // Two pages that opened the kit at the same revision, each changing a word nothing draws: the second one is
        // refused.
        assertEquals(HttpStatusCode.OK, client.saveKit("larkwell", view, meta = view.meta.copy(voice = "One")).status)
        val error = assertError(
            client.saveKit("larkwell", view, meta = view.meta.copy(tone = "Two")),
            HttpStatusCode.Conflict,
            "revision_conflict"
        )
        assertEquals(
            view.meta.revision + 1,
            error.getValue("details").jsonObject.getValue("currentRevision").jsonPrimitive.content.toLong()
        )
    }

    // ---- S1b: the problems of a save, with their fields

    private fun issuesOf(error: JsonObject): List<InputProblem> =
        studioJson.decodeFromJsonElement(
            ListSerializer(InputProblem.serializer()),
            error.getValue("details").jsonObject.getValue("issues")
        )

    private fun problemsOf(error: JsonObject) = error.getValue("details").jsonObject.getValue("problems").jsonArray.map { it.jsonPrimitive.content }

    @Test
    fun `a refused save says for each problem which field it is about and of what kind, parallel to the sentences`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val view = client.brandView("larkwell")

        val blankName = assertError(
            client.saveKit("larkwell", view, view.brand.copy(name = " ")),
            HttpStatusCode.UnprocessableEntity,
            "invalid"
        )
        assertEquals(listOf(InputProblem("name", ProblemKind.BLANK, "name must not be blank")), issuesOf(blankName))
        assertEquals(problemsOf(blankName), issuesOf(blankName).map { it.message })

        val noCta = assertError(
            client.saveKit("larkwell", view, view.brand.copy(adCopy = mapOf("es-MX" to AdCopy(cta = "")))),
            HttpStatusCode.UnprocessableEntity,
            "invalid"
        )
        assertEquals(
            listOf(InputProblem("adCopy.cta", ProblemKind.BLANK, "adCopy[es-MX].cta must not be blank", key = "es-MX")),
            issuesOf(noCta)
        )

        val weight = assertError(
            client.saveKit(
                "larkwell",
                view,
                view.brand.copy(typography = Typography(FontRef("Inter", 300), FontRef("Inter", 400)))
            ),
            HttpStatusCode.UnprocessableEntity,
            "invalid"
        )
        assertEquals(listOf("typography.display" to ProblemKind.UNKNOWN), issuesOf(weight).map { it.field to it.kind })
        assertEquals(problemsOf(weight), issuesOf(weight).map { it.message })

        // Several at once, in the order of the sentences, and each answer carries both lists the same length.
        val many = assertError(
            client.saveKit(
                "larkwell",
                view,
                view.brand.copy(
                    textColor = "white",
                    imageStyle = " ",
                    template = "block",
                    formats = listOf("nonesuch", "5x5"),
                    prohibitedWords = listOf("")
                ),
                view.meta.copy(
                    logoAssets = mapOf(LogoVariant.SECONDARY to "ast_k2m9q4x1c8p7"),
                    packagingReferences = listOf("ast_zzzzzzzzzzzz")
                )
            ),
            HttpStatusCode.UnprocessableEntity, "invalid"
        )
        assertEquals(problemsOf(many), issuesOf(many).map { it.message })
        val shape = issuesOf(many).map { Triple(it.field, it.kind, it.key ?: it.index) }
        assertTrue(Triple("logoAssets", ProblemKind.UNKNOWN, "secondary") in shape, shape.toString())
        assertTrue(Triple("logoAssets", ProblemKind.BLANK, "primary") in shape, shape.toString())
        assertTrue(Triple("packagingReferences", ProblemKind.UNKNOWN, "ast_zzzzzzzzzzzz") in shape, shape.toString())
        assertTrue(Triple("template", ProblemKind.UNKNOWN, null) in shape, shape.toString())
    }

    @Test
    fun `the problems of a new kit carry their fields as well, and a loader problem about a logo is a problem of logoAssets`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val logo = client.uploadLogo("newbrand")
        // The studio's own checks (a format that is not one) come first, and the pipeline's loader is asked only when
        // they pass.
        val badFormat = assertError(
            client.postJson(
                "/api/brands",
                create("newbrand", input().copy(formats = listOf("nonesuch")), meta("newbrand", logo.id))
            ),
            HttpStatusCode.UnprocessableEntity,
            "invalid"
        )
        assertEquals(
            listOf(InputProblem("formats", ProblemKind.UNKNOWN, problemsOf(badFormat).single(), index = 0)),
            issuesOf(badFormat)
        )
        val bad = assertError(
            client.postJson(
                "/api/brands",
                create(
                    "newbrand",
                    input(textColor = "white").copy(
                        colors = BrandColors("#112233", "red", "#FFFFFF", "#000000", "#FFFFFF")
                    ),
                    meta("newbrand", logo.id)
                )
            ),
            HttpStatusCode.UnprocessableEntity,
            "invalid"
        )
        assertEquals(problemsOf(bad), issuesOf(bad).map { it.message })
        val found = issuesOf(bad).map { it.field to it.kind }
        assertEquals(listOf("textColor" to ProblemKind.INVALID, "colors.secondary" to ProblemKind.INVALID), found)
        // A logo asset that cannot be read as a picture is the loader's problem about "logo", said as the kit's
        // logoAssets primary.
        val notAPicture = studioJson.decodeFromString<Asset>(
            client.upload(pngBytes(120, 60), "x.png", uploadMeta(brandId = "newbrand", kind = "logo")).bodyAsText()
        )
        withContext(Dispatchers.IO) { Files.write(app.assets.originalPath(notAPicture), byteArrayOf(1, 2, 3)) }
        val unreadable = assertError(
            client.postJson("/api/brands", create("newbrand", input(), meta("newbrand", notAPicture.id))),
            HttpStatusCode.UnprocessableEntity,
            "invalid"
        )
        assertEquals(
            listOf(Triple("logoAssets", ProblemKind.INVALID, "primary")),
            issuesOf(unreadable).map { Triple(it.field, it.kind, it.key) }
        )
        assertFalse(Files.exists(app.brands.dir("newbrand")), "nothing is left of the refused kit")
    }

    // ---- S1c: what a save would do

    private fun checkOf(text: String) = studioJson.decodeFromString<BrandSaveCheck>(text)

    @Test
    fun `asked before a save, a change nothing draws resets nothing and a change that is drawn lists the campaigns whose reviews and approvals it would take`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        reviewedAndApproved(app)
        // A second campaign of the kit that has nothing reviewed or approved is not listed.
        assertEquals(HttpStatusCode.Created, client.postJson("/api/campaigns", campaignJson("quiet-one")).status)
        val view = client.brandView("larkwell")
        assertEquals(
            BrandSaveCheck(false, emptyList()),
            checkOf(client.checkKit("larkwell", view, meta = view.meta.copy(voice = "Plain")).bodyAsText())
        )
        assertEquals(
            BrandSaveCheck(false, emptyList()),
            checkOf(client.checkKit("larkwell", view, view.brand.copy(imageStyle = "other style")).bodyAsText())
        )
        assertEquals(
            BrandSaveCheck(false, emptyList()),
            checkOf(client.checkKit("larkwell", view).bodyAsText()),
            "a byte-identical save resets nothing"
        )
        val sealed = checkOf(client.checkKit("larkwell", view, view.brand.copy(accentColor = "#00AA55")).bodyAsText())
        assertEquals(
            BrandSaveCheck(true, listOf(BrandSaveImpact(summer, "Summer Refresh", reviewed = 2, approved = 1))),
            sealed
        )
    }

    @Test
    fun `the check writes nothing and calls nothing, and answers the PUT's own 422, 409 and 404`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        reviewedAndApproved(app)
        val calls = mutableListOf<String>()
        app.hooks.brandSaved = { _, _ -> calls += "saved" }
        app.hooks.brandCopyChanged = { calls += "copy" }
        val folder = app.brands.dir("larkwell")
        fun snapshot() = Files.walk(folder).use { s -> s.filter { Files.isRegularFile(it) }.toList().associate { folder.relativize(it).toString() to Files.readAllBytes(it).toList() } }
        val before = snapshot()
        val view = client.brandView("larkwell")
        val changed = view.brand.copy(accentColor = "#00AA55", adCopy = mapOf("en" to AdCopy(cta = "Go")))
        assertEquals(HttpStatusCode.OK, client.checkKit("larkwell", view, changed).status)
        assertEquals(before, snapshot(), "kit.json and brand.json are the same bytes, and no other file appeared")
        assertEquals(view.meta.revision, app.brands.readMeta("larkwell")!!.revision)
        assertEquals(emptyList(), calls, "no hook was called")

        // The same refusals as the PUT, for the same body.
        val invalid = view.brand.copy(accentColor = "orange", name = " ")
        val checked = assertError(client.checkKit("larkwell", view, invalid), HttpStatusCode.UnprocessableEntity, "invalid")
        val put = assertError(client.saveKit("larkwell", view, invalid), HttpStatusCode.UnprocessableEntity, "invalid")
        assertEquals(issuesOf(put), issuesOf(checked))
        assertEquals(problemsOf(put), problemsOf(checked))
        assertEquals(
            listOf("name" to ProblemKind.BLANK, "accentColor" to ProblemKind.INVALID),
            issuesOf(checked).map { it.field to it.kind }
        )
        assertEquals(HttpStatusCode.Conflict, client.checkKit("larkwell", view, changed, base = view.meta.revision + 5).status)
        assertError(client.checkKit("larkwell", view, changed, base = view.meta.revision + 5), HttpStatusCode.Conflict, "revision_conflict")
        assertError(client.checkKit("ghost", view, changed), HttpStatusCode.NotFound, "not_found")
        assertError(client.postJson("/api/brands/larkwell/save-check", "{}"), HttpStatusCode.BadRequest, "bad_request")
    }

    @Test
    fun `a save that changes the brand's default button text or legal line tells the production code, and one that changes anything else does not`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val calls = mutableListOf<String>()
        app.hooks.brandCopyChanged = { calls += it }
        val view = client.brandView("larkwell")
        assertEquals(
            HttpStatusCode.OK,
            client.saveKit("larkwell", view, view.brand.copy(accentColor = "#00AA55")).status
        )
        assertEquals(emptyList(), calls)
        val now = client.brandView("larkwell")
        assertEquals(
            HttpStatusCode.OK,
            client
                .saveKit("larkwell", now, now.brand.copy(adCopy = now.brand.adCopy + ("en" to AdCopy(cta = "Go now"))))
                .status
        )
        assertEquals(listOf("larkwell"), calls)
    }

    @Test
    fun `a save that changes the brand's colors or typography tells the production code, and one that changes only words, a picture or the prompt does not`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val calls = mutableListOf<String>()
        app.hooks.brandLookChanged = { calls += it }
        val view = client.brandView("larkwell")
        assertEquals(
            HttpStatusCode.OK,
            client.saveKit(
                "larkwell",
                view,
                view.brand.copy(
                    imageStyle = "another style",
                    prohibitedWords = listOf("cure"),
                    adCopy = mapOf("en" to AdCopy(cta = "Go"))
                )
            ).status
        )
        assertEquals(
            HttpStatusCode.OK,
            client.saveKit("larkwell", client.brandView("larkwell")).status,
            "a save that changes nothing"
        )
        assertEquals(emptyList(), calls)

        val accent = client.brandView("larkwell")
        assertEquals(
            HttpStatusCode.OK,
            client.saveKit("larkwell", accent, accent.brand.copy(accentColor = "#00AA55")).status
        )
        assertEquals(listOf("larkwell"), calls, "the accent color")
        val palette = client.brandView("larkwell")
        assertEquals(
            HttpStatusCode.OK,
            client.saveKit(
                "larkwell",
                palette,
                palette.brand.copy(colors = BrandColors("#112233", "#223344", "#FFFFFF", "#000000", "#FFFFFF"))
            ).status
        )
        assertEquals(listOf("larkwell", "larkwell"), calls, "the palette")
        val faces = client.brandView("larkwell")
        assertEquals(
            HttpStatusCode.OK,
            client.saveKit(
                "larkwell",
                faces,
                faces.brand.copy(typography = Typography(FontRef("Oswald", 700), FontRef("Inter", 500)))
            ).status
        )
        assertEquals(listOf("larkwell", "larkwell", "larkwell"), calls, "the typography")
    }
}
