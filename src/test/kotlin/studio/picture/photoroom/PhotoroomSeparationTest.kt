package io.github.clacy44.creative.studio.picture.photoroom

import io.github.clacy44.creative.pipeline.generate.GEMINI_KEY_SETTING
import io.github.clacy44.creative.pipeline.generate.GeneratorName
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.photoroom.PHOTOROOM_KEY_SETTING
import io.github.clacy44.creative.pipeline.generate.photoroom.PhotoroomReply
import io.github.clacy44.creative.pipeline.generate.photoroom.PhotoroomStub
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.asset.image.inspectImage
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.model.AssetStatus
import io.github.clacy44.creative.studio.asset.model.Provenance
import io.github.clacy44.creative.studio.asset.store.AssetDraft
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.examplesFolder
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.keys.CapturedLogs
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.picture.cutout.EDGE_LOST
import io.github.clacy44.creative.studio.picture.cutout.NOT_PLAIN
import io.github.clacy44.creative.studio.picture.cutout.cappedBottlePng
import io.github.clacy44.creative.studio.pngBytes
import io.github.clacy44.creative.studio.production.FakeGenerator
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.production.field
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.unsplit
import io.github.clacy44.creative.studio.workspace.Workspace
import io.github.clacy44.creative.studio.workspace.nowIso
import io.github.clacy44.creative.studio.workspace.replaceFile
import io.ktor.client.HttpClient
import io.ktor.client.request.post
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** The campaign whose product's photograph is a scene, which the studio's own cut-out refuses. */
private const val SCENE_CAMPAIGN = "summer-refresh"

private const val PAYMENT_REQUIRED = 402

/** A key for the Gemini provider of a test, made up like the Photoroom one. */
private const val GEMINI_TEST_KEY = "5d2a9f10-c3e7-4b68-8a41-0e7f9b6d2c35"

private val photoroomOnly = mapOf(PHOTOROOM_KEY_SETTING to PHOTOROOM_TEST_KEY)

private val photoroomAndGemini = photoroomOnly + (GEMINI_KEY_SETTING to GEMINI_TEST_KEY)

@Tag("slow")
class PhotoroomSeparationTest {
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

    private fun stubOf(delayMs: Long = 0, beforeReply: () -> Unit = {}): PhotoroomStub =
        PhotoroomStub {
            beforeReply()
            PhotoroomReply(200, answerPng(photoSize.first, photoSize.second), delayMs = delayMs)
        }.also { stubs += it }

    private fun refusingStub(): PhotoroomStub = PhotoroomStub { PhotoroomReply(PAYMENT_REQUIRED) }.also { stubs += it }

    private fun sceneAppOf(
        stub: PhotoroomStub,
        settings: Map<String, String> = photoroomOnly,
        workspace: Workspace = Workspace(dir.resolve("workspace")),
        make: (GeneratorName) -> ImageGenerator = { FakeGenerator(id = it.flag) }
    ): StudioApp {
        val app = photoroomApp(dir, stub, settings, make, workspace = workspace)
        photoSize = app.sizeOf(heroOf(app))

        return app
    }

    private fun heroOf(app: StudioApp): Asset {
        val media = app.campaigns.require(SCENE_CAMPAIGN).media.getValue(SCENE_PRODUCT)

        return app.assets.require(media.heroAssetId!!)
    }

    private suspend fun HttpClient.separate(campaignId: String, productId: String): HttpResponse =
        post("/api/campaigns/$campaignId/products/$productId/separate/photoroom")

    private suspend fun HttpClient.startScene(): String {
        val response = separate(SCENE_CAMPAIGN, SCENE_PRODUCT)
        assertEquals(HttpStatusCode.Accepted, response.status, response.bodyAsText())

        return response.bodyAsText().obj().getValue("jobId").jsonPrimitive.content
    }

    /** Sets both pictures of the scene product to other assets, as a person would while a job works. */
    private fun plantPictures(app: StudioApp) {
        val campaign = app.campaigns.require(SCENE_CAMPAIGN)
        val planted = app.assets.all().filter { it.id != heroOf(app).id }.take(2).map { it.id }
        val media = campaign.media.getValue(SCENE_PRODUCT).copy(productAssetId = planted[0], backdropAssetId = planted[1])
        app.campaigns.write(campaign.copy(media = campaign.media + (SCENE_PRODUCT to media)))
    }

    private fun Job.result(name: String): String? = result?.get(name)?.jsonPrimitive?.content

    private fun Job.shape(): List<Pair<String, String?>> = events.filter { it.stage != null }.map { it.type to it.stage }

    @Test
    fun `the studio's own cut-out is used when it can make one, and nothing is sent`() = testApplication {
        val stub = stubOf()
        val app = photoroomApp(dir, stub, examples = examplesFolder)
        app.unsplit()
        application { studioModule(app) }
        val before = app.campaigns.require(GOLDEN)

        val response = client.separate(GOLDEN, "hot-cake-mix")
        val job = app.awaitJob(response.bodyAsText().obj().getValue("jobId").jsonPrimitive.content)

        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals("studio", job.result("cutBy"))
        assertEquals("photo", job.result("backdrop"))
        assertEquals(0, stub.received.size)
        val media = app.campaigns.require(GOLDEN).media.getValue("hot-cake-mix")
        assertEquals(job.result("productAssetId"), media.productAssetId)
        assertEquals(job.result("backdropAssetId"), media.backdropAssetId)
        assertEquals(before.revision + 1, app.campaigns.require(GOLDEN).revision)
    }

    @Test
    fun `photoroom cuts a scene, with no picture provider the backdrop is plain, and every step is reported in order`() = testApplication {
        val stub = stubOf()
        val app = sceneAppOf(stub)
        application { studioModule(app) }
        val hero = heroOf(app)
        val before = app.campaigns.require(SCENE_CAMPAIGN)

        val job = app.awaitJob(client.startScene())

        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals("photoroom", job.result("cutBy"))
        assertEquals("plain", job.result("backdrop"))
        assertNull(job.result("backdropBy"))
        assertEquals(1, stub.received.size)
        assertEquals(
            listOf(
                "stageStarted" to "cutout",
                "stageFinished" to "cutout",
                "stageStarted" to "photoroom",
                "providerCall" to "photoroom",
                "stageFinished" to "photoroom",
                "stageStarted" to "backdrop",
                "stageFinished" to "backdrop",
                "stageStarted" to "layers",
                "stageFinished" to "layers"
            ),
            job.shape()
        )
        val refused = job.events.first { it.type == "stageFinished" && it.stage == "cutout" }
        assertTrue(refused.message.contains(NOT_PLAIN), refused.message)
        val call = job.events.first { it.type == "providerCall" }
        assertEquals("photoroom", call.field("provider"))
        assertEquals("true", call.field("ok"))
        assertEquals(
            "No picture provider is set up, so the backdrop is a plain color for now.",
            job.events.first { it.type == "stageFinished" && it.stage == "backdrop" }.message
        )
        val cutout = app.assets.require(job.result("productAssetId")!!)
        assertEquals(AssetKind.CUTOUT, cutout.kind)
        assertEquals("photoroom", cutout.provenance.provider)
        assertEquals(job.id, cutout.provenance.jobId)
        assertEquals(listOf(hero.id), cutout.provenance.derivedFrom)
        assertEquals("plain-backdrop.png", app.assets.require(job.result("backdropAssetId")!!).file.name)
        assertEquals(before.revision + 1, app.campaigns.require(SCENE_CAMPAIGN).revision)

        val item = app.activity.page(emptyMap()).items.first { it.job.id == job.id }
        assertEquals(JobKind.SEPARATE, item.job.kind)
        assertEquals(before.brief.products.first { it.id == SCENE_PRODUCT }.name, item.subject)
    }

    @Test
    fun `a photograph whose pale cap the studio would cut through is refused by the studio and sent to Photoroom`() = testApplication {
        val stub = stubOf()
        val app = sceneAppOf(stub)
        application { studioModule(app) }
        val hero = heroOf(app)
        val bottle = app.assets.create(
            AssetDraft("A bottle with a pale cap", AssetKind.HERO, hero.brandId, hero.campaignId, hero.productId, fileName = "bottle.png"),
            inspectImage(cappedBottlePng(capStart = 0)),
            Provenance(origin = AssetOrigin.UPLOADED, createdAt = nowIso())
        )
        val campaign = app.campaigns.require(SCENE_CAMPAIGN)
        val media = campaign.media.getValue(SCENE_PRODUCT).copy(heroAssetId = bottle.id)
        app.campaigns.write(campaign.copy(media = campaign.media + (SCENE_PRODUCT to media)))
        photoSize = app.sizeOf(bottle)

        val job = app.awaitJob(client.startScene())

        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals("photoroom", job.result("cutBy"))
        assertEquals(1, stub.received.size)
        val refused = job.events.first { it.type == "stageFinished" && it.stage == "cutout" }
        assertTrue(refused.message.contains(EDGE_LOST), refused.message)
        val cutout = app.assets.require(job.result("productAssetId")!!)
        assertEquals("photoroom", cutout.provenance.provider)
        assertEquals(listOf(bottle.id), cutout.provenance.derivedFrom)
    }

    @Test
    fun `with a picture provider that takes a photograph, the backdrop is drawn from it`() = testApplication {
        val drawer = FakeGenerator(id = "gemini", usesReference = true)
        val stub = stubOf()
        val app = sceneAppOf(stub, photoroomAndGemini) { if (it == GeneratorName.GEMINI) drawer else FakeGenerator(id = it.flag) }
        application { studioModule(app) }
        val hero = heroOf(app)

        val job = app.awaitJob(client.startScene())

        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals("photoroom", job.result("cutBy"))
        assertEquals("generated", job.result("backdrop"))
        assertEquals("gemini", job.result("backdropBy"))
        assertEquals(listOf(true), drawer.references.toList())
        val backdrop = app.assets.require(job.result("backdropAssetId")!!)
        assertEquals(AssetStatus.ACTIVE, backdrop.status)
        assertEquals(AssetOrigin.GENERATED, backdrop.provenance.origin)
        assertEquals(listOf(hero.id), backdrop.provenance.derivedFrom)
    }

    @Test
    fun `when the picture provider fails the cut-out is kept, a warning says why, and the backdrop is plain`() = testApplication {
        val drawer = FakeGenerator(id = "gemini", usesReference = true, failure = { IllegalStateException("x") })
        val stub = stubOf()
        val app = sceneAppOf(stub, photoroomAndGemini) { if (it == GeneratorName.GEMINI) drawer else FakeGenerator(id = it.flag) }
        application { studioModule(app) }

        val job = app.awaitJob(client.startScene())

        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals("photoroom", job.result("cutBy"))
        assertEquals("plain", job.result("backdrop"))
        val warning = job.events.first { it.type == "warning" && it.stage == "backdrop" }
        assertTrue(warning.message.startsWith("Gemini could not draw the backdrop: "), warning.message)
        assertTrue(warning.message.endsWith("The cut-out is kept, and the backdrop is a plain color for now."), warning.message)
        assertEquals(
            "The backdrop is a plain color for now.",
            job.events.first { it.type == "stageFinished" && it.stage == "backdrop" }.message
        )
    }

    @Test
    fun `a refusal of Photoroom fails the job with its sentence and changes nothing`() = testApplication {
        val stub = refusingStub()
        val app = sceneAppOf(stub)
        application { studioModule(app) }
        val before = app.assets.all().size
        val media = app.campaigns.require(SCENE_CAMPAIGN).media

        val job = app.awaitJob(client.startScene())

        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("Photoroom says this account has no images left, so nothing was cut out. An error uses no Photoroom image.", job.error)
        assertEquals(1, stub.received.size)
        assertEquals(before, app.assets.all().size)
        assertEquals(media, app.campaigns.require(SCENE_CAMPAIGN).media)
    }

    @Test
    fun `a request that cannot succeed is refused before a job is queued and nothing is sent`() = testApplication {
        val stub = stubOf()
        val noKey = sceneAppOf(stub, emptyMap())
        application { studioModule(noKey) }

        val unavailable = assertError(client.separate(SCENE_CAMPAIGN, SCENE_PRODUCT), HttpStatusCode.Conflict, "provider_unavailable")
        assertEquals("Not available: set PHOTOROOM_API_KEY in the .env file and restart the studio.", unavailable.getValue("message").jsonPrimitive.content)
        assertEquals(emptyList(), noKey.jobRunner.active(SCENE_CAMPAIGN))
        assertEquals(0, stub.received.size)
    }

    @Test
    fun `a product that is already separate, a stand-in photograph and a product that is not there are refused`() = testApplication {
        val stub = stubOf()
        val app = photoroomApp(dir, stub, examples = examplesFolder)
        application { studioModule(app) }

        assertError(client.separate(GOLDEN, "hot-cake-mix"), HttpStatusCode.Conflict, "already_separate")
        assertError(client.separate(GOLDEN, "no-such-product"), HttpStatusCode.NotFound, "not_found")
        assertError(client.separate("no-such-campaign", "hot-cake-mix"), HttpStatusCode.NotFound, "not_found")
        assertEquals(0, stub.received.size)
    }

    @Test
    fun `a stand-in photograph is refused before a job is queued`() = testApplication {
        val stub = stubOf()
        val app = sceneAppOf(stub)
        val hero = heroOf(app)
        val standIn = app.assets.create(
            AssetDraft("A stand-in", AssetKind.HERO, hero.brandId, hero.campaignId, hero.productId, fileName = "stand-in.png"),
            inspectImage(pngBytes(64, 64)),
            Provenance(origin = AssetOrigin.GENERATED, provider = "placeholder", placeholder = true, createdAt = nowIso())
        )
        val campaign = app.campaigns.require(SCENE_CAMPAIGN)
        val media = campaign.media.getValue(SCENE_PRODUCT).copy(heroAssetId = standIn.id)
        app.campaigns.write(campaign.copy(media = campaign.media + (SCENE_PRODUCT to media)))
        application { studioModule(app) }

        assertError(client.separate(SCENE_CAMPAIGN, SCENE_PRODUCT), HttpStatusCode.Conflict, "stand_in")

        assertEquals(0, stub.received.size)
        assertEquals(emptyList(), app.jobRunner.active(SCENE_CAMPAIGN))
    }

    @Test
    fun `a product is separated by one job at a time`() = testApplication {
        val stub = stubOf(delayMs = 700)
        val app = sceneAppOf(stub)
        application { studioModule(app) }

        val first = client.startScene()
        assertError(client.separate(SCENE_CAMPAIGN, SCENE_PRODUCT), HttpStatusCode.Conflict, "already_separating")
        val job = app.awaitJob(first)

        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(1, stub.received.size)
    }

    @Test
    fun `a picture that a job is sending cannot be sent from the route as well, and the job still ends`() = testApplication {
        val stub = stubOf(delayMs = 700)
        val app = sceneAppOf(stub)
        application { studioModule(app) }
        val hero = heroOf(app)

        val jobId = client.startScene()

        while (stub.received.isEmpty())
            delay(10.milliseconds)

        val refused = assertError(client.post("/api/assets/${hero.id}/cutout/photoroom"), HttpStatusCode.Conflict, "already_cutting_out")
        val job = app.awaitJob(jobId)

        assertEquals(
            "A cut-out of this picture is already being made with Photoroom, so it is not sent a second time.",
            refused.getValue("message").jsonPrimitive.content
        )
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(1, stub.received.size)
    }

    @Test
    fun `a job that finds the picture being sent from the route fails with the same sentence before anything is sent`() = testApplication {
        val stub = stubOf(delayMs = 700)
        val app = sceneAppOf(stub)
        application { studioModule(app) }
        val hero = heroOf(app)

        val job = coroutineScope {
            val route = async { client.post("/api/assets/${hero.id}/cutout/photoroom") }

            while (stub.received.isEmpty())
                delay(10.milliseconds)

            val finished = app.awaitJob(client.startScene())

            assertEquals(HttpStatusCode.Created, route.await().status)

            finished
        }

        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("A cut-out of this picture is already being made with Photoroom, so it is not sent a second time.", job.error)
        assertEquals(1, stub.received.size)
        assertTrue(job.events.none { it.type == "stageStarted" && it.stage == "photoroom" }, "the job did not say it was sending")
    }

    @Test
    fun `a cut-out that cannot be saved after Photoroom answered fails the job with a sentence that says an image was used`() = testApplication {
        val refusing = AtomicBoolean()
        val workspace = Workspace(dir.resolve("workspace")) { from, to ->
            if (refusing.get() && to.fileName.toString() == "asset.json")
                throw IOException("the disk said no")

            replaceFile(from, to)
        }
        val stub = stubOf()
        val app = sceneAppOf(stub, workspace = workspace)
        application { studioModule(app) }
        val before = app.assets.all().size
        refusing.set(true)

        val job = app.awaitJob(client.startScene())

        assertEquals(JobStatus.FAILED, job.status)
        assertEquals(
            "Photoroom cut the picture out, but the studio could not save the cut-out, so it was not kept. The request used one Photoroom image.",
            job.error
        )
        assertEquals(1, stub.received.size)
        assertEquals(before, app.assets.all().size)
        assertFalse(logs.text.contains("the disk said no"), "the text of the failure is not logged")
    }

    @Test
    fun `when the product's pictures change meanwhile they are not replaced, and the paid cut-out stays in the library`() = testApplication {
        lateinit var app: StudioApp
        var planted: List<String> = emptyList()
        val stub = stubOf {
            val campaign = app.campaigns.require(SCENE_CAMPAIGN)
            planted = app.assets.all().filter { it.id != heroOf(app).id }.take(2).map { it.id }
            val media = campaign.media.getValue(SCENE_PRODUCT).copy(productAssetId = planted[0], backdropAssetId = planted[1])
            app.campaigns.write(campaign.copy(media = campaign.media + (SCENE_PRODUCT to media)))
        }
        app = sceneAppOf(stub)
        application { studioModule(app) }

        val job = app.awaitJob(client.startScene())

        assertEquals(JobStatus.FAILED, job.status)
        assertEquals("The product's pictures changed while this job ran, so they were not replaced. The new cut-out is kept in the library.", job.error)
        assertTrue(app.assets.all().any { it.provenance.provider == "photoroom" && it.kind == AssetKind.CUTOUT })
        val media = app.campaigns.require(SCENE_CAMPAIGN).media.getValue(SCENE_PRODUCT)
        assertEquals(planted, listOf(media.productAssetId, media.backdropAssetId))
        assertTrue(app.assets.all().none { it.name.endsWith("plain backdrop") }, "the plain backdrop this job made was deleted")
    }

    @Test
    fun `a cancel while Photoroom is working does not lose the paid cut-out, and the job still ends cancelled`() = testApplication {
        val stub = stubOf(delayMs = 700)
        val app = sceneAppOf(stub)
        application { studioModule(app) }

        val jobId = client.startScene()

        while (app.jobRunner.find(jobId)?.events?.any { it.type == "stageStarted" && it.stage == "photoroom" } != true)
            delay(10.milliseconds)

        app.jobRunner.cancel(jobId)
        val job = app.awaitJob(jobId)

        assertEquals(JobStatus.CANCELLED, job.status)
        assertEquals(1, stub.received.size)
        val kept = app.assets.all().filter { it.kind == AssetKind.CUTOUT && it.provenance.provider == "photoroom" }
        assertEquals(1, kept.size)
        assertEquals(listOf(heroOf(app).id), kept.single().provenance.derivedFrom)
        assertNull(app.campaigns.require(SCENE_CAMPAIGN).media.getValue(SCENE_PRODUCT).productAssetId)
    }

    @Test
    fun `a product whose photograph was replaced while the job waited is not sent, and the job says nothing was sent`() = testApplication {
        val stub = stubOf()
        val app = sceneAppOf(stub)
        application { studioModule(app) }
        val hero = heroOf(app)
        val release = CompletableDeferred<Unit>()
        val blockers = (0 until 2).map { app.jobRunner.submit(JobKind.PRODUCE, "block$it", buildJsonObject {}) { release.await(); null } }

        val jobId = client.startScene()
        val other = app.assets.create(
            AssetDraft("Another photograph", AssetKind.HERO, hero.brandId, hero.campaignId, hero.productId, fileName = "another.png"),
            inspectImage(pngBytes(64, 64)),
            Provenance(origin = AssetOrigin.UPLOADED, createdAt = nowIso())
        )
        val campaign = app.campaigns.require(SCENE_CAMPAIGN)
        val media = campaign.media.getValue(SCENE_PRODUCT).copy(heroAssetId = other.id)
        app.campaigns.write(campaign.copy(media = campaign.media + (SCENE_PRODUCT to media)))
        release.complete(Unit)
        blockers.forEach { app.awaitJob(it.id) }
        val job = app.awaitJob(jobId)

        assertEquals(JobStatus.FAILED, job.status)
        assertEquals(PICTURES_CHANGED_EARLY_SENTENCE, job.error)
        assertEquals(0, stub.received.size)
        assertEquals(media, app.campaigns.require(SCENE_CAMPAIGN).media.getValue(SCENE_PRODUCT))
    }

    @Test
    fun `a product removed from the brief while the job waited is not sent, and the job says it is gone`() = testApplication {
        val stub = stubOf()
        val app = sceneAppOf(stub)
        application { studioModule(app) }
        val release = CompletableDeferred<Unit>()
        val blockers = (0 until 2).map { app.jobRunner.submit(JobKind.PRODUCE, "block$it", buildJsonObject {}) { release.await(); null } }

        val jobId = client.startScene()
        val campaign = app.campaigns.require(SCENE_CAMPAIGN)
        val brief = campaign.brief.copy(products = campaign.brief.products.filter { it.id != SCENE_PRODUCT })
        app.campaigns.write(campaign.copy(brief = brief))
        release.complete(Unit)
        blockers.forEach { app.awaitJob(it.id) }
        val job = app.awaitJob(jobId)

        assertEquals(JobStatus.FAILED, job.status)
        assertEquals(PRODUCT_GONE_SENTENCE, job.error)
        assertEquals(0, stub.received.size)
    }

    @Test
    fun `a photograph that Photoroom already cut out is not sent again, and the cut-out kept from the first job is used`() = testApplication {
        lateinit var app: StudioApp
        val planting = AtomicBoolean(true)
        val stub = stubOf { if (planting.get()) plantPictures(app) }
        app = sceneAppOf(stub)
        application { studioModule(app) }
        val untouched = app.campaigns.require(SCENE_CAMPAIGN).media

        val first = app.awaitJob(client.startScene())

        assertEquals(JobStatus.FAILED, first.status)
        val kept = app.assets.all().single { it.kind == AssetKind.CUTOUT && it.provenance.provider == "photoroom" }
        planting.set(false)
        app.campaigns.write(app.campaigns.require(SCENE_CAMPAIGN).copy(media = untouched))

        val second = app.awaitJob(client.startScene())

        assertEquals(JobStatus.SUCCEEDED, second.status, second.error)
        assertEquals(1, stub.received.size)
        assertEquals(kept.id, second.result("productAssetId"))
        assertEquals("photoroom", second.result("cutBy"))
        assertEquals(1, app.assets.all().count { it.kind == AssetKind.CUTOUT && it.provenance.provider == "photoroom" })
        assertEquals(kept.id, app.campaigns.require(SCENE_CAMPAIGN).media.getValue(SCENE_PRODUCT).productAssetId)
        assertTrue(second.events.none { it.type == "providerCall" }, "nothing was sent, so no call is reported")
        assertEquals(
            "The cut-out that Photoroom made earlier is used, so nothing is sent to Photoroom.",
            second.events.first { it.type == "stageFinished" && it.stage == "photoroom" }.message
        )
    }

    @Test
    fun `a cut-out that was rejected is not used again, and the photograph is sent once more`() = testApplication {
        lateinit var app: StudioApp
        val planting = AtomicBoolean(true)
        val stub = stubOf { if (planting.get()) plantPictures(app) }
        app = sceneAppOf(stub)
        application { studioModule(app) }
        val untouched = app.campaigns.require(SCENE_CAMPAIGN).media

        app.awaitJob(client.startScene())
        val kept = app.assets.all().single { it.kind == AssetKind.CUTOUT && it.provenance.provider == "photoroom" }
        app.assets.modify(kept.id) { it.copy(status = AssetStatus.REJECTED) }
        planting.set(false)
        app.campaigns.write(app.campaigns.require(SCENE_CAMPAIGN).copy(media = untouched))

        val second = app.awaitJob(client.startScene())

        assertEquals(JobStatus.SUCCEEDED, second.status, second.error)
        assertEquals(2, stub.received.size)
        assertTrue(second.result("productAssetId") != kept.id, "the rejected cut-out is not the product's picture")
    }

    @Test
    fun `a backdrop that was to be plain when the job was accepted stays plain when a picture provider is set up while it waits`() = testApplication {
        val drawer = FakeGenerator(id = "gemini", usesReference = true)
        val settings = ConcurrentHashMap(photoroomOnly)
        val app = sceneAppOf(stubOf(), settings) { if (it == GeneratorName.GEMINI) drawer else FakeGenerator(id = it.flag) }
        application { studioModule(app) }
        val release = CompletableDeferred<Unit>()
        val blockers = (0 until 2).map { app.jobRunner.submit(JobKind.PRODUCE, "block$it", buildJsonObject {}) { release.await(); null } }

        val jobId = client.startScene()
        settings[GEMINI_KEY_SETTING] = GEMINI_TEST_KEY
        release.complete(Unit)
        blockers.forEach { app.awaitJob(it.id) }
        val job = app.awaitJob(jobId)

        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals("plain", job.result("backdrop"))
        assertNull(job.result("backdropBy"))
        assertEquals(0, drawer.calls.get())
        assertEquals(
            "No picture provider is set up, so the backdrop is a plain color for now.",
            job.events.first { it.type == "stageFinished" && it.stage == "backdrop" }.message
        )
    }

    @Test
    fun `a backdrop that was to be drawn when the job was accepted is not made plain without a word when the key is gone`() = testApplication {
        val drawer = FakeGenerator(id = "gemini", usesReference = true)
        val settings = ConcurrentHashMap(photoroomAndGemini)
        val stub = stubOf()
        val app = sceneAppOf(stub, settings) { if (it == GeneratorName.GEMINI) drawer else FakeGenerator(id = it.flag) }
        application { studioModule(app) }
        val release = CompletableDeferred<Unit>()
        val blockers = (0 until 2).map { app.jobRunner.submit(JobKind.PRODUCE, "block$it", buildJsonObject {}) { release.await(); null } }

        val jobId = client.startScene()
        settings.remove(GEMINI_KEY_SETTING)
        release.complete(Unit)
        blockers.forEach { app.awaitJob(it.id) }
        val job = app.awaitJob(jobId)

        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(1, stub.received.size)
        assertEquals(0, drawer.calls.get())
        val warning = job.events.first { it.type == "warning" && it.stage == "backdrop" }
        assertTrue(warning.message.startsWith("Gemini could not draw the backdrop: "), warning.message)
        assertTrue(warning.message.endsWith("The cut-out is kept, and the backdrop is a plain color for now."), warning.message)
        assertTrue(app.assets.all().any { it.id == job.result("productAssetId") }, "the cut-out is kept")
        assertEquals("The backdrop is a plain color for now.", job.events.first { it.type == "stageFinished" && it.stage == "backdrop" }.message)
    }

    @Test
    fun `with a brief that is not complete the backdrop is plain, said plainly, and no picture provider is called`() = testApplication {
        val drawer = FakeGenerator(id = "gemini", usesReference = true)
        val stub = stubOf()
        val app = sceneAppOf(stub, photoroomAndGemini) { if (it == GeneratorName.GEMINI) drawer else FakeGenerator(id = it.flag) }
        application { studioModule(app) }
        val campaign = app.campaigns.require(SCENE_CAMPAIGN)
        app.campaigns.write(campaign.copy(brief = campaign.brief.copy(message = "")))

        val job = app.awaitJob(client.startScene())

        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals("photoroom", job.result("cutBy"))
        assertEquals("plain", job.result("backdrop"))
        assertEquals(0, drawer.calls.get())
        assertTrue(job.events.none { it.type == "warning" }, "no provider failed, so nothing is warned of")
        assertEquals(
            "The creative brief is not complete yet, so the backdrop is a plain color for now.",
            job.events.first { it.type == "stageFinished" && it.stage == "backdrop" }.message
        )
    }

    @Test
    fun `the nearest shape of a photograph is the one whose ratio is closest to its own`() {
        assertEquals("1:1", nearestShape(1000, 1000).label)
        assertEquals("9:16", nearestShape(900, 1500).label)
        assertEquals("16:9", nearestShape(1600, 1000).label)
    }
}
