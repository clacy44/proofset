package io.github.clacy44.creative.studio.picture.photoroom

import io.github.clacy44.creative.pipeline.generate.photoroom.PhotoroomReply
import io.github.clacy44.creative.pipeline.generate.photoroom.PhotoroomStub
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.asset.image.inspectImage
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.model.CutoutFacts
import io.github.clacy44.creative.studio.asset.model.Provenance
import io.github.clacy44.creative.studio.asset.store.AssetDraft
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.keys.CapturedLogs
import io.github.clacy44.creative.studio.keys.assertNoPiece
import io.github.clacy44.creative.studio.picture.model.PhotoroomCutoutAnswer
import io.github.clacy44.creative.studio.pngBytes
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.workspace.Workspace
import io.github.clacy44.creative.studio.workspace.nowIso
import io.github.clacy44.creative.studio.workspace.replaceFile
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** The first bytes of every JPEG, as the characters of the same code in ISO 8859-1. */
private const val JPEG_START = "\u00FF\u00D8\u00FF"

/** How long the stub of a slow answer waits, so that a second request arrives while the first is still being answered. */
private const val SLOW_ANSWER_MS = 700L

/** The campaign whose product's photograph is a scene, which the studio's own cut-out refuses. */
private const val SCENE_CAMPAIGN = "summer-refresh"

/** What the Photoroom routes refuse a request from another page with. */
private const val PHOTOROOM_REFUSAL = "A photograph can be sent to Photoroom only from the studio's own pages."

@Tag("slow")
class PhotoroomRoutesTest {
    @TempDir
    lateinit var dir: Path

    private val logs = CapturedLogs()

    private val stubs = mutableListOf<PhotoroomStub>()

    /** The size of the photograph the stub answers for; set once the studio is seeded. */
    private var photoSize = 100 to 100

    @AfterTest
    fun closeAll() {
        stubs.forEach { it.close() }
        logs.detach()
    }

    private fun stubOf(reply: (Pair<Int, Int>) -> PhotoroomReply): PhotoroomStub = PhotoroomStub { reply(photoSize) }.also { stubs += it }

    private fun cutting() = stubOf { (w, h) -> PhotoroomReply(200, answerPng(w, h), mapOf("x-uncertainty-score" to "0.12")) }

    private fun hasJpeg(body: ByteArray): Boolean = String(body, Charsets.ISO_8859_1).contains(JPEG_START)

    @Test
    fun `a cut-out is a new asset made from the answer's outline on the photograph, and says Photoroom made it`() = testApplication {
        val stub = cutting()
        val app = photoroomApp(dir, stub)
        val scene = app.photographOf()
        photoSize = app.sizeOf(scene)
        application { studioModule(app) }
        val before = app.assets.all().size

        val response = client.post("/api/assets/${scene.id}/cutout/photoroom")

        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        val answer = studioJson.decodeFromString(PhotoroomCutoutAnswer.serializer(), response.bodyAsText())
        val made = answer.asset
        assertEquals(AssetKind.CUTOUT, made.kind)
        val facts = assertNotNull(made.cutout)
        assertEquals(photoSize.first, facts.canvasWidth)
        assertEquals(photoSize.second, facts.canvasHeight)
        assertNull(facts.ground)
        assertEquals(AssetOrigin.DERIVED, made.provenance.origin)
        assertEquals(listOf(scene.id), made.provenance.derivedFrom)
        assertEquals("photoroom", made.provenance.provider)
        assertNotNull(made.provenance.durationMs)
        assertEquals("Background removed by Photoroom from \"${scene.name}\".", made.provenance.note)
        assertNull(answer.warning)
        assertEquals(1, stub.received.size)
        assertTrue(hasJpeg(stub.received.single().body), "the picture went as a JPEG")
        assertEquals(before + 1, app.assets.all().size)
        assertTrue(logs.messages.contains("Photoroom cut-out: cut (HTTP 200)."), logs.text)
        assertNoPiece(logs.text, "the log", PHOTOROOM_TEST_KEY)
    }

    @Test
    fun `a studio with no Photoroom key refuses before anything is read or sent`() = testApplication {
        val stub = cutting()
        val app = photoroomApp(dir, stub, settings = emptyMap())
        val scene = app.photographOf()
        application { studioModule(app) }

        val error = assertError(client.post("/api/assets/${scene.id}/cutout/photoroom"), HttpStatusCode.Conflict, "provider_unavailable")

        assertEquals("Not available: set PHOTOROOM_API_KEY in the .env file and restart the studio.", error.getValue("message").jsonPrimitive.content)
        assertEquals(0, stub.received.size)
    }

    @Test
    fun `a refusal of Photoroom is a 502 with its sentence, makes no asset, and the log holds the outcome and the status only`() = testApplication {
        val refusal = """{"detail":"API credits exhausted","status_code":402,"type":"payment-error"}"""
        val stub = stubOf { PhotoroomReply(402, refusal.toByteArray()) }
        val app = photoroomApp(dir, stub)
        val scene = app.photographOf()
        photoSize = app.sizeOf(scene)
        application { studioModule(app) }
        val before = app.assets.all().size

        val response = client.post("/api/assets/${scene.id}/cutout/photoroom")
        val text = response.bodyAsText()

        assertEquals(HttpStatusCode.BadGateway, response.status, text)
        assertTrue(text.contains("Photoroom says this account has no images left, so nothing was cut out. An error uses no Photoroom image."), text)
        assertEquals(before, app.assets.all().size)
        assertTrue(logs.messages.contains("Photoroom cut-out: no images left (HTTP 402)."), logs.text)
        assertNoPiece(logs.text, "the log", PHOTOROOM_TEST_KEY)
        assertNoPiece(text, "the answer", PHOTOROOM_TEST_KEY)
        assertFalse(logs.text.contains("credits exhausted"), "Photoroom's own words are not logged")
        assertFalse(text.contains("credits exhausted"), "Photoroom's own words are not quoted")
    }

    @Test
    fun `a stand-in picture is never sent`() = testApplication {
        val stub = cutting()
        val app = photoroomApp(dir, stub)
        val scene = app.photographOf()
        val standIn = app.assets.create(
            AssetDraft("A stand-in", AssetKind.HERO, scene.brandId, scene.campaignId, scene.productId, fileName = "stand-in.png"),
            inspectImage(pngBytes(64, 64)),
            Provenance(origin = AssetOrigin.GENERATED, provider = "placeholder", placeholder = true, createdAt = nowIso())
        )
        application { studioModule(app) }

        val error = assertError(client.post("/api/assets/${standIn.id}/cutout/photoroom"), HttpStatusCode.Conflict, "stand_in")

        assertEquals("This picture is a stand-in pattern, not a photograph, so it is not sent to Photoroom.", error.getValue("message").jsonPrimitive.content)
        assertEquals(0, stub.received.size)
    }

    @Test
    fun `a cut-out is never sent`() = testApplication {
        val stub = cutting()
        val app = photoroomApp(dir, stub)
        val scene = app.photographOf()
        val cutOut = app.assets.create(
            AssetDraft("A cut-out", AssetKind.CUTOUT, scene.brandId, scene.campaignId, scene.productId, fileName = "cut.png", cutout = CutoutFacts(64, 64, 0, 0)),
            inspectImage(pngBytes(64, 64)),
            Provenance(origin = AssetOrigin.DERIVED, derivedFrom = listOf(scene.id), createdAt = nowIso())
        )
        application { studioModule(app) }

        val error = assertError(client.post("/api/assets/${cutOut.id}/cutout/photoroom"), HttpStatusCode.Conflict, "already_cut_out")

        assertEquals("This picture is already a cut-out, so it is not sent to Photoroom.", error.getValue("message").jsonPrimitive.content)
        assertEquals(0, stub.received.size)
    }

    @Test
    fun `an asset that is not there is a 404 and nothing is sent`() = testApplication {
        val stub = cutting()
        val app = photoroomApp(dir, stub)
        application { studioModule(app) }

        assertError(client.post("/api/assets/ast_aaaaaaaaaaaa/cutout/photoroom"), HttpStatusCode.NotFound, "not_found")

        assertEquals(0, stub.received.size)
    }

    @Test
    fun `two requests together for one picture make one cut-out, and the second is a 409 with a sentence and sends nothing`() = testApplication {
        val stub = stubOf { (w, h) -> PhotoroomReply(200, answerPng(w, h), delayMs = SLOW_ANSWER_MS) }
        val app = photoroomApp(dir, stub)
        val scene = app.photographOf()
        photoSize = app.sizeOf(scene)
        application { studioModule(app) }
        val before = app.assets.all().size

        val responses = coroutineScope {
            List(2) { async { client.post("/api/assets/${scene.id}/cutout/photoroom") } }.awaitAll()
        }

        assertEquals(listOf(HttpStatusCode.Created, HttpStatusCode.Conflict), responses.map { it.status }.sortedBy { it.value })
        val refused = assertError(responses.single { it.status == HttpStatusCode.Conflict }, HttpStatusCode.Conflict, "already_cutting_out")
        assertEquals(
            "A cut-out of this picture is already being made with Photoroom, so it is not sent a second time.",
            refused.getValue("message").jsonPrimitive.content
        )
        assertEquals(1, stub.received.size)
        assertEquals(before + 1, app.assets.all().size)
    }

    @Test
    fun `a picture is free to be sent again once its cut-out is made, refused or failed`() = testApplication {
        val calls = AtomicInteger()
        val stub = stubOf { (w, h) ->
            when (calls.getAndIncrement()) {
                0 -> PhotoroomReply(402, "{}".toByteArray())
                1 -> PhotoroomReply(200, "not a picture".toByteArray())
                else -> PhotoroomReply(200, answerPng(w, h))
            }
        }
        val app = photoroomApp(dir, stub)
        val scene = app.photographOf()
        photoSize = app.sizeOf(scene)
        application { studioModule(app) }

        assertError(client.post("/api/assets/${scene.id}/cutout/photoroom"), HttpStatusCode.BadGateway, "photoroom_failed")
        assertError(client.post("/api/assets/${scene.id}/cutout/photoroom"), HttpStatusCode.BadGateway, "photoroom_failed")
        val made = client.post("/api/assets/${scene.id}/cutout/photoroom")

        assertEquals(HttpStatusCode.Created, made.status, made.bodyAsText())
        assertEquals(3, stub.received.size)
    }

    @Test
    fun `a picture is free to be sent again after a send that was cancelled, and after one that threw`() = testApplication {
        val app = photoroomApp(dir, cutting())
        val scene = app.photographOf()
        val cutOuts = app.photoroomCutout
        val holding = CompletableDeferred<Unit>()

        coroutineScope {
            val running = launch { cutOuts.sendingOnce(scene) { holding.complete(Unit); awaitCancellation() } }
            holding.await()

            assertEquals("already_cutting_out", assertFailsWith<ApiException> { cutOuts.sendingOnce(scene) { } }.code)

            running.cancelAndJoin()
        }

        assertFailsWith<IllegalStateException> { cutOuts.sendingOnce(scene) { error("a send that threw") } }
        assertEquals("free", cutOuts.sendingOnce(scene) { "free" })
    }

    @Test
    fun `a picture that is not a photograph of a product is refused as the studio's own cut-out refuses it, and nothing is sent`() = testApplication {
        val stub = cutting()
        val app = photoroomApp(dir, stub)
        val scene = app.photographOf()
        val exported = app.assets.create(
            AssetDraft("An export", AssetKind.EXPORT, scene.brandId, scene.campaignId, scene.productId, fileName = "export.png"),
            inspectImage(pngBytes(64, 64)),
            Provenance(origin = AssetOrigin.DERIVED, derivedFrom = listOf(scene.id), createdAt = nowIso())
        )
        application { studioModule(app) }

        val error = assertError(client.post("/api/assets/${exported.id}/cutout/photoroom"), HttpStatusCode.UnprocessableEntity, "cannot_cut_out")

        assertEquals(
            "An exported creative is a finished design, not a photograph, so no cut-out is made from it.",
            error.getValue("message").jsonPrimitive.content
        )
        assertEquals(0, stub.received.size)
    }

    @Test
    fun `a cut-out that cannot be saved after Photoroom answered says that one image was used and that it was not kept`() = testApplication {
        val refusing = AtomicBoolean()
        val workspace = Workspace(dir.resolve("workspace")) { from, to ->
            if (refusing.get() && to.fileName.toString() == "asset.json")
                throw IOException("the disk said no")

            replaceFile(from, to)
        }
        val stub = cutting()
        val app = photoroomApp(dir, stub, workspace = workspace)
        val scene = app.photographOf()
        photoSize = app.sizeOf(scene)
        application { studioModule(app) }
        val before = app.assets.all().size
        refusing.set(true)

        val error = assertError(client.post("/api/assets/${scene.id}/cutout/photoroom"), HttpStatusCode.BadGateway, "photoroom_failed")

        assertEquals("Photoroom cut the picture out, but the studio could not save the cut-out, so it was not kept. The request used one Photoroom image.", error.getValue("message").jsonPrimitive.content)
        assertEquals(1, stub.received.size)
        assertEquals(before, app.assets.all().size)
        assertFalse(logs.text.contains("the disk said no"), "the text of the failure is not logged")
        assertNoPiece(logs.text, "the log", PHOTOROOM_TEST_KEY)
    }

    @Test
    fun `every Photoroom route refuses a request that another page could have made, and send nothing`() = testApplication {
        val stub = cutting()
        val app = photoroomApp(dir, stub)
        val scene = app.photographOf()
        photoSize = app.sizeOf(scene)
        application { studioModule(app) }
        val urls = listOf(
            "/api/assets/${scene.id}/cutout/photoroom",
            "/api/campaigns/$SCENE_CAMPAIGN/products/${scene.productId}/separate/photoroom",
            "/api/campaigns/$SCENE_CAMPAIGN/products/${scene.productId}/separate/photoroom/again"
        )
        val before = app.assets.all().size

        for (url in urls) {
            val unlike = client.post(url) { header("Sec-Fetch-Site", "none") }
            assertEquals(PHOTOROOM_REFUSAL, assertError(unlike, HttpStatusCode.Forbidden, "forbidden").getValue("message").jsonPrimitive.content)

            for (origin in listOf("http://evil.example", "https://localhost", "http://localhost:1", "null", "http://127.0.0.1")) {
                val foreign = client.post(url) { header(HttpHeaders.Origin, origin) }
                assertEquals(PHOTOROOM_REFUSAL, assertError(foreign, HttpStatusCode.Forbidden, "forbidden").getValue("message").jsonPrimitive.content)
            }

            assertError(client.post("$url?key=1"), HttpStatusCode.BadRequest, "bad_request")
        }

        assertEquals(0, stub.received.size)
        assertEquals(before, app.assets.all().size)
        assertEquals(emptyList(), app.jobRunner.active(SCENE_CAMPAIGN))
    }

    @Test
    fun `an ordinary request from the page passes both Photoroom routes, and no answer is kept by a cache`() = testApplication {
        val stub = cutting()
        val app = photoroomApp(dir, stub)
        val scene = app.photographOf()
        photoSize = app.sizeOf(scene)
        application { studioModule(app) }

        val cut = client.post("/api/assets/${scene.id}/cutout/photoroom") {
            header(HttpHeaders.Origin, "http://localhost")
            header("Sec-Fetch-Site", "same-origin")
        }

        assertEquals(HttpStatusCode.Created, cut.status, cut.bodyAsText())
        assertEquals("no-store", cut.headers[HttpHeaders.CacheControl])

        val separate = client.post("/api/campaigns/$SCENE_CAMPAIGN/products/${scene.productId}/separate/photoroom") {
            header(HttpHeaders.Origin, "http://localhost")
            header("Sec-Fetch-Site", "same-origin")
        }

        assertEquals(HttpStatusCode.Accepted, separate.status, separate.bodyAsText())
        assertEquals("no-store", separate.headers[HttpHeaders.CacheControl])
        app.jobRunner.active(SCENE_CAMPAIGN).forEach { app.awaitJob(it.id) }

        val again = client.post("/api/campaigns/$SCENE_CAMPAIGN/products/${scene.productId}/separate/photoroom/again") {
            header(HttpHeaders.Origin, "http://localhost")
            header("Sec-Fetch-Site", "same-origin")
        }

        assertError(again, HttpStatusCode.Conflict, "not_studio_cut")
        assertEquals("no-store", again.headers[HttpHeaders.CacheControl])
    }

    @Test
    fun `a send that is cancelled while Photoroom works still keeps the cut-out that was paid for`() = testApplication {
        val stub = stubOf { (w, h) -> PhotoroomReply(200, answerPng(w, h), delayMs = SLOW_ANSWER_MS) }
        val app = photoroomApp(dir, stub)
        val scene = app.photographOf()
        photoSize = app.sizeOf(scene)
        val before = app.assets.all().size

        coroutineScope {
            val running = launch { app.photoroomCutout.sendingOnce(scene) { app.photoroomCutout.cutOutAndSave(scene) } }

            while (stub.received.isEmpty())
                delay(10.milliseconds)

            running.cancelAndJoin()
        }

        assertEquals(1, stub.received.size)
        assertEquals(before + 1, app.assets.all().size)
        assertTrue(app.assets.all().any { it.kind == AssetKind.CUTOUT && it.provenance.provider == "photoroom" })
    }

    /** The refusal the cut-out core makes of the answer that [reply] gives, after checking that it made no asset. */
    private fun refusalOf(reply: (Pair<Int, Int>) -> PhotoroomReply): ApiException = runBlocking {
        val app = photoroomApp(dir, stubOf(reply))
        val scene = app.photographOf()
        photoSize = app.sizeOf(scene)
        val before = app.assets.all().size

        val failure = assertFailsWith<ApiException> { app.photoroomCutout.cutOut(scene) }

        assertEquals(before, app.assets.all().size)
        assertEquals(HttpStatusCode.BadGateway, failure.status)
        assertEquals("photoroom_failed", failure.code)
        assertTrue(logs.messages.contains("Photoroom cut-out: unusable answer."), logs.text)

        failure
    }

    @Test
    fun `an answer with no see-through part is refused with a sentence that says an image was used`() {
        val failure = refusalOf { (w, h) -> PhotoroomReply(200, opaquePng(w, h)) }

        assertEquals("Photoroom answered with a picture that has no see-through part, so nothing was made. The request used one Photoroom image.", failure.message)
    }

    @Test
    fun `an answer of another shape is refused with a sentence that says an image was used`() {
        val failure = refusalOf { (w, h) -> PhotoroomReply(200, answerPng(w, h * 2)) }

        assertEquals("Photoroom's answer does not have the photograph's shape, so it was not used. The request used one Photoroom image.", failure.message)
    }

    @Test
    fun `an answer that is not a picture is refused with a sentence that says an image was used`() {
        val failure = refusalOf { PhotoroomReply(200, "not a picture".toByteArray()) }

        assertEquals("Photoroom's answer could not be read as a picture, so nothing was made. The request used one Photoroom image.", failure.message)
    }

    @Test
    fun `an answer that keeps nothing is refused with a sentence that says an image was used`() {
        val failure = refusalOf { (w, h) -> PhotoroomReply(200, transparentAnswerPng(w, h)) }

        assertEquals("Photoroom kept nothing of this picture, so nothing was made. The request used one Photoroom image.", failure.message)
    }
}
