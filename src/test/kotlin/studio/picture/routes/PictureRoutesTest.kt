package io.github.clacy44.creative.studio.picture.routes

import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.asset.image.inspectImage
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.model.AssetStatus
import io.github.clacy44.creative.studio.asset.model.Provenance
import io.github.clacy44.creative.studio.asset.store.AssetDraft
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.ProductMedia
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.photographExamples
import io.github.clacy44.creative.studio.picture.cutout.NOT_PLAIN
import io.github.clacy44.creative.studio.seededApp
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.unsplit
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

@Tag("slow")
class PictureRoutesTest {
    @TempDir
    lateinit var dir: Path

    private val packShot = "hot-cake-mix"

    private fun decode(bytes: ByteArray): BufferedImage = ImageIO.read(ByteArrayInputStream(bytes))

    /** A plain ground with one block on it, as a picture a provider drew. */
    private fun blockPicture(): ByteArray {
        val image = BufferedImage(400, 400, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.color = Color(0xC8BEAA); g.fillRect(0, 0, 400, 400)
        g.color = Color(0x1E3C78); g.fillRect(140, 100, 120, 200)
        g.dispose()
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    @Test
    fun `removing the background of a picture makes a new cut-out asset that says where it came from, and leaves the source as it was`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val source = app.assets.require(app.campaigns.require(GOLDEN).media.getValue(packShot).referenceAssetId!!)
        val before = app.assets.readOriginal(source)
        val response = client.post("/api/assets/${source.id}/cutout")
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        val made = studioJson.decodeFromString(Asset.serializer(), response.bodyAsText())
        assertEquals(AssetKind.CUTOUT, made.kind); assertEquals(AssetStatus.ACTIVE, made.status)
        assertEquals(source.brandId, made.brandId); assertEquals(source.campaignId, made.campaignId); assertEquals(
            source.productId,
            made.productId
        )
        assertEquals("${source.name} cut-out", made.name)
        assertEquals("image/png", made.file.mediaType); assertTrue(made.file.hasAlpha)
        val facts = assertNotNull(made.cutout)
        assertEquals(1254, facts.canvasWidth); assertEquals(1254, facts.canvasHeight)
        assertEquals(made.file.width, decode(app.assets.readOriginal(made)).width)
        assertEquals(AssetOrigin.DERIVED, made.provenance.origin); assertEquals(listOf(source.id), made.provenance.derivedFrom)
        assertEquals("Background removed from \"${source.name}\".", made.provenance.note)
        assertTrue(before.contentEquals(app.assets.readOriginal(source)), "the source file is never changed")
        assertNull(app.assets.require(source.id).cutout)
    }

    @Test
    fun `a cut-out made from a generated picture keeps that picture's provider, prompt and stand-in flag`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val given = Provenance(
            origin = AssetOrigin.GENERATED,
            derivedFrom = listOf("ast_aaaaaaaaaaaa"),
            provider = "gemini",
            model = "fake-model",
            prompt = "the full prompt",
            creativePrompt = "the creative part",
            shape = "1:1",
            placeholder = false,
            createdAt = "2026-01-01T00:00:00Z"
        )
        val source = app.assets.create(
            AssetDraft("A block", AssetKind.HERO, "migasol", GOLDEN, packShot, fileName = "block.png"),
            inspectImage(blockPicture()),
            given
        )
        val made = studioJson.decodeFromString(
            Asset.serializer(),
            client.post("/api/assets/${source.id}/cutout").bodyAsText()
        )
        val p = made.provenance
        assertEquals(AssetOrigin.GENERATED, p.origin); assertEquals("gemini", p.provider); assertEquals("fake-model", p.model)
        assertEquals("the full prompt", p.prompt); assertEquals("the creative part", p.creativePrompt); assertEquals("1:1", p.shape)
        assertEquals(given.derivedFrom, p.derivedFrom); assertEquals(false, p.placeholder)
        assertNotNull(made.cutout, "the cut-out has facts")
    }

    @Test
    fun `removing a background is a 404 for an asset that is not there and a 422 cannot_cut_out, with the sentence, for a picture with a scene`() = testApplication {
        val app = seededApp(dir, examples = photographExamples)
        application { studioModule(app) }
        assertError(client.post("/api/assets/ast_aaaaaaaaaaaa/cutout"), HttpStatusCode.NotFound, "not_found")
        val scene = app.assets.all().first { it.productId == "citrus-sparkling-water" }
        val assetsBefore = app.assets.all().size
        val error = assertError(client.post("/api/assets/${scene.id}/cutout"), HttpStatusCode.UnprocessableEntity, "cannot_cut_out")
        assertEquals(NOT_PLAIN, error.getValue("message").jsonPrimitive.content)
        assertEquals(assetsBefore, app.assets.all().size, "a refused picture makes no asset")
    }

    @Test
    fun `removing a background is refused for an exported creative with the sentence of the Photoroom route, and makes no asset`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val source = app.assets.require(app.campaigns.require(GOLDEN).media.getValue(packShot).referenceAssetId!!)
        val exported = app.assets.create(
            AssetDraft("An export", AssetKind.EXPORT, source.brandId, GOLDEN, packShot, fileName = "export.png"),
            inspectImage(blockPicture()),
            Provenance(origin = AssetOrigin.DERIVED, derivedFrom = listOf(source.id), createdAt = "2026-01-01T00:00:00Z")
        )
        val assetsBefore = app.assets.all().size

        val error = assertError(client.post("/api/assets/${exported.id}/cutout"), HttpStatusCode.UnprocessableEntity, "cannot_cut_out")

        assertEquals(
            "An exported creative is a finished design, not a photograph, so no cut-out is made from it.",
            error.getValue("message").jsonPrimitive.content
        )
        assertEquals(assetsBefore, app.assets.all().size, "a refused picture makes no asset")
    }

    @Test
    fun `separating a product makes its cut-out and its backdrop from the one photograph, sets both ids in one save and tells the hooks`() = testApplication {
        val app = seededApp(dir)
        app.unsplit()
        val seen = mutableListOf<Pair<Campaign?, Campaign>>()
        val real = app.hooks.campaignSaved
        app.hooks.campaignSaved = { before, after -> seen += before to after; real(before, after) }
        application { studioModule(app) }
        val campaign = app.campaigns.require(GOLDEN)
        val hero = app.assets.require(campaign.media.getValue(packShot).heroAssetId!!)
        val before = app.assets.readOriginal(hero)
        val response = client.post("/api/campaigns/$GOLDEN/products/$packShot/separate")
        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        val answer = response.bodyAsText().obj()
        val product = studioJson.decodeFromJsonElement(Asset.serializer(), answer.getValue("product"))
        val backdrop = studioJson.decodeFromJsonElement(Asset.serializer(), answer.getValue("backdrop"))
        val saved = app.campaigns.require(GOLDEN)
        assertEquals(campaign.revision + 1, saved.revision)
        val media = saved.media.getValue(packShot)
        assertEquals(product.id, media.productAssetId); assertEquals(backdrop.id, media.backdropAssetId)
        assertEquals(hero.id, media.heroAssetId, "the photograph stays the hero")
        assertEquals(campaign.media.getValue("maple-style-syrup"), saved.media.getValue("maple-style-syrup"))
        assertEquals(AssetKind.CUTOUT, product.kind); assertEquals(AssetStatus.ACTIVE, product.status)
        assertEquals("MigaSol Classic Pancake Mix alone", product.name)
        assertTrue(product.file.hasAlpha); assertNotNull(product.cutout)
        assertEquals(AssetKind.BACKGROUND, backdrop.kind); assertEquals(AssetStatus.ACTIVE, backdrop.status)
        assertEquals("MigaSol Classic Pancake Mix backdrop (from ${hero.name})", backdrop.name)
        assertEquals(hero.file.width, backdrop.file.width); assertEquals(hero.file.height, backdrop.file.height); assertEquals(hero.file.mediaType, backdrop.file.mediaType)
        assertEquals(listOf(hero.id), product.provenance.derivedFrom); assertEquals(listOf(hero.id), backdrop.provenance.derivedFrom)
        assertEquals(AssetOrigin.DERIVED, backdrop.provenance.origin)
        assertTrue(before.contentEquals(app.assets.readOriginal(hero)), "the photograph is never changed")
        assertEquals(1, seen.size); assertEquals(campaign.revision, seen.single().first!!.revision); assertEquals(
            saved.revision,
            seen.single().second.revision
        )
    }

    @Test
    fun `separating is refused with its own code when the product is already separate, has no photograph, or is not there, and when the photograph has a scene`() = testApplication {
        val app = seededApp(dir, examples = photographExamples)
        application { studioModule(app) }
        val path = "/api/campaigns/$GOLDEN/products/$packShot/separate"
        val seeded = app.campaigns.require(GOLDEN)
        val again = assertError(client.post(path), HttpStatusCode.Conflict, "already_separate")
        assertEquals(
            "This product is already shown as a product and a backdrop.",
            again.getValue("message").jsonPrimitive.content
        )

        assertError(
            client.post("/api/campaigns/$GOLDEN/products/no-such-product/separate"),
            HttpStatusCode.NotFound,
            "not_found"
        )
        assertError(
            client.post("/api/campaigns/no-such-campaign/products/$packShot/separate"),
            HttpStatusCode.NotFound,
            "not_found"
        )

        val c = app.campaigns.require(GOLDEN)
        assertEquals(seeded, c, "the refused separations changed nothing")
        app.campaigns.write(c.copy(media = c.media + ("maple-style-syrup" to ProductMedia())))
        val none = assertError(
            client.post("/api/campaigns/$GOLDEN/products/maple-style-syrup/separate"),
            HttpStatusCode.Conflict,
            "no_hero"
        )
        assertEquals("This product has no photograph to separate yet.", none.getValue("message").jsonPrimitive.content)

        val larkwell = app.campaigns.require("summer-refresh")
        val assetsBefore = app.assets.all().size
        val refused = assertError(
            client.post("/api/campaigns/summer-refresh/products/citrus-sparkling-water/separate"),
            HttpStatusCode.UnprocessableEntity,
            "cannot_cut_out"
        )
        assertEquals(NOT_PLAIN, refused.getValue("message").jsonPrimitive.content)
        assertEquals(larkwell, app.campaigns.require("summer-refresh"), "a refused separation changes nothing")
        assertEquals(assetsBefore, app.assets.all().size, "and makes no asset")
    }
}
