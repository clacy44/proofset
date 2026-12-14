package io.github.clacy44.creative.studio.picture.routes

import io.github.clacy44.creative.pipeline.generate.photoroom.PhotoroomReply
import io.github.clacy44.creative.pipeline.generate.photoroom.PhotoroomStub
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.asset.image.inspectImage
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.model.CutoutFacts
import io.github.clacy44.creative.studio.asset.model.Provenance
import io.github.clacy44.creative.studio.asset.store.AssetDraft
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.picture.cutout.piecesOf
import io.github.clacy44.creative.studio.picture.photoroom.answerPng
import io.github.clacy44.creative.studio.picture.photoroom.photoroomApp
import io.github.clacy44.creative.studio.picture.photoroom.photographOf
import io.github.clacy44.creative.studio.render.encodePng
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.workspace.nowIso
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

private const val SOLID_RED = 0xFFC83C28.toInt()

/** The sentence of a request for a picture that is not a cut-out. */
private const val NOT_A_CUTOUT_SENTENCE = "Only a cut-out can be reduced to its largest thing, and this picture is not a cut-out."

/** The sentence of a request for a cut-out that holds one thing. */
private const val ONE_THING_SENTENCE = "This cut-out holds only one thing, so there is nothing to leave out."

@Tag("slow")
class LargestCutoutRoutesTest {
    @TempDir
    lateinit var dir: Path

    private val stubs = mutableListOf<PhotoroomStub>()

    @AfterTest
    fun closeAll() {
        stubs.forEach { it.close() }
    }

    private fun stub(): PhotoroomStub = PhotoroomStub { PhotoroomReply(200, answerPng(100, 100)) }.also { stubs += it }

    /** A see-through picture of 200 by 100 with an opaque block in each of [blocks] (x, y, width, height). */
    private fun cutoutPicture(vararg blocks: List<Int>): ByteArray {
        val image = BufferedImage(200, 100, BufferedImage.TYPE_INT_ARGB)

        for ((bx, by, bw, bh) in blocks)
            for (y in by until by + bh)
                for (x in bx until bx + bw)
                    image.setRGB(x, y, SOLID_RED)

        return encodePng(image)
    }

    private fun StudioApp.savedCutout(bytes: ByteArray, recorded: Int, provider: String? = "photoroom"): Asset {
        val photograph = photographOf()
        val provenance = Provenance(
            origin = AssetOrigin.DERIVED,
            derivedFrom = listOf(photograph.id),
            provider = provider,
            durationMs = 120,
            note = "Background removed by Photoroom from \"${photograph.name}\".",
            createdAt = nowIso()
        )
        val draft = AssetDraft(
            name = "Coffee bag cut-out",
            kind = AssetKind.CUTOUT,
            brandId = photograph.brandId,
            campaignId = photograph.campaignId,
            productId = photograph.productId,
            fileName = "coffee-cutout.png",
            cutout = CutoutFacts(canvasWidth = 500, canvasHeight = 400, x = 40, y = 30, pieces = recorded)
        )

        return assets.create(draft, inspectImage(bytes), provenance)
    }

    private fun decode(bytes: ByteArray): BufferedImage = ImageIO.read(ByteArrayInputStream(bytes))

    @Test
    fun `a cut-out of several things makes a new cut-out of the largest, with the same provider, and the source stays as it was`() = testApplication {
        val stub = stub()
        val app = photoroomApp(dir, stub)
        application { studioModule(app) }
        val source = app.savedCutout(cutoutPicture(listOf(10, 10, 80, 70), listOf(120, 20, 30, 30)), recorded = 2)
        val sourceBytes = app.assets.readOriginal(source)
        val before = app.assets.all().size

        val response = client.post("/api/assets/${source.id}/cutout/largest")

        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        val made = studioJson.decodeFromString(Asset.serializer(), response.bodyAsText())
        assertEquals(AssetKind.CUTOUT, made.kind)
        assertNotEquals(source.id, made.id)
        assertEquals(source.brandId, made.brandId)
        assertEquals(source.campaignId, made.campaignId)
        assertEquals(source.productId, made.productId)
        assertEquals("Coffee bag cut-out (largest only)", made.name)
        assertEquals(AssetOrigin.DERIVED, made.provenance.origin)
        assertEquals(listOf(source.id), made.provenance.derivedFrom)
        assertEquals("photoroom", made.provenance.provider)
        assertTrue("largest" in assertNotNull(made.provenance.note), made.provenance.note)
        val facts = assertNotNull(made.cutout)
        assertEquals(500, facts.canvasWidth)
        assertEquals(400, facts.canvasHeight)
        assertEquals(48, facts.x)
        assertEquals(38, facts.y)
        assertEquals(1, facts.pieces)
        assertEquals(84, made.file.width)
        assertEquals(74, made.file.height)
        assertEquals(1, piecesOf(decode(app.assets.readOriginal(made))))
        assertEquals(before + 1, app.assets.all().size)
        assertEquals(source, app.assets.require(source.id), "the source record is as it was")
        assertTrue(sourceBytes.contentEquals(app.assets.readOriginal(source)), "the source file is as it was")
        assertEquals(0, stub.received.size, "nothing is sent anywhere")
    }

    @Test
    fun `the stored record of the new cut-out says one piece, and a record written before the number reads as one`() = testApplication {
        val app = photoroomApp(dir, stub())
        application { studioModule(app) }
        val source = app.savedCutout(cutoutPicture(listOf(10, 10, 80, 70), listOf(120, 20, 30, 30)), recorded = 2)

        val made = studioJson.decodeFromString(
            Asset.serializer(),
            client.post("/api/assets/${source.id}/cutout/largest").bodyAsText()
        )

        val stored = withContext(Dispatchers.IO) { Files.readString(app.workspace.assetDir(made.id).resolve("asset.json")) }
        assertEquals(made, studioJson.decodeFromString(Asset.serializer(), stored))
        assertTrue(Regex("\"pieces\":\\s*1").containsMatchIn(stored), stored)
        val sourceRecord = app.workspace.assetDir(source.id).resolve("asset.json")
        val sourceStored = withContext(Dispatchers.IO) { Files.readString(sourceRecord) }
        assertTrue(Regex("\"pieces\":\\s*2").containsMatchIn(sourceStored), sourceStored)
        val older = stored.replace(Regex(",\\s*\"pieces\":\\s*1"), "")
        assertTrue("pieces" !in older, older)
        assertEquals(1, studioJson.decodeFromString(Asset.serializer(), older).cutout?.pieces)
    }

    @Test
    fun `a cut-out that holds one thing is refused with a sentence, whatever number its record holds, and nothing is made`() = testApplication {
        val stub = stub()
        val app = photoroomApp(dir, stub)
        application { studioModule(app) }
        val one = app.savedCutout(cutoutPicture(listOf(10, 10, 80, 70)), recorded = 5)
        val before = app.assets.all().size

        val error = assertError(client.post("/api/assets/${one.id}/cutout/largest"), HttpStatusCode.UnprocessableEntity, "cannot_cut_out")

        assertEquals(ONE_THING_SENTENCE, error.getValue("message").jsonPrimitive.content)
        assertEquals(before, app.assets.all().size)
        assertEquals(0, stub.received.size)
    }

    @Test
    fun `the route counts the things itself, so a record that says one is not believed`() = testApplication {
        val app = photoroomApp(dir, stub())
        application { studioModule(app) }
        val two = app.savedCutout(cutoutPicture(listOf(10, 10, 80, 70), listOf(120, 20, 30, 30)), recorded = 1)

        val response = client.post("/api/assets/${two.id}/cutout/largest")

        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
    }

    @Test
    fun `a picture that is not a cut-out is refused with a sentence, and an asset that is not there is a 404`() = testApplication {
        val stub = stub()
        val app = photoroomApp(dir, stub)
        application { studioModule(app) }
        val photograph = app.photographOf()
        val before = app.assets.all().size

        val error = assertError(
            client.post("/api/assets/${photograph.id}/cutout/largest"),
            HttpStatusCode.UnprocessableEntity,
            "cannot_cut_out"
        )

        assertEquals(NOT_A_CUTOUT_SENTENCE, error.getValue("message").jsonPrimitive.content)
        assertError(client.post("/api/assets/ast_aaaaaaaaaaaa/cutout/largest"), HttpStatusCode.NotFound, "not_found")
        assertEquals(before, app.assets.all().size)
        assertEquals(0, stub.received.size)
    }
}
