package io.github.clacy44.creative.studio.render.routes

import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES
import io.github.clacy44.creative.studio.SQUARE_ES_PATH
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.asset.NOT_SEPARATE_MESSAGE
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.AssetStatus
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.builtSquare
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.changingLayer
import io.github.clacy44.creative.studio.decodePng
import io.github.clacy44.creative.studio.document
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.document.store.DocStamp
import io.github.clacy44.creative.studio.getBytes
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import io.github.clacy44.creative.studio.design.layout.layoutApp
import io.github.clacy44.creative.studio.design.layout.okRecorded
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.render.preview.panelPlan
import io.github.clacy44.creative.studio.isPng
import io.github.clacy44.creative.studio.layers
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.render.preview.CAKE
import io.github.clacy44.creative.studio.render.preview.addCandidate
import io.github.clacy44.creative.studio.save
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.unsplit
import io.github.clacy44.creative.studio.with
import io.github.clacy44.creative.studio.withText
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpStatusCode
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import java.awt.image.BufferedImage
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

private const val COPY = "preview-copy"
private val squareKey = DocKey(CAKE, "social-square", "es-MX")

/** Everything a preview must leave exactly as it found it. */
private class Untouched(
    val campaign: Campaign,
    val stamp: DocStamp?,
    val documents: List<DocKey>,
    val statuses: Map<String, AssetStatus>
)

private fun StudioApp.untouched() = Untouched(
    campaign = campaigns.require(GOLDEN),
    stamp = documentService.readStamped(GOLDEN, squareKey)?.stamp,
    documents = documents.keys(GOLDEN),
    statuses = assets.all().associate { it.id to it.status }
)

private fun assertUntouched(before: Untouched, app: StudioApp) {
    val after = app.untouched()

    assertEquals(before.campaign, after.campaign, "the campaign, with its revision, is as it was")
    assertEquals(before.stamp, after.stamp, "the creative's revision and the hash of its file are as they were")
    assertEquals(before.documents, after.documents, "no creative was made")
    assertEquals(before.statuses, after.statuses, "no picture was made, and no candidate was accepted")
}

/** Imports [plan] as a design of the seeded campaign, accepts it and answers its id. */
private suspend fun HttpClient.importLayout(plan: String): String {
    val response = postJson("/api/campaigns/$GOLDEN/layouts", "{\"plan\":$plan}")
    assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
    val id = response.bodyAsText().obj().str("id")
    assertEquals(HttpStatusCode.OK, postJson("/api/layouts/$id/accept", "").status)

    return id
}

/** The id of the layer that fills [slot] in the document of [view]. */
private fun slotId(view: JsonObject, slot: String): String =
    view.document().layers().first { (it["slot"] as? JsonPrimitive)?.content == slot }.str("id")

/** How many pixels differ between two pictures of the same size. */
private fun differing(a: BufferedImage, b: BufferedImage): Int {
    assertEquals(a.width to a.height, b.width to b.height)

    var count = 0

    for (y in 0 until a.height)
        for (x in 0 until a.width)
            if (a.getRGB(x, y) != b.getRGB(x, y))
                count++

    return count
}

/** The picture of a candidate in a creative, and of a document as sent, drawn without saving anything. */
@Tag("slow")
class PreviewRoutesTest {
    @TempDir
    lateinit var dir: Path

    private fun picture(asset: Asset, role: String, scale: String = "0.5", extra: String = "") =
        "/api/campaigns/$GOLDEN/preview/picture.png?productId=$CAKE&formatId=social-square&locale=es-MX&assetId=${asset.id}&role=$role&scale=$scale$extra"

    private fun documentRequest(document: JsonObject, scale: Double = 0.5, locale: String = "es-MX") =
        buildJsonObject {
            put("locale", locale)
            put("scale", scale)
            put("document", document)
        }.toString()

    @Test
    fun `a backdrop candidate is drawn in the saved creative, at its size, and is not the saved picture`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.builtSquare()
        val candidate = app.addCandidate("sunset", AssetKind.BACKGROUND)

        val (response, bytes) = client.getBytes(picture(candidate, "backdrop"))

        assertEquals(HttpStatusCode.OK, response.status, String(bytes.take(300).toByteArray()))
        assertTrue(bytes.isPng())
        assertEquals("candidate", response.headers["X-Preview-Shows"])
        assertEquals("no-store", response.headers["Cache-Control"])
        assertNotNull(response.headers["X-Render-Ms"]?.toLongOrNull())

        val shown = decodePng(bytes)
        assertEquals(540 to 540, shown.width to shown.height)

        val (_, saved) = client.getBytes("$SQUARE_ES_PATH/render.png?scale=0.5")
        assertTrue(differing(shown, decodePng(saved)) > 1000, "the candidate backdrop changes the picture")
    }

    @Test
    fun `the same request twice is answered from the cache, with the same bytes`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.builtSquare()
        val candidate = app.addCandidate("sunset", AssetKind.BACKGROUND)

        val (_, first) = client.getBytes(picture(candidate, "backdrop"))
        val (_, second) = client.getBytes(picture(candidate, "backdrop"))

        assertContentEquals(first, second)
        assertEquals(1, app.picturePreviews.renders.get())
        assertEquals(1, app.picturePreviews.hits.get())

        client.getBytes(picture(candidate, "backdrop", scale = "0.25"))
        assertEquals(2, app.picturePreviews.renders.get(), "another size is another picture")
    }

    @Test
    fun `looking writes nothing, not the campaign, the creative, a picture or a candidate's status`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val view = client.builtSquare()
        val backdrop = app.addCandidate("sunset", AssetKind.BACKGROUND)
        val hero = app.addCandidate("scene", AssetKind.LIFESTYLE)
        val cutout = app.addCandidate("tin", AssetKind.CUTOUT)
        val before = app.untouched()
        assertNotNull(before.stamp)

        for ((asset, role) in listOf(backdrop to "backdrop", hero to "hero", cutout to "product"))
            for (round in 1..2)
                assertEquals(HttpStatusCode.OK, client.get(picture(asset, role)).status, "$role, round $round")

        val sent = view.document().changingLayer(slotId(view, "backdrop")) {
            it.withText("asset", backdrop.id)
        }
        repeat(2) {
            assertEquals(
                HttpStatusCode.OK,
                client.postJson("/api/campaigns/$GOLDEN/render/document", documentRequest(sent)).status
            )
        }

        assertUntouched(before, app)
        assertEquals(AssetStatus.CANDIDATE, app.assets.require(backdrop.id).status)
    }

    @Test
    fun `a product candidate for a product with no backdrop is shown on a plain backdrop and files none`() = testApplication {
        val app = realApp(dir)
        app.unsplit()
        application { studioModule(app) }
        client.builtSquare()
        val cutout = app.addCandidate("tin", AssetKind.CUTOUT)
        val before = app.untouched()
        val pictures = app.assets.all().size

        val (response, bytes) = client.getBytes(picture(cutout, "product"))

        assertEquals(HttpStatusCode.OK, response.status, String(bytes.take(300).toByteArray()))
        assertTrue(bytes.isPng())
        assertEquals("candidate", response.headers["X-Preview-Shows"], "the product is in the picture")
        assertEquals(pictures, app.assets.all().size, "no plain backdrop picture was made")
        assertUntouched(before, app)

        // The backdrop is drawn: where the picture shows it, it is the brand's surface color, not a missing picture's hatch.
        val surface = app.renderContexts.forBrand("migasol").tokens.colors.getValue("surface").rgb and 0xFFFFFF
        val shown = decodePng(bytes)
        var plain = 0

        for (y in 0 until shown.height)
            for (x in 0 until shown.width)
                if (shown.getRGB(x, y) and 0xFFFFFF == surface)
                    plain++

        assertTrue(plain > shown.width * shown.height / 20, "only $plain pixels are the plain backdrop")
    }

    @Test
    fun `a backdrop candidate for a product that is one photograph is refused with the accept's sentence`() = testApplication {
        val app = realApp(dir)
        app.unsplit()
        application { studioModule(app) }
        client.builtSquare()
        val backdrop = app.addCandidate("sunset", AssetKind.BACKGROUND)
        val before = app.untouched()

        val error = assertError(client.get(picture(backdrop, "backdrop")), HttpStatusCode.Conflict, "not_separate")

        assertEquals(NOT_SEPARATE_MESSAGE, (error.getValue("message") as JsonPrimitive).content)
        assertUntouched(before, app)
    }

    @Test
    fun `a hero candidate for a split product is shown as the hero`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.builtSquare()
        val hero = app.addCandidate("scene", AssetKind.LIFESTYLE)

        val (response, bytes) = client.getBytes(picture(hero, "hero"))

        assertEquals(HttpStatusCode.OK, response.status, String(bytes.take(300).toByteArray()))
        assertEquals("candidate", response.headers["X-Preview-Shows"])

        val (_, saved) = client.getBytes("$SQUARE_ES_PATH/render.png?scale=0.5")
        assertTrue(differing(decodePng(bytes), decodePng(saved)) > 1000)
    }

    @Test
    fun `a creative that keeps a picture of its own says so`() = testApplication {
        val app = realApp(dir)
        app.unsplit()
        application { studioModule(app) }
        val view = client.builtSquare()
        val own = app.addCandidate("own", AssetKind.LIFESTYLE, rgb = 0x22CC44)
        val heroId = slotId(view, "hero")
        val changed = view.document().changingLayer(heroId) { it.withText("asset", own.id) }
        assertEquals(HttpStatusCode.OK, client.save(SQUARE_ES_PATH, view, changed).status)
        val candidate = app.addCandidate("scene", AssetKind.LIFESTYLE)

        val (response, bytes) = client.getBytes(picture(candidate, "hero"))

        assertEquals(HttpStatusCode.OK, response.status, String(bytes.take(300).toByteArray()))
        assertEquals("own", response.headers["X-Preview-Shows"])
    }

    @Test
    fun `a campaign with no creatives gets a fresh build, and none is saved`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val backdrop = app.addCandidate("sunset", AssetKind.BACKGROUND)
        val before = app.untouched()
        assertTrue(before.documents.isEmpty())

        val (response, bytes) = client.getBytes(picture(backdrop, "backdrop"))

        assertEquals(HttpStatusCode.OK, response.status, String(bytes.take(300).toByteArray()))
        assertEquals(540, decodePng(bytes).width)
        assertEquals("candidate", response.headers["X-Preview-Shows"])
        assertUntouched(before, app)
    }

    @Test
    fun `what cannot be previewed is refused as the accept refuses it`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val backdrop = app.addCandidate("sunset", AssetKind.BACKGROUND)
        val foreign = app.addCandidate("other-brand", AssetKind.BACKGROUND, brandId = "larkwell")

        assertError(client.get(picture(backdrop, "product")), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.get(picture(foreign, "hero")), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.get(picture(backdrop, "banner")), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.get(picture(backdrop, "hero", scale = "3")), HttpStatusCode.BadRequest, "bad_request")
        assertError(
            client.get(picture(backdrop, "hero").replace(backdrop.id, "not-an-asset")),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.get(picture(backdrop, "hero").replace(backdrop.id, "ast_aaaaaaaaaaaa")),
            HttpStatusCode.NotFound,
            "not_found"
        )
        assertError(
            client.get(picture(backdrop, "hero").replace("productId=$CAKE", "productId=ghost")),
            HttpStatusCode.NotFound,
            "not_found"
        )
        assertError(
            client.get(picture(backdrop, "hero").replace("locale=es-MX", "locale=fr")),
            HttpStatusCode.NotFound,
            "not_found"
        )

        val campaign = app.campaigns.require(GOLDEN)
        app.campaigns.write(campaign.copy(brief = campaign.brief.copy(message = "")))
        assertError(client.get(picture(backdrop, "hero")), HttpStatusCode.UnprocessableEntity, "invalid")
    }

    @Test
    fun `a layout replaced in the library gives another picture, not the one kept for the layout before`() = testApplication {
        val app = layoutApp(dir, ScriptedGemini { _, _, _ -> okRecorded("good-split-window") })
        app.unsplit()
        application { studioModule(app) }
        val under = client.importLayout(panelPlan("Panels Under", overPicture = false))
        val over = client.importLayout(panelPlan("Panels Over", overPicture = true, color = "accent"))
        val campaign = app.campaigns.require(GOLDEN)
        app.campaigns.write(campaign.copy(templateId = under, revision = campaign.revision + 1))
        val tall = campaign.formatIds.first { layoutClassOf(app.formats.find(it)!!) == AspectClass.TALL }
        val hero = app.addCandidate("scene", AssetKind.LIFESTYLE)
        val url = picture(hero, "hero", scale = "0.25").replace("formatId=social-square", "formatId=$tall")
        val before = app.untouched()

        val (first, firstBytes) = client.getBytes(url)
        assertEquals(HttpStatusCode.OK, first.status, String(firstBytes.take(300).toByteArray()))

        // The library replaces the design the campaign follows; the campaign itself does not change.
        app.layouts.write(app.layouts.peek(over)!!.copy(id = under))

        val (second, secondBytes) = client.getBytes(url)

        assertEquals(HttpStatusCode.OK, second.status, String(secondBytes.take(300).toByteArray()))
        assertEquals(before.campaign, app.campaigns.require(GOLDEN), "the campaign did not change between the two")
        assertEquals(2, app.picturePreviews.renders.get(), "the second was drawn, not answered from the first")
        assertTrue(differing(decodePng(firstBytes), decodePng(secondBytes)) > 0, "the new layout draws another picture")
    }

    @Test
    fun `a document is drawn as sent, as the saved one would be, and nothing is written`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val view = client.builtSquare()
        val candidate = app.addCandidate("sunset", AssetKind.BACKGROUND)
        val backdropId = slotId(view, "backdrop")
        val sent = view.document().changingLayer(backdropId) { it.withText("asset", candidate.id) }
        val before = app.untouched()

        val answer = client.postJson("/api/campaigns/$GOLDEN/render/document", documentRequest(sent))
        val drawn = answer.bodyAsBytes()

        assertEquals(HttpStatusCode.OK, answer.status, String(drawn.take(300).toByteArray()))
        assertTrue(drawn.isPng())
        assertEquals("no-store", answer.headers["Cache-Control"])
        assertNotNull(answer.headers["X-Render-Ms"]?.toLongOrNull())
        assertUntouched(before, app)

        // The same document, saved in a copy of the campaign, is the picture the route drew.
        app.campaigns.write(app.campaigns.require(GOLDEN).copy(id = COPY, name = "Preview copy"))
        assertEquals(HttpStatusCode.OK, client.build(COPY, listOf(SQUARE_ES)).status)
        val copyPath = "/api/campaigns/$COPY/documents/$SQUARE_ES"
        val copyView = client.getJson(copyPath)
        assertEquals(HttpStatusCode.OK, client.save(copyPath, copyView, sent).status)
        val (_, saved) = client.getBytes("$copyPath/render.png?scale=0.5")

        assertEquals(0, differing(decodePng(drawn), decodePng(saved)), "drawn as sent is drawn as saved")
    }

    @Test
    fun `a posted document with a picture of another brand kit is refused, and nothing is written`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val view = client.builtSquare()
        val foreign = app.addCandidate("other-brand", AssetKind.BACKGROUND, brandId = "larkwell")
        val sent = view.document().changingLayer(slotId(view, "backdrop")) { it.withText("asset", foreign.id) }
        val before = app.untouched()

        val answer = client.postJson("/api/campaigns/$GOLDEN/render/document", documentRequest(sent))

        val error = assertError(answer, HttpStatusCode.BadRequest, "bad_request")
        assertEquals("The picture belongs to another brand kit than the campaign's.", error.str("message"))
        assertUntouched(before, app)
    }

    @Test
    fun `a document that cannot be drawn is refused, and so is a scale or a locale it cannot have`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val view = client.builtSquare()
        val before = app.untouched()
        val headline = slotId(view, "headline")
        val broken = view.document().changingLayer(headline) { it.with("color" to JsonPrimitive("red")) }
        val path = "/api/campaigns/$GOLDEN/render/document"

        assertError(client.postJson(path, documentRequest(broken)), HttpStatusCode.UnprocessableEntity, "invalid")
        assertError(client.postJson(path, documentRequest(view.document(), scale = 3.0)), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.postJson(path, documentRequest(view.document(), locale = "fr")), HttpStatusCode.NotFound, "not_found")
        assertError(client.postJson(path, """{"locale":"es-MX"}"""), HttpStatusCode.BadRequest, "bad_request")
        assertUntouched(before, app)
    }
}
