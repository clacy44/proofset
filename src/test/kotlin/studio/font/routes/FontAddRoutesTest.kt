package io.github.clacy44.creative.studio.font.routes

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.model.Typography
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.approvalOf
import io.github.clacy44.creative.studio.asset.routes.readLimited
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.brand.model.BrandView
import io.github.clacy44.creative.studio.brand.model.UpdateBrandRequest
import io.github.clacy44.creative.studio.brand.model.seal
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.examplesFolder
import io.github.clacy44.creative.studio.font.StudioLog
import io.github.clacy44.creative.studio.font.marble
import io.github.clacy44.creative.studio.font.model.FontImpact
import io.github.clacy44.creative.studio.font.model.FontScope
import io.github.clacy44.creative.studio.font.quartz
import io.github.clacy44.creative.studio.font.store.FontStore
import io.github.clacy44.creative.studio.getText
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.reviewOf
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.ByteReadChannel
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.io.Buffer
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir

private const val MEGABYTE = 1024 * 1024
private const val FONT_TOO_LARGE = "That file is larger than 10 MB."
private const val HEADLINE_NOT_ALLOWED = "is not one of the fonts this brand kit can use"
private const val NOT_LOADED = "which cannot be loaded now"

/** The routes of the fonts people add, where an add or a removal reaches into the brand kits and their creatives. */
class FontAddRoutesTest {
    @TempDir
    lateinit var dir: Path

    private fun filePart(name: String) = Headers.build {
        append(HttpHeaders.ContentType, "application/octet-stream")
        append(HttpHeaders.ContentDisposition, "filename=\"$name\"")
    }

    private suspend fun HttpClient.postFont(url: String, bytes: ByteArray): HttpResponse = submitFormWithBinaryData(
        url = url,
        formData = formData {
            append("file", bytes, filePart("upload.ttf"))
            append("rights", "confirmed")
        }
    )

    private fun kitFiles(app: StudioApp): Map<String, String> =
        app.brands.ids().associateWith { Files.readString(app.workspace.resolve("brands", it, "kit.json")) }

    private fun sealOf(app: StudioApp, brandId: String) = app.brands.readMeta(brandId)!!.seal

    private fun pending(app: StudioApp, scope: FontScope) = FontStore(app.workspace).index(scope).map { it.weight to it.pending }

    /** The hooks of the production code, counted: the kit-saved and the look-changed ones still run. */
    private class Counted(app: StudioApp) {
        val saved = mutableListOf<String>()
        val looks = mutableListOf<String>()

        init {
            val savedBefore = app.hooks.brandSaved
            val looksBefore = app.hooks.brandLookChanged
            app.hooks.brandSaved = { before, after ->
                saved += after.id
                savedBefore(before, after)
            }
            app.hooks.brandLookChanged = { id ->
                looks += id
                looksBefore(id)
            }
        }
    }

    private fun sealsOf(app: StudioApp) = listOf("larkwell", "migasol").associateWith { sealOf(app, it) }

    private fun restart() = StudioApp(StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, examplesFolder), emptyMap())

    /** Names Quartz 500 as the headline font of the kit larkwell and takes away its own font file, so that it cannot be loaded. */
    private suspend fun makeUnloadable(app: StudioApp) {
        val kit = app.brands.readBrand("larkwell")!!
        val meta = app.brands.readMeta("larkwell")!!
        app.brands.write("larkwell", kit.copy(typography = Typography(FontRef("Quartz", 500), FontRef("Inter", 400))), meta)
        Files.delete(app.brands.fontFile("larkwell"))
        app.renderContexts.invalidate("larkwell")
        assertFailsWith<ApiException> { app.renderContexts.forBrand("larkwell") }
    }

    private fun approve(app: StudioApp, campaignId: String, key: DocKey) {
        app.reviews.writeReview(campaignId, key, app.reviewOf(campaignId, key, Status.PASS))
        app.reviews.approve(campaignId, app.approvalOf(campaignId, key))
    }

    @Test
    fun `an add that gives a creative the weight it named moves that kit's seal and look, and is answered with the kit`() =
        testApplication {
            val app = realApp(dir)
            application { studioModule(app) }
            val counted = Counted(app)
            assertEquals(HttpStatusCode.Created, client.postFont("/api/studio-fonts", marble(500)).status)
            app.documents.write(GOLDEN, square, documentSetIn(FontRef("Marble", 800)))
            approve(app, GOLDEN, square)
            assertEquals(1, app.campaignViews.counts(app.campaigns.require(GOLDEN)).approved)
            val before = app.brands.readMeta("migasol")!!

            val answer = client.postFont("/api/studio-fonts", marble(800))
            val body = answer.bodyAsText().obj()
            val after = app.brands.readMeta("migasol")!!

            assertEquals(HttpStatusCode.Created, answer.status)
            assertEquals(
                setOf("id", "family", "weight", "italic", "sha256", "bytes", "addedAt", "rightsConfirmed", "state", "changed"),
                body.keys
            )
            val changed = body.getValue("changed").jsonArray.single().jsonObject
            val shown = listOf("brandId", "name", "creatives").map { changed.getValue(it).jsonPrimitive.content }
            assertEquals(listOf("migasol", before.name, "1"), shown)
            assertEquals(before.seal + 1, after.seal)
            assertEquals(before.revision, after.revision)
            assertEquals(0, app.campaignViews.counts(app.campaigns.require(GOLDEN)).approved, "the approval made before no longer counts")
            assertEquals(listOf("migasol"), counted.looks)
            assertEquals(listOf("migasol"), counted.saved)
            assertEquals(listOf(500 to false, 800 to false), pending(app, FontScope.Studio))
        }

    @Test
    fun `an add that changes nothing drawn, and a removal that is let through, leave every kit file as it was`() =
        testApplication {
            val app = realApp(dir)
            application { studioModule(app) }
            val counted = Counted(app)
            val start = kitFiles(app)

            assertEquals(HttpStatusCode.Created, client.postFont("/api/studio-fonts", marble(500)).status)
            app.documents.write(GOLDEN, square, documentSetIn(FontRef("Marble", 500)))
            val answer = client.postFont("/api/studio-fonts", marble(700)).bodyAsText().obj()

            assertEquals(emptyList(), answer.getValue("changed").jsonArray.toList())
            assertEquals(start, kitFiles(app))
            assertEquals(HttpStatusCode.NoContent, client.delete("/api/studio-fonts/${answer.getValue("id").jsonPrimitive.content}").status)
            assertEquals(start, kitFiles(app))
            assertEquals(emptyList(), counted.saved + counted.looks)
        }

    @Test
    fun `an add to one kit moves only that kit's seal, and a creative of another kit naming the family is left alone`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        assertEquals(HttpStatusCode.Created, client.postFont("/api/brands/larkwell/fonts", quartz(500)).status)
        val campaign = app.campaigns.all().first { it.brandId == "larkwell" }
        val key = app.campaignViews.expectedKeys(campaign).first()
        app.documents.write(campaign.id, key, documentSetIn(FontRef("Quartz", 800)))
        app.documents.write(GOLDEN, square, documentSetIn(FontRef("Quartz", 800)))
        val others = kitFiles(app) - "larkwell"
        val before = sealOf(app, "larkwell")

        val changed = client.postFont("/api/brands/larkwell/fonts", quartz(800)).bodyAsText().obj().getValue("changed").jsonArray

        assertEquals(listOf("larkwell"), changed.map { it.jsonObject.getValue("brandId").jsonPrimitive.content })
        assertEquals(before + 1, sealOf(app, "larkwell"))
        assertEquals(others, kitFiles(app) - "larkwell")
    }

    @Test
    fun `the seal has not moved when the font is published, and moves once after it`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.postFont("/api/studio-fonts", marble(500))
        app.documents.write(GOLDEN, square, documentSetIn(FontRef("Marble", 800)))
        val start = sealOf(app, "migasol")
        val generation = app.fontLibrary.generation
        var sealInGap = -1L
        var generationInGap = -1L
        app.hooks.fontAddPublished = {
            sealInGap = sealOf(app, "migasol")
            generationInGap = app.fontLibrary.generation
        }

        client.postFont("/api/studio-fonts", marble(800))

        assertEquals(start, sealInGap, "the seal moves after the publish, never before it")
        assertEquals(generation + 1, generationInGap)
        assertEquals(start + 1, sealOf(app, "migasol"))
    }

    @Test
    fun `a kit saved between the publish and the seal moving is not moved again by the add, which its own move already covers`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.postFont("/api/studio-fonts", marble(500))
        app.documents.write(GOLDEN, square, documentSetIn(FontRef("Marble", 800)))
        val start = sealOf(app, "migasol")
        app.hooks.fontAddPublished = {
            val view = studioJson.decodeFromString<BrandView>(client.getText("/api/brands/migasol"))
            val request = UpdateBrandRequest(view.meta.revision, view.brand.copy(accentColor = "#00AA55"), view.meta)

            assertEquals(HttpStatusCode.OK, client.putJson("/api/brands/migasol", studioJson.encodeToString(request)).status)
        }

        assertEquals(HttpStatusCode.Created, client.postFont("/api/studio-fonts", marble(800)).status)

        assertEquals(start + 1, sealOf(app, "migasol"), "the save moved the seal past the one recorded, so the add leaves it")
    }

    @Test
    fun `an add whose settling fails is still answered 201, stays pending, warns, and the next start settles it once`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.postFont("/api/studio-fonts", marble(500))
        app.documents.write(GOLDEN, square, documentSetIn(FontRef("Marble", 800)))
        val start = sealOf(app, "migasol")
        app.hooks.fontAddPublished = { error("the seal cannot be moved") }

        StudioLog().use { log ->
            assertEquals(HttpStatusCode.Created, client.postFont("/api/studio-fonts", marble(800)).status)
            val warning = "WARN The font Marble 800 was added, but what it changes in the brand kits"
            assertTrue(log.messages.any { it.startsWith(warning) }, log.messages.toString())
        }

        assertEquals(listOf(500 to false, 800 to true), pending(app, FontScope.Studio))
        assertEquals(start, sealOf(app, "migasol"))

        val restarted = StudioApp(StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, examplesFolder), emptyMap())

        assertEquals(start + 1, sealOf(restarted, "migasol"))
        assertEquals(listOf(500 to false, 800 to false), pending(restarted, FontScope.Studio))

        StudioApp(StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, examplesFolder), emptyMap())
        assertEquals(start + 1, sealOf(restarted, "migasol"), "a settled font is not settled again")
    }

    @Test
    fun `a kit save checked before a removal and written after it is checked again, refused, and the stored kit put back`() =
        testApplication {
            val app = realApp(dir)
            application { studioModule(app) }
            val id = client.postFont("/api/brands/larkwell/fonts", quartz()).bodyAsText().obj().getValue("id").jsonPrimitive.content
            val view = studioJson.decodeFromString<BrandView>(client.getText("/api/brands/larkwell"))
            val named = Typography(FontRef("Quartz", 500), FontRef("Inter", 400))
            var removal: HttpStatusCode? = null
            app.hooks.brandKitChecked = { runBlocking { removal = client.delete("/api/brands/larkwell/fonts/$id").status } }

            val answer = client.putJson(
                "/api/brands/larkwell",
                studioJson.encodeToString(UpdateBrandRequest(view.meta.revision, view.brand.copy(typography = named), view.meta))
            )

            assertEquals(HttpStatusCode.NoContent, removal)
            assertTrue(assertError(answer, HttpStatusCode.UnprocessableEntity, "invalid").toString().contains(HEADLINE_NOT_ALLOWED))
            val stored = studioJson.decodeFromString<BrandView>(client.getText("/api/brands/larkwell"))
            assertEquals(view.brand.typography, stored.brand.typography)
            assertEquals(view.meta.revision, stored.meta.revision)
        }

    @Test
    fun `a kit that cannot be loaded still holds a font its typography names, and one a creative of it names outright`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val id = client.postFont("/api/brands/larkwell/fonts", quartz()).bodyAsText().obj().getValue("id").jsonPrimitive.content
        val kit = app.brands.readBrand("larkwell")!!
        val meta = app.brands.readMeta("larkwell")!!
        app.brands.write("larkwell", kit.copy(typography = Typography(FontRef("Quartz", 500), FontRef("Inter", 400))), meta)
        Files.delete(app.brands.fontFile("larkwell"))
        app.renderContexts.invalidate("larkwell")
        assertFailsWith<ApiException> { app.renderContexts.forBrand("larkwell") }

        val typography = assertError(client.delete("/api/brands/larkwell/fonts/$id"), HttpStatusCode.Conflict, "font_in_use")
        val headline = "Quartz, weight 500, is the headline font of ${meta.name}. Choose another font there first."
        assertEquals(headline, typography.getValue("message").jsonPrimitive.content)

        app.brands.write("larkwell", kit.copy(typography = Typography(FontRef("Inter", 700), FontRef("Inter", 400))), meta)
        val campaign = app.campaigns.all().first { it.brandId == "larkwell" }
        app.documents.write(campaign.id, app.campaignViews.expectedKeys(campaign).first(), documentSetIn(FontRef("Quartz", 500)))

        val creative = assertError(client.delete("/api/brands/larkwell/fonts/$id"), HttpStatusCode.Conflict, "font_in_use")
        val naming = "(brand kit ${meta.name}, $NOT_LOADED)"
        assertTrue(creative.getValue("message").jsonPrimitive.content.contains(naming), creative.toString())
        assertEquals(listOf(500 to false), pending(app, FontScope.Kit("larkwell")))
    }

    @Test
    fun `a kit that cannot be loaded still holds a font that a creative of it reaches by the role of the kit`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.postFont("/api/brands/larkwell/fonts", quartz(500))
        val id = client.postFont("/api/brands/larkwell/fonts", quartz(800)).bodyAsText().obj().getValue("id").jsonPrimitive.content
        makeUnloadable(app)
        val campaign = app.campaigns.all().first { it.brandId == "larkwell" }
        app.documents.write(campaign.id, app.campaignViews.expectedKeys(campaign).first(), documentSetIn(FontRef("brand:display", 800)))

        val refusal = assertError(client.delete("/api/brands/larkwell/fonts/$id"), HttpStatusCode.Conflict, "font_in_use")

        val naming = "(brand kit ${app.brands.readMeta("larkwell")!!.name}, $NOT_LOADED)"
        assertTrue(refusal.getValue("message").jsonPrimitive.content.contains(naming), refusal.toString())
        assertEquals(listOf(500 to false, 800 to false), pending(app, FontScope.Kit("larkwell")))
    }

    @Test
    fun `an add counts the creatives of a kit that cannot be loaded that reach the font by the role of the kit, and moves its seal`() =
        testApplication {
            val app = realApp(dir)
            application { studioModule(app) }
            client.postFont("/api/brands/larkwell/fonts", quartz(500))
            makeUnloadable(app)
            val campaign = app.campaigns.all().first { it.brandId == "larkwell" }
            app.documents.write(campaign.id, app.campaignViews.expectedKeys(campaign).first(), documentSetIn(FontRef("brand:display", 800)))
            val start = sealOf(app, "larkwell")

            val changed = client.postFont("/api/brands/larkwell/fonts", quartz(800)).bodyAsText().obj().getValue("changed").jsonArray

            val shown = changed.single().jsonObject
            assertEquals(listOf("larkwell", "1"), listOf("brandId", "creatives").map { shown.getValue(it).jsonPrimitive.content })
            assertEquals(start + 1, sealOf(app, "larkwell"))
        }

    @Test
    fun `a kit whose brand file cannot be read keeps a font from being removed`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val id = client.postFont("/api/brands/larkwell/fonts", quartz()).bodyAsText().obj().getValue("id").jsonPrimitive.content
        Files.writeString(app.brands.brandFile("larkwell"), "{ this is not a brand")

        val answer = client.delete("/api/brands/larkwell/fonts/$id")

        assertEquals(HttpStatusCode.BadRequest, answer.status)
        assertEquals(listOf(500 to false), pending(app, FontScope.Kit("larkwell")))
        assertTrue(Files.isRegularFile(FontStore(app.workspace).fileOf(FontScope.Kit("larkwell"), id)))
    }

    @Test
    fun `when one kit of two fails to settle, no seal moves twice at the next start`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.postFont("/api/studio-fonts", marble(500))
        val larkwell = app.campaigns.all().first { it.brandId == "larkwell" }
        app.documents.write(larkwell.id, app.campaignViews.expectedKeys(larkwell).first(), documentSetIn(FontRef("Marble", 800)))
        app.documents.write(GOLDEN, square, documentSetIn(FontRef("Marble", 800)))
        val start = sealsOf(app)
        var saved = 0
        app.hooks.brandSaved = { _, _ ->
            saved++

            if (saved == 2)
                error("the second kit's hook fails")
        }
        val counted = Counted(app)

        assertEquals(HttpStatusCode.Created, client.postFont("/api/studio-fonts", marble(800)).status)

        assertEquals(start.mapValues { it.value + 1 }, sealsOf(app))
        assertEquals(listOf(500 to false, 800 to true), pending(app, FontScope.Studio))
        assertEquals(listOf("larkwell", "migasol"), counted.looks.sorted())

        val restarted = restart()

        assertEquals(start.mapValues { it.value + 1 }, sealsOf(restarted))
        assertEquals(listOf(500 to false, 800 to false), pending(restarted, FontScope.Studio))
    }

    @Test
    fun `a font left pending by a failed hook is settled again, and every kit it changes is rebuilt again, though no seal moves`() =
        testApplication {
            val app = realApp(dir)
            application { studioModule(app) }
            client.postFont("/api/studio-fonts", marble(500))
            val larkwell = app.campaigns.all().first { it.brandId == "larkwell" }
            app.documents.write(larkwell.id, app.campaignViews.expectedKeys(larkwell).first(), documentSetIn(FontRef("Marble", 800)))
            app.documents.write(GOLDEN, square, documentSetIn(FontRef("Marble", 800)))
            val start = sealsOf(app)
            var saved = 0
            app.hooks.brandSaved = { _, _ ->
                saved++

                if (saved == 2)
                    error("the second kit's hook fails")
            }
            assertEquals(HttpStatusCode.Created, client.postFont("/api/studio-fonts", marble(800)).status)
            assertEquals(listOf(500 to false, 800 to true), pending(app, FontScope.Studio))
            val counted = Counted(app)

            app.fontLibrary.settlePending(app.fontInUse::changedBy, app.fontSettle::settle)

            assertEquals(listOf(500 to false, 800 to false), pending(app, FontScope.Studio))
            assertEquals(start.mapValues { it.value + 1 }, sealsOf(app))
            assertEquals(emptyList(), counted.saved)
            assertEquals(listOf("larkwell", "migasol"), counted.looks.sorted())
        }

    @Test
    fun `a settling tried again after its kit-saved hook failed runs the look-changed hook though the seal had moved`() = runBlocking {
        val app = realApp(dir)
        val start = sealOf(app, "migasol")
        val impacts = listOf(FontImpact("migasol", "MigaSol", 1))
        app.hooks.brandSaved = { _, _ -> error("the kit-saved hook fails") }
        val counted = Counted(app)

        assertFailsWith<IllegalStateException> { app.fontSettle.settle(impacts, mapOf("migasol" to start)) }

        assertEquals(start + 1, sealOf(app, "migasol"))
        assertEquals(listOf("migasol"), counted.looks)

        app.fontSettle.settle(impacts, mapOf("migasol" to start))

        assertEquals(start + 1, sealOf(app, "migasol"))
        assertEquals(listOf("migasol"), counted.saved)
        assertEquals(listOf("migasol", "migasol"), counted.looks)
    }

    @Test
    fun `a settling does not run the look-changed hook for a kit that is gone, or that has no recorded seal`() = runBlocking {
        val app = realApp(dir)
        val start = sealOf(app, "migasol")
        val counted = Counted(app)

        app.fontSettle.settle(listOf(FontImpact("nokit", "Marble", 1), FontImpact("migasol", "Marble", 1)), mapOf("nokit" to 3L))

        assertEquals(start, sealOf(app, "migasol"))
        assertEquals(emptyList(), counted.saved)
        assertEquals(emptyList(), counted.looks)
    }

    @Test
    fun `two settlings of one change at the same time move a seal once`() = runBlocking {
        val app = realApp(dir)
        val start = sealOf(app, "migasol")
        val impacts = listOf(FontImpact("migasol", "MigaSol", 1))

        (1..2).map { async(Dispatchers.Default) { app.fontSettle.settle(impacts, mapOf("migasol" to start)) } }.awaitAll()

        assertEquals(start + 1, sealOf(app, "migasol"))
        assertNotEquals(start + 2, sealOf(app, "migasol"))
    }

    @Test
    fun `an upload declared larger than the font limit is told the font sentence, over 26 MB or a little over 10 MB`() =
        testApplication {
            val app = realApp(dir)
            application { studioModule(app) }

            for (extra in listOf(27 * MEGABYTE, 10 * MEGABYTE + 1)) {
                val answer = client.postFont("/api/studio-fonts", marble() + ByteArray(extra))

                val refusal = assertError(answer, HttpStatusCode.PayloadTooLarge, "too_large")

                assertEquals(FONT_TOO_LARGE, refusal.getValue("message").jsonPrimitive.content)
            }

            assertFalse(Files.exists(app.workspace.resolve("fonts")))
        }

    @Test
    fun `a request with two file parts is refused with 400 and stores nothing`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }

        val answer = client.submitFormWithBinaryData(
            "/api/studio-fonts",
            formData {
                append("file", marble(), filePart("one.ttf"))
                append("file", quartz(), filePart("two.ttf"))
                append("rights", "confirmed")
            }
        )

        val refusal = assertError(answer, HttpStatusCode.BadRequest, "bad_request")

        assertEquals("Send one font file at a time.", refusal.getValue("message").jsonPrimitive.content)
        assertFalse(Files.exists(app.workspace.resolve("fonts")))
    }

    @Test
    fun `the reader of an upload takes in one byte more than its limit and no more before it refuses`() = runBlocking {
        val source = Buffer().apply { write(ByteArray(3 * MEGABYTE)) }

        assertFailsWith<ApiException> { readLimited(ByteReadChannel(source), MEGABYTE.toLong()) }

        assertEquals(3 * MEGABYTE - (MEGABYTE + 1), source.size.toInt())
    }

    @Test
    fun `a file with no bytes is told it is empty, and nothing is stored`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }

        val answer = client.postFont("/api/studio-fonts", ByteArray(0))
        val refusal = assertError(answer, HttpStatusCode.UnsupportedMediaType, "unsupported_media")

        assertEquals("That file is empty.", refusal.getValue("message").jsonPrimitive.content)
        assertFalse(Files.exists(app.workspace.resolve("fonts")))
    }
}
