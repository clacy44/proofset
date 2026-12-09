package io.github.clacy44.creative.studio.design.picture

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.format.customFormat
import io.github.clacy44.creative.pipeline.generate.SubjectLocation
import io.github.clacy44.creative.pipeline.generate.SubjectLocator
import io.github.clacy44.creative.pipeline.generate.SubjectNotFound
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.template.plan.fit.FIT_SENTENCE
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.windowGuides
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.product.ProductCut
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.asset.image.inspectImage
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.model.AssetStatus
import io.github.clacy44.creative.studio.asset.model.CutoutFacts
import io.github.clacy44.creative.studio.asset.model.Dependent
import io.github.clacy44.creative.studio.asset.model.Provenance
import io.github.clacy44.creative.studio.asset.store.AssetDraft
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.ProductMedia
import io.github.clacy44.creative.studio.campaign.model.UpdateCampaignRequest
import io.github.clacy44.creative.studio.design.layout.addCustomSize
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.pngBytes
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.FakeGenerator
import io.github.clacy44.creative.studio.production.ProductOnBackdrop
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.production.providerApp
import io.github.clacy44.creative.studio.production.splitPictures
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.render.encodePng
import io.github.clacy44.creative.studio.seededApp
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.unsplit
import io.github.clacy44.creative.studio.workspace.nowIso
import io.ktor.client.request.delete
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.awt.Color
import java.awt.image.BufferedImage
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

private const val CANVAS = 1254
private const val CUT_X = 430
private const val CUT_Y = 363
private const val CUT_WIDTH = 392
private const val CUT_HEIGHT = 707
private const val HOT_CAKE_MIX = "hot-cake-mix"
private const val SYRUP = "maple-style-syrup"
private const val SUMMER = "summer-refresh"
private const val CITRUS = "citrus-sparkling-water"

/** The cut-out as the studio would keep it: its own size, transparent around a dark body. */
private fun cutoutPicture(): ByteArray {
    val image = BufferedImage(CUT_WIDTH, CUT_HEIGHT, BufferedImage.TYPE_INT_ARGB)
    val g = image.createGraphics()
    g.color = Color(0x203080)
    g.fillRect(8, 8, CUT_WIDTH - 16, CUT_HEIGHT - 16)
    g.dispose()
    return encodePng(image)
}

/**
 * An asset of [kind] in the library, as a route or a job would have made it; [cutout] says where a cut-out stood in its
 * canvas.
 */
private fun StudioApp.addAsset(
    name: String,
    kind: AssetKind,
    brandId: String,
    campaignId: String,
    productId: String,
    bytes: ByteArray,
    cutout: CutoutFacts? = null
): Asset =
    assets.create(
        AssetDraft(name, kind, brandId, campaignId, productId, fileName = "$name.png", cutout = cutout),
        inspectImage(bytes), Provenance(origin = AssetOrigin.DERIVED, createdAt = nowIso())
    )

/** The rows of an `asset_in_use` error, as the usage route gives them. */
private fun dependentsOf(error: JsonObject): List<Dependent> =
    error.getValue("details").jsonObject.getValue("dependents").jsonArray.map { studioJson.decodeFromJsonElement<Dependent>(it) }

private fun StudioApp.addCutout(brandId: String, campaignId: String, productId: String): Asset =
    addAsset(
        "Cut-out of $productId",
        AssetKind.CUTOUT,
        brandId,
        campaignId,
        productId,
        cutoutPicture(),
        CutoutFacts(CANVAS, CANVAS, CUT_X, CUT_Y, "#F5E6D8")
    )

/** A locator that finds nothing and remembers which products it was asked about. */
private class AskedLocator : SubjectLocator {
    override val id = "gemini"
    override val model = "test-locator"
    val asked = CopyOnWriteArrayList<String>()

    override suspend fun locate(photograph: ByteArray, name: String, description: String): SubjectLocation {
        asked += name
        return SubjectNotFound()
    }
}

/**
 * A product shown as a product and a backdrop: what accepting sets, what the campaign keeps, what a creative is built
 * from, what the designer is shown and what a production asks a provider for. The cut-outs are made through the asset
 * store, as the cut-out function of the studio makes them; no provider is built, and the one generator here only
 * counts.
 */
@Tag("slow")
class SplitMediaTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `accepting a cut-out as the product sets both pictures with a plain 64 by 64 backdrop, and the product is split`() = testApplication {
        val app = seededApp(dir)
        app.unsplit()
        application { studioModule(app) }
        val saved = mutableListOf<Pair<Campaign?, Campaign>>()
        app.hooks.campaignSaved = { before, after -> saved += before to after }
        val cutout = app.addCutout("migasol", GOLDEN, HOT_CAKE_MIX)
        assertNull(app.assets.splitPictures(app.campaigns.require(GOLDEN), HOT_CAKE_MIX))

        val response = client.postJson(
            "/api/assets/${cutout.id}/accept",
            """{"campaignId":"$GOLDEN","useAs":"product","forProduct":"$HOT_CAKE_MIX"}"""
        )
        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        val media = app.campaigns.require(GOLDEN).media.getValue(HOT_CAKE_MIX)
        assertEquals(cutout.id, media.productAssetId)
        val plain = assertNotNull(media.backdropAssetId?.let(app.assets::get), "a backdrop is made in the same save")
        assertEquals(AssetKind.BACKGROUND, plain.kind)
        assertEquals(AssetStatus.ACTIVE, plain.status)
        assertEquals(64 to 64, plain.file.width to plain.file.height)
        assertEquals(listOf(cutout.id), plain.provenance.derivedFrom)
        val surface = resolveColor("brand:surface", app.renderContexts.forBrand("migasol").tokens)
        assertEquals(
            "A plain backdrop in #%02X%02X%02X, made when the product was first shown alone.".format(
                surface.red,
                surface.green,
                surface.blue
            ),
            plain.provenance.note
        )
        assertEquals(
            ProductOnBackdrop(ProductCut(cutout.id, CANVAS, CANVAS, CUT_X, CUT_Y, CUT_WIDTH, CUT_HEIGHT), plain.id),
            app.assets.splitPictures(app.campaigns.require(GOLDEN), HOT_CAKE_MIX)
        )
        assertEquals(1, saved.size, "one save, so one rebuild of the creatives")
        assertEquals(media, saved.single().second.media.getValue(HOT_CAKE_MIX))

        // Neither the cut-out nor the backdrop can be deleted while the campaign holds it.
        val cutoutError = assertError(
            client.delete("/api/assets/${cutout.id}"),
            HttpStatusCode.Conflict,
            "asset_in_use"
        )
        assertEquals(listOf("campaignProduct"), dependentsOf(cutoutError).map { it.type })
        val plainError = assertError(client.delete("/api/assets/${plain.id}"), HttpStatusCode.Conflict, "asset_in_use")
        assertEquals(listOf("campaignBackdrop"), dependentsOf(plainError).map { it.type })
        assertNotNull(app.assets.get(cutout.id), "the cut-out is still there")
        assertNotNull(app.assets.get(plain.id), "the backdrop is still there")
    }

    @Test
    fun `accepting a photograph as the hero of a product that is split makes it one photograph again in one save, in either form of the request`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val saved = mutableListOf<Pair<Campaign?, Campaign>>()
        app.hooks.campaignSaved = { before, after -> saved += before to after }
        val split = app.campaigns.require(GOLDEN).media.getValue(HOT_CAKE_MIX)
        assertNotNull(split.productAssetId, "the seeded product is split"); assertNotNull(split.backdropAssetId)
        for ((index, body) in listOf("""{"campaignId":"$GOLDEN","useAsHeroFor":"$HOT_CAKE_MIX"}""", """{"campaignId":"$GOLDEN","useAs":"hero","forProduct":"$HOT_CAKE_MIX"}""").withIndex()) {
            val photo = app.addAsset("Photograph $index", AssetKind.HERO, "migasol", GOLDEN, HOT_CAKE_MIX, pngBytes(40, 40))
            val before = app.campaigns.require(GOLDEN)
            val response = client.postJson("/api/assets/${photo.id}/accept", body)
            assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
            val media = app.campaigns.require(GOLDEN).media.getValue(HOT_CAKE_MIX)
            assertEquals(
                ProductMedia(heroAssetId = photo.id, referenceAssetId = split.referenceAssetId),
                media,
                "the photograph is the hero and neither picture of the split is kept"
            )
            assertEquals(before.revision + 1, app.campaigns.require(GOLDEN).revision)
            assertEquals(1, saved.size, "one save, so one rebuild of the creatives")
            assertEquals(media, saved.single().second.media.getValue(HOT_CAKE_MIX))
            assertNull(
                app.assets.splitPictures(app.campaigns.require(GOLDEN), HOT_CAKE_MIX),
                "the creatives are built from the photograph"
            )
            saved.clear()
            // Split it again, for the other form of the request.
            app.campaigns.write(app.campaigns.require(GOLDEN).let { it.copy(media = it.media + (HOT_CAKE_MIX to media.copy(productAssetId = split.productAssetId, backdropAssetId = split.backdropAssetId))) })
        }
    }

    @Test
    fun `a backdrop is refused for a product that is one photograph, a product that is no cut-out is refused, and nothing is left half set`() = testApplication {
        val app = seededApp(dir)
        app.unsplit(productId = SYRUP)
        application { studioModule(app) }
        val before = app.campaigns.require(GOLDEN)
        val scene = app.addAsset("Scene", AssetKind.BACKGROUND, "migasol", GOLDEN, SYRUP, pngBytes(40, 40))
        val photo = app.addAsset("Photo", AssetKind.LIFESTYLE, "migasol", GOLDEN, SYRUP, pngBytes(40, 40))
        val cutout = app.addCutout("migasol", GOLDEN, SYRUP)

        val notSeparate = assertError(
            client.postJson(
                "/api/assets/${scene.id}/accept",
                """{"campaignId":"$GOLDEN","useAs":"backdrop","forProduct":"$SYRUP"}"""
            ),
            HttpStatusCode.Conflict,
            "not_separate"
        )
        assertEquals(
            "This product is one photograph. Separate it into a product and a backdrop first.",
            notSeparate.getValue("message").jsonPrimitive.content
        )
        val noCutout = assertError(
            client.postJson(
                "/api/assets/${photo.id}/accept",
                """{"campaignId":"$GOLDEN","useAs":"product","forProduct":"$SYRUP"}"""
            ),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertEquals(
            "Only a picture the studio cut out can be the product. Choose Remove background on it first.",
            noCutout.getValue("message").jsonPrimitive.content
        )
        assertError(
            client.postJson(
                "/api/assets/${cutout.id}/accept",
                """{"campaignId":"$GOLDEN","useAs":"backdrop","forProduct":"$SYRUP"}"""
            ),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.postJson(
                "/api/assets/${cutout.id}/accept",
                """{"campaignId":"$GOLDEN","useAsHeroFor":"$SYRUP","useAs":"product"}"""
            ),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.postJson("/api/assets/${cutout.id}/accept", """{"campaignId":"$GOLDEN","useAs":"product"}"""),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertEquals(before, app.campaigns.require(GOLDEN), "every refusal leaves the campaign as it was")

        // Once the product is split, a backdrop replaces the plain one and the cut-out stays: both are set after every
        // save.
        assertEquals(
            HttpStatusCode.OK,
            client.postJson(
                "/api/assets/${cutout.id}/accept",
                """{"campaignId":"$GOLDEN","useAs":"product","forProduct":"$SYRUP"}"""
            ).status
        )
        val plain = app.campaigns.require(GOLDEN).media.getValue(SYRUP).backdropAssetId
        assertEquals(
            HttpStatusCode.OK,
            client.postJson(
                "/api/assets/${scene.id}/accept",
                """{"campaignId":"$GOLDEN","useAs":"backdrop","forProduct":"$SYRUP"}"""
            ).status
        )
        val media = app.campaigns.require(GOLDEN).media.getValue(SYRUP)
        assertEquals(cutout.id, media.productAssetId)
        assertEquals(scene.id, media.backdropAssetId)
        assertNotEquals(media.backdropAssetId, plain)
    }

    @Test
    fun `a campaign saved with the four pictures of a product keeps them, and one with a product picture and no backdrop is refused`() = testApplication {
        val app = seededApp(dir)
        application { studioModule(app) }
        val current = app.campaigns.require(SUMMER)
        val hero = current.media.getValue(CITRUS).heroAssetId
        val reference = app.addAsset("Reference", AssetKind.REFERENCE, "larkwell", SUMMER, CITRUS, pngBytes(40, 40))
        val cutout = app.addCutout("larkwell", SUMMER, CITRUS)
        val backdrop = app.addAsset("Backdrop", AssetKind.BACKGROUND, "larkwell", SUMMER, CITRUS, pngBytes(40, 40))
        val four = ProductMedia(hero, reference.id, cutout.id, backdrop.id)

        val response = client.putJson(
            "/api/campaigns/$SUMMER",
            studioJson.encodeToString(
                UpdateCampaignRequest(current.revision, current.copy(media = current.media + (CITRUS to four)))
            )
        )
        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        assertEquals(four, app.campaigns.require(SUMMER).media.getValue(CITRUS))
        assertEquals(
            four,
            studioJson
                .decodeFromString(Campaign.serializer(), response.bodyAsText().obj().getValue("campaign").toString())
                .media
                .getValue(CITRUS)
        )

        val saved = app.campaigns.require(SUMMER)
        val half = client.putJson(
            "/api/campaigns/$SUMMER",
            studioJson.encodeToString(
                UpdateCampaignRequest(
                    saved.revision,
                    saved.copy(media = saved.media + (CITRUS to four.copy(backdropAssetId = null)))
                )
            )
        )
        assertEquals(HttpStatusCode.BadRequest, half.status, half.bodyAsText())
        assertEquals(four, app.campaigns.require(SUMMER).media.getValue(CITRUS))
    }

    @Test
    fun `the designer is shown a plain backdrop as a pack shot of the cut-out on the backdrop's color, labeled with the cut-out`() = testApplication {
        val app = realApp(dir)
        app.unsplit()
        app.unsplit(productId = SYRUP)
        application { studioModule(app) }
        val cutout = app.addCutout("migasol", GOLDEN, HOT_CAKE_MIX)
        assertEquals(
            HttpStatusCode.OK,
            client.postJson(
                "/api/assets/${cutout.id}/accept",
                """{"campaignId":"$GOLDEN","useAs":"product","forProduct":"$HOT_CAKE_MIX"}"""
            ).status
        )
        val locator = AskedLocator()

        val look = app.designPictures.designLook(app.layoutContexts.layoutContext(GOLDEN), send = true, PictureLocating(locator, {}, { false }))
        val picture = look.pictures.first()
        assertEquals(cutout.id, picture.assetId, "the picture is labeled with the cut-out")
        assertEquals(PictureKind.PACK_SHOT, picture.facts.kind)
        val surface = resolveColor("brand:surface", app.renderContexts.forBrand("migasol").tokens)
        val drawn = assertNotNull(
            app
                .designPictures
                .lookImages(app.campaigns.require(GOLDEN), picture, app.renderContexts.forBrand("migasol").images)
                .image(picture.assetId)
        )
        assertEquals(
            CANVAS to CANVAS,
            drawn.width to drawn.height,
            "the look draws the backdrop with the cut-out, not the cut-out alone"
        )
        assertEquals(0x203080, drawn.getRGB(CUT_X + CUT_WIDTH / 2, CUT_Y + CUT_HEIGHT / 2) and 0xFFFFFF)
        val corner = Color(drawn.getRGB(2, 2))
        assertTrue(listOf(corner.red - surface.red, corner.green - surface.green, corner.blue - surface.blue).all { abs(it) <= 2 }, "the corner is the backdrop: $corner")
        val ground = assertNotNull(picture.facts.ground)
        assertTrue(listOf(ground.red - surface.red, ground.green - surface.green, ground.blue - surface.blue).all { abs(it) <= 2 }, "the ground is the backdrop's color: $ground against $surface")
        assertEquals(Frac(CUT_X / 1254.0, CUT_Y / 1254.0, CUT_WIDTH / 1254.0, CUT_HEIGHT / 1254.0), picture.facts.subject)
        assertEquals(CANVAS to CANVAS, picture.facts.width to picture.facts.height)
        assertEquals(
            listOf("Maple Style Syrup"),
            locator.asked.toList(),
            "the product shown alone is not looked up; the syrup, still one photograph, is"
        )
    }

    @Test
    fun `the designer is shown a cut-out on a scene backdrop as a product on its own backdrop, with the cut-out's rectangle as its subject, and the locator is asked about the other product only`() = testApplication {
        val app = realApp(dir)
        app.unsplit(productId = SYRUP)
        application { studioModule(app) }
        val cutout = app.addCutout("migasol", GOLDEN, HOT_CAKE_MIX)
        val campaign = app.campaigns.require(GOLDEN)
        val scene = checkNotNull(campaign.media.getValue(SYRUP).heroAssetId)
        val hot = campaign.media.getValue(HOT_CAKE_MIX)
        // The photograph stays chosen, as it does after the product is separated: the split is what the creatives show.
        app.campaigns.write(
            campaign.copy(
                media = campaign.media + (HOT_CAKE_MIX to hot.copy(productAssetId = cutout.id, backdropAssetId = scene))
            )
        )
        val locator = AskedLocator()

        val look = app.designPictures.designLook(app.layoutContexts.layoutContext(GOLDEN), send = true, PictureLocating(locator, {}, { false }))
        val picture = look.pictures.first()
        assertEquals(cutout.id, picture.assetId)
        assertEquals(PictureKind.PRODUCT, picture.facts.kind)
        assertEquals(
            Frac(CUT_X / 1254.0, CUT_Y / 1254.0, CUT_WIDTH / 1254.0, CUT_HEIGHT / 1254.0),
            picture.facts.subject
        )
        assertTrue(
            picture.sentences[0].startsWith("It is a product on its own backdrop, which rule 9 treats as a pack shot"),
            picture.sentences[0]
        )
        for (shape in planShapes) {
            assertTrue(
                picture.sentences.any { it.startsWith("${shape.word}: a window keeps all of the product in view") },
                "a range for the ${shape.word} shape: ${picture.sentences}"
            )
        }
        assertTrue(FIT_SENTENCE in picture.sentences, "the fit is told: ${picture.sentences}")
        assertEquals(listOf("Maple Style Syrup"), locator.asked.toList(), "the one request is for the product that is still one photograph (control: the locator does answer when asked)")
    }

    @Test
    fun `the smallest window the designer is told is worked out over the campaign's own sizes too, so a size of 100 by 600 changes the sentence of its shape and no other`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val before = app.designPictures.designLook(app.layoutContexts.layoutContext(GOLDEN), send = false).pictures.first()
        val sizeId = app.addCustomSize(GOLDEN, 100, 600)
        val after = app.designPictures.designLook(app.layoutContexts.layoutContext(GOLDEN), send = false).pictures.first()
        assertEquals(sizeId, customFormat(100, 600).id)
        assertTrue(before.sentences.any { "smallest window" in it }, "a product that windows can show whole has smallest-window sentences")
        fun smallest(picture: DesignPicture, shape: String) = picture.sentences.single { it.startsWith("$shape: the smallest window") }
        assertNotEquals(
            smallest(before, "skyscraper"),
            smallest(after, "skyscraper"),
            "the narrow size changes the sentence of the skyscraper shape: ${smallest(after, "skyscraper")}"
        )
        for (shape in listOf("tall", "portrait", "square", "landscape")) assertEquals(smallest(before, shape), smallest(after, shape), shape)
        assertEquals(windowGuides(after.facts, builtInFormats() + customFormat(100, 600)), after.sentences.filter { "a window keeps" in it || "smallest window" in it })
    }

    @Test
    fun `a production makes no hero request for a product shown as a product and a backdrop, and keeps its pictures`() = testApplication {
        val generator = FakeGenerator()
        val app = providerApp(dir) { generator }
        application { studioModule(app) }
        val campaign = app.campaigns.require(SUMMER)
        val cutout = app.addCutout("larkwell", SUMMER, CITRUS)
        val backdrop = app.addAsset(
            "Backdrop",
            AssetKind.BACKGROUND,
            "larkwell",
            SUMMER,
            CITRUS,
            pngBytes(64, 64, rgb = 0xE0D0C0)
        )
        val split = campaign.media.getValue(CITRUS).copy(
            heroAssetId = null,
            productAssetId = cutout.id,
            backdropAssetId = backdrop.id
        )
        app.campaigns.write(campaign.copy(media = campaign.media + (CITRUS to split)))

        suspend fun produce(): HttpResponse = client.postJson(
            "/api/campaigns/$SUMMER/produce",
            """{"formatIds":["social-square"],"provider":"gemini"}"""
        )
        val job = app.awaitJob(produce().bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(0, generator.calls.get(), "no picture is asked for: the split product has its pictures")
        val kept = app.campaigns.require(SUMMER).media.getValue(CITRUS)
        assertNull(kept.heroAssetId, "the run chooses no hero for it")
        assertEquals(cutout.id to backdrop.id, kept.productAssetId to kept.backdropAssetId)
        val keys = app.documents.keys(SUMMER).filter { it.productId == CITRUS }
        assertTrue(
            keys.isNotEmpty() && keys.all { backdrop.id in app.documents.assetRefs(SUMMER, it) },
            "its creatives were made, from its backdrop"
        )

        // The control: the same product with its split taken away is asked for, once.
        val unsplit = app.campaigns.require(SUMMER)
        app.campaigns.write(
            unsplit.copy(media = unsplit.media + (CITRUS to kept.copy(productAssetId = null, backdropAssetId = null)))
        )
        val control = app.awaitJob(produce().bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, control.status, control.error)
        assertEquals(1, generator.calls.get(), "a product with no picture at all is asked for")
        assertTrue("Citrus Sparkling Water" in generator.prompts.single())
    }
}
