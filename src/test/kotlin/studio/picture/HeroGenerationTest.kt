package io.github.clacy44.creative.studio.picture

import io.github.clacy44.creative.pipeline.document.ImageLayer
import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.pipeline.generate.GeneratorName
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.ReferenceImage
import io.github.clacy44.creative.pipeline.hero.PromptReference
import io.github.clacy44.creative.pipeline.hero.backdropCreative
import io.github.clacy44.creative.pipeline.hero.backdropPromptFrom
import io.github.clacy44.creative.pipeline.hero.fillPromptTemplate
import io.github.clacy44.creative.pipeline.hero.heroPromptFrom
import io.github.clacy44.creative.pipeline.hero.productAlonePromptFrom
import io.github.clacy44.creative.pipeline.hero.productCreative
import io.github.clacy44.creative.pipeline.model.AspectRatio
import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.asset.image.inspectImage
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.model.AssetStatus
import io.github.clacy44.creative.studio.asset.model.Provenance
import io.github.clacy44.creative.studio.asset.store.AssetDraft
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.campaign.model.ProductMedia
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.photographExamples
import io.github.clacy44.creative.studio.picture.cutout.NOT_PLAIN
import io.github.clacy44.creative.studio.pngBytes
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.FAKE_KEY
import io.github.clacy44.creative.studio.production.FakeGenerator
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.production.field
import io.github.clacy44.creative.studio.production.providerApp
import io.github.clacy44.creative.studio.production.toBrief
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.unsplit
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** A generator that keeps the prompt and the reference image of every call, to check what a provider is really sent. */
private class RecordingProvider(
    override val usesReference: Boolean,
    private val answer: (AspectRatio) -> ByteArray = { pngBytes(it.width / 4, it.height / 4) }
) : ImageGenerator {
    override val id = "gemini"
    override val model = "fake-model-1"
    val prompts = CopyOnWriteArrayList<String>()
    val references = CopyOnWriteArrayList<ReferenceImage?>()

    override suspend fun generate(prompt: String, ratio: AspectRatio, reference: ReferenceImage?): ByteArray {
        prompts += prompt
        references += reference
        return answer(ratio)
    }
}

@Tag("slow")
class HeroGenerationTest {
    @TempDir
    lateinit var dir: Path

    private val generations = "/api/campaigns/$GOLDEN/generations"

    private fun request(
        provider: String = "gemini",
        count: Int = 2,
        extra: String = "",
        product: String = "hot-cake-mix",
        shape: String = "1:1"
    ) =
        "{\"productId\":\"$product\",\"shape\":\"$shape\",\"count\":$count,\"provider\":\"$provider\"$extra}"

    private suspend fun HttpClient.start(body: String) = postJson(generations, body)

    private fun jobText(job: Job) = studioJson.encodeToString(Job.serializer(), job)

    private suspend fun StudioApp.savedCandidates(jobId: String, atLeast: Int) =
        withTimeout(30.seconds) {
            while ((jobRunner.find(jobId)?.events?.count { it.type == "candidateSaved" } ?: 0) < atLeast) delay(10.milliseconds)
        }

    @Test
    fun `every candidate is saved at once as a CANDIDATE hero with its whole provenance, and each call is reported with its real time`() = testApplication {
        val gemini = FakeGenerator(
            id = "gemini",
            model = "fake-image-model",
            usesReference = true,
            onCall = { delay(40.milliseconds) }
        )
        val app = providerApp(dir) { gemini }
        application { studioModule(app) }
        val reference = app.campaigns.require(GOLDEN).media.getValue("hot-cake-mix").referenceAssetId!!
        val response = client.start(
            request(
                count = 3,
                extra = ",\"creativePrompt\":\"A bright kitchen scene at sunrise.\",\"referenceAssetId\":\"$reference\""
            )
        )
        assertEquals(HttpStatusCode.Accepted, response.status, response.bodyAsText())
        val job = app.awaitJob(response.bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(3, gemini.calls.get())
        assertTrue(gemini.references.all { it }, "the reference photo went with every call")

        val calls = job.events.filter { it.type == "providerCall" }
        assertEquals(3, calls.size, "one providerCall per call")
        assertTrue(calls.all { it.stage == null }, "a call belongs to no stage name of its own")
        calls.forEach {
            assertEquals("gemini", it.field("provider")); assertEquals("fake-image-model", it.field("model"))
            assertTrue(
                (it.field("ms")?.toLong() ?: -1) >= 40,
                "the elapsed time is measured, not made up: ${it.field("ms")}"
            )
        }
        val saved = job.events.filter { it.type == "candidateSaved" }.map { it.field("assetId")!! }
        assertEquals(3, saved.size)
        assertEquals(
            saved.sorted(),
            job.result!!.getValue("assetIds").jsonArray.map { it.jsonPrimitive.content }.sorted()
        )
        saved.forEach { id ->
            val asset = app.assets.require(id)
            assertEquals(AssetStatus.CANDIDATE, asset.status); assertEquals(AssetKind.HERO, asset.kind)
            assertEquals("hot-cake-mix", asset.productId); assertEquals(GOLDEN, asset.campaignId); assertEquals(
                "migasol",
                asset.brandId
            )
            val p = asset.provenance
            assertEquals(AssetOrigin.GENERATED, p.origin); assertEquals("gemini", p.provider); assertEquals(
                "fake-image-model",
                p.model
            )
            assertEquals("1:1", p.shape); assertEquals(job.id, p.jobId); assertEquals(listOf(reference), p.derivedFrom)
            assertEquals("A bright kitchen scene at sunrise.", p.creativePrompt)
            assertTrue(
                p.prompt!!.contains("A bright kitchen scene at sunrise.") && p.prompt.contains("attached photograph"),
                "the full prompt, reference wording included"
            )
            assertTrue((p.durationMs ?: -1) >= 40)
            assertFalse(p.placeholder)
        }
        assertEquals(3, gemini.prompts.size)
        // Candidates stay out of the default library view and show under their own status.
        val active = client.getJson("/api/assets?brandId=migasol").getValue("items").jsonArray.map { it.jsonObject.str("id") }
        assertTrue(saved.none { it in active })
        val candidates = client
            .getJson("/api/assets?brandId=migasol&status=candidate")
            .getValue("items")
            .jsonArray
            .map { it.jsonObject.str("id") }
        assertEquals(saved.sorted(), candidates.sorted())
    }

    @Test
    fun `a generation against a slow provider is cancelled and ends CANCELLED, and the candidates that had finished are kept`() = testApplication {
        // The first two calls answer at once; the others never do (until canceled).
        val slow = FakeGenerator(onCall = { n -> if (n > 2) delay(60.seconds) })
        val app = providerApp(dir) { slow }
        application { studioModule(app) }
        val id = client.start(request(count = 4)).bodyAsText().obj().str("jobId")
        app.savedCandidates(id, 2)
        val cancelled = client.postJson("/api/jobs/$id/cancel", "")
        assertEquals(HttpStatusCode.OK, cancelled.status, cancelled.bodyAsText())
        val job = app.jobRunner.find(id)!!
        assertEquals(JobStatus.CANCELLED, job.status)
        assertEquals("cancelled", job.events.last().type)
        val kept = app.assets.all().filter { it.provenance.jobId == id }
        assertEquals(2, kept.size, "the two finished pictures stay")
        assertTrue(kept.all { it.status == AssetStatus.CANDIDATE })
        assertEquals(
            kept.map { it.id }.sorted(),
            job.events.asSequence()
                .filter { it.type == "candidateSaved" }
                .map { it.field("assetId")!! }
                .sorted()
                .toList()
        )
    }

    @Test
    fun `a reference with a provider that cannot take one is a 400, and so are the other impossible requests`() = testApplication {
        val app = providerApp(dir) { name -> FakeGenerator(id = name.flag, usesReference = name == GeneratorName.GEMINI) }
        application { studioModule(app) }
        val reference = app.campaigns.require(GOLDEN).media.getValue("hot-cake-mix").referenceAssetId!!
        val withReference = ",\"referenceAssetId\":\"$reference\""
        assertError(
            client.start(request(provider = "openai", extra = withReference)),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(
            client.start(request(provider = "placeholder", extra = withReference)),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(client.start(request(count = 0)), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.start(request(count = 5)), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.start(request(shape = "4:3")), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.start(request(provider = "midjourney")), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.start(request(extra = ",\"surprise\":1")), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.start(request(product = "no-such-product")), HttpStatusCode.NotFound, "not_found")
        assertError(
            client.start(request(extra = ",\"referenceAssetId\":\"ast_aaaaaaaaaaaa\"")),
            HttpStatusCode.NotFound,
            "not_found"
        )
        assertError(
            client.postJson("/api/campaigns/no-such/generations", request()),
            HttpStatusCode.NotFound,
            "not_found"
        )
        assertTrue(app.jobs.forCampaign(GOLDEN).isEmpty(), "a refused request starts no job")
        // The same request with a provider that can take it is accepted.
        val ok = client.start(request(extra = withReference))
        assertEquals(HttpStatusCode.Accepted, ok.status)
        app.awaitJob(ok.bodyAsText().obj().str("jobId"))
    }

    @Test
    fun `a provider whose key is not set is 409 provider_unavailable`() = testApplication {
        val app = providerApp(dir, keys = false) { error("never built") }
        application { studioModule(app) }
        assertError(client.start(request(provider = "gemini")), HttpStatusCode.Conflict, "provider_unavailable")
        assertError(client.start(request(provider = "openai")), HttpStatusCode.Conflict, "provider_unavailable")
        val ok = client.start(request(provider = "placeholder"))
        assertEquals(HttpStatusCode.Accepted, ok.status)
        app.awaitJob(ok.bodyAsText().obj().str("jobId"))
    }

    @Test
    fun `the placeholder makes one picture however many are asked for, and the candidate says it is a stand-in`() = testApplication {
        val app = providerApp(dir, keys = false) { error("never built") }
        application { studioModule(app) }
        val job = app.awaitJob(
            client.start(request(provider = "placeholder", count = 3)).bodyAsText().obj().str("jobId")
        )
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val saved = job.events.filter { it.type == "candidateSaved" }
        assertEquals(1, saved.size)
        assertTrue(job.events.any { it.type == "warning" && it.message.contains("one is made instead of 3") })
        val asset = app.assets.require(saved.single().field("assetId")!!)
        assertTrue(asset.provenance.placeholder); assertEquals("placeholder", asset.provenance.provider); assertNull(
            asset.provenance.model
        )
        assertEquals("placeholder", job.events.single { it.type == "providerCall" }.field("provider"))
    }

    @Test
    fun `a provider failure ends the job FAILED with its message, one failed call among several is a warning, and no key or stack trace ever shows`() = testApplication {
        var mode = "refuse"
        val generator = FakeGenerator(failure = { n ->
            when {
                mode == "refuse" -> ImageGenerationException("Gemini refused the request (HTTP 429): quota exhausted")
                // the second call of the second job
                n == 4 -> IllegalStateException("boom https://x.example/v1?key=$FAKE_KEY")
                else -> null
            }
        })
        val app = providerApp(dir) { generator }
        application { studioModule(app) }
        val failed = app.awaitJob(client.start(request(count = 2)).bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.FAILED, failed.status)
        assertEquals("Gemini refused the request (HTTP 429): quota exhausted", failed.error)
        assertEquals(2, failed.events.count { it.type == "providerCall" && it.field("ok") == "false" })
        assertTrue(app.assets.all().none { it.provenance.jobId == failed.id })

        // An unexpected exception: only its kind is passed on, so a URL with a key in it cannot leak.
        mode = "odd"
        val job = app.awaitJob(client.start(request(count = 3)).bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(2, job.events.count { it.type == "candidateSaved" })
        val warning = job.events.single { it.type == "warning" && it.message.contains("was not made") }
        assertTrue(warning.message.contains("IllegalStateException"), warning.message)
        assertEquals(3, job.events.count { it.type == "providerCall" })
        listOf(failed, job).forEach { assertFalse(jobText(it).contains(FAKE_KEY), "no key anywhere in the job") }
    }

    @Test
    fun `the prompt route shows the editable part and the full prompt, and an edited creative part keeps the framing and no-text sentences`() = testApplication {
        val gemini = FakeGenerator(usesReference = true)
        val app = providerApp(dir) { gemini }
        application { studioModule(app) }
        val c = app.campaigns.require(GOLDEN)
        val product = c.brief.products.first { it.id == "hot-cake-mix" }
        val expected = fillPromptTemplate(product, toBrief(c), app.brands.readBrand("migasol")!!)
        val plain = client.getJson("/api/campaigns/$GOLDEN/prompt?productId=hot-cake-mix&shape=1:1")
        assertEquals(expected, plain.str("creativePrompt"))
        assertEquals(heroPromptFrom(expected, AspectRatio.SQUARE, false), plain.str("fullPrompt"))
        val withReference = client.getJson(
            "/api/campaigns/$GOLDEN/prompt?productId=hot-cake-mix&shape=9:16&withReference=true"
        )
        assertEquals(heroPromptFrom(expected, AspectRatio.PORTRAIT, true), withReference.str("fullPrompt"))
        assertTrue(withReference.str("fullPrompt").contains("attached photograph") && !plain.str("fullPrompt").contains("attached photograph"))
        assertError(client.get("/api/campaigns/$GOLDEN/prompt?productId=hot-cake-mix&shape=3:2"), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.get("/api/campaigns/$GOLDEN/prompt?shape=1:1"), HttpStatusCode.BadRequest, "bad_request")

        val job = app.awaitJob(
            client.start(request(count = 1, extra = ",\"creativePrompt\":\"Only this scene.\"")).bodyAsText().obj().str(
                "jobId"
            )
        )
        val prompt = app.assets.require(job.events.single { it.type == "candidateSaved" }.field("assetId")!!).provenance.prompt!!
        // This provider takes a reference and no photograph is chosen, so the brand's logo goes with the prompt, which
        // keeps its framing and closing sentences.
        assertEquals(heroPromptFrom("Only this scene.", AspectRatio.SQUARE, PromptReference.LOGO), prompt)
        assertTrue(prompt.contains("Composition: product centered") && prompt.endsWith("Add no other text, lettering or watermarks."))
    }

    @Test
    fun `using a candidate for every format changes the hero of every creative of the product and nothing else`() = testApplication {
        val gemini = FakeGenerator(usesReference = true)
        val app = providerApp(dir, examples = photographExamples) { gemini }
        app.unsplit()
        application { studioModule(app) }
        val keys = listOf(SQUARE_ES, "hot-cake-mix/leaderboard/en", "maple-style-syrup/social-square/en")
        assertEquals(HttpStatusCode.OK, client.build(GOLDEN, keys).status)
        fun heroOf(text: String) = app.documents
            .read(GOLDEN, DocKey.parse(text)!!)!!
            .layers
            .filterIsInstance<ImageLayer>()
            .single { it.slot == "hero" }
            .asset
        val before = keys.associateWith { heroOf(it) }
        val job = app.awaitJob(client.start(request(count = 1)).bodyAsText().obj().str("jobId"))
        val candidate = job.events.single { it.type == "candidateSaved" }.field("assetId")!!
        val accepted = client.postJson("/api/assets/$candidate/accept", "{\"useAsHeroFor\":\"hot-cake-mix\"}")
        assertEquals(HttpStatusCode.OK, accepted.status, accepted.bodyAsText())
        assertEquals(AssetStatus.ACTIVE, app.assets.require(candidate).status)
        assertEquals(candidate, heroOf(SQUARE_ES)); assertEquals(candidate, heroOf("hot-cake-mix/leaderboard/en"))
        assertEquals(
            before.getValue("maple-style-syrup/social-square/en"),
            heroOf("maple-style-syrup/social-square/en"),
            "another product's creative is untouched"
        )
    }

    private fun StudioApp.kitLogo(): Asset = assets.require(
        brands.readMeta("migasol")!!.logoAssets.getValue(LogoVariant.PRIMARY)
    )

    @Test
    fun `with no photograph chosen a provider that takes a reference is sent the brand's logo and the logo prompt, which is recorded with the picture`() = testApplication {
        val provider = RecordingProvider(usesReference = true)
        val app = providerApp(dir) { provider }
        application { studioModule(app) }
        val c = app.campaigns.require(GOLDEN)
        val creative = fillPromptTemplate(
            c.brief.products.first { it.id == "hot-cake-mix" },
            toBrief(c),
            app.brands.readBrand("migasol")!!
        )
        val job = app.awaitJob(client.start(request(count = 1)).bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val logo = app.kitLogo()
        assertContentEquals(app.assets.readOriginal(logo), provider.references.single()!!.bytes)
        assertEquals(logo.file.mediaType, provider.references.single()!!.mimeType)
        val expected = heroPromptFrom(creative, AspectRatio.SQUARE, PromptReference.LOGO)
        assertEquals(expected, provider.prompts.single())
        assertTrue(expected.startsWith("The attached image is the brand's logo. "), expected)
        assertTrue(expected.endsWith(" Add no other text, lettering or watermarks."), expected)
        val saved = app.assets.require(job.events.single { it.type == "candidateSaved" }.field("assetId")!!)
        assertEquals(expected, saved.provenance.prompt)
        assertEquals("gemini", saved.provenance.provider); assertEquals("fake-model-1", saved.provenance.model)
        assertEquals(emptyList(), saved.provenance.derivedFrom, "the logo is not a photograph of the product")
        assertEquals("true", job.events.single { it.type == "heroStarted" }.field("withReference"))
        assertEquals(expected, job.events.single { it.type == "heroStarted" }.field("prompt"))
    }

    @Test
    fun `a chosen photograph is sent instead of the logo, with the photograph prompt`() = testApplication {
        val provider = RecordingProvider(usesReference = true)
        val app = providerApp(dir) { provider }
        application { studioModule(app) }
        val c = app.campaigns.require(GOLDEN)
        val creative = fillPromptTemplate(
            c.brief.products.first { it.id == "hot-cake-mix" },
            toBrief(c),
            app.brands.readBrand("migasol")!!
        )
        val reference = c.media.getValue("hot-cake-mix").referenceAssetId!!
        val job = app.awaitJob(
            client.start(request(count = 1, extra = ",\"referenceAssetId\":\"$reference\"")).bodyAsText().obj().str(
                "jobId"
            )
        )
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertContentEquals(
            app.assets.readOriginal(app.assets.require(reference)),
            provider.references.single()!!.bytes
        )
        assertEquals(heroPromptFrom(creative, AspectRatio.SQUARE, true), provider.prompts.single())
        assertFalse(provider.prompts.single().contains("brand's logo"))
    }

    @Test
    fun `a provider that takes no reference is sent nothing, and its prompt has no logo sentence`() = testApplication {
        val provider = RecordingProvider(usesReference = false)
        val app = providerApp(dir) { provider }
        application { studioModule(app) }
        val c = app.campaigns.require(GOLDEN)
        val creative = fillPromptTemplate(
            c.brief.products.first { it.id == "hot-cake-mix" },
            toBrief(c),
            app.brands.readBrand("migasol")!!
        )
        val job = app.awaitJob(client.start(request(count = 1)).bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(listOf<ReferenceImage?>(null), provider.references.toList())
        assertEquals(heroPromptFrom(creative, AspectRatio.SQUARE, false), provider.prompts.single())
        assertEquals("false", job.events.single { it.type == "heroStarted" }.field("withReference"))
    }

    @Test
    fun `a backdrop never carries the logo`() = testApplication {
        val provider = RecordingProvider(usesReference = true)
        val app = providerApp(dir) { provider }
        application { studioModule(app) }
        val job = app.awaitJob(client.start(request(count = 1, extra = withBackdrop)).bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(listOf<ReferenceImage?>(null), provider.references.toList())
        assertFalse(provider.prompts.single().contains("brand's logo"))
    }

    @Test
    fun `the prompt route shows the logo prompt when the provider it is asked about takes a reference and no photograph is chosen`() = testApplication {
        val app = providerApp(dir) { RecordingProvider(usesReference = true) }
        application { studioModule(app) }
        val c = app.campaigns.require(GOLDEN)
        val creative = fillPromptTemplate(
            c.brief.products.first { it.id == "hot-cake-mix" },
            toBrief(c),
            app.brands.readBrand("migasol")!!
        )
        val base = "/api/campaigns/$GOLDEN/prompt?productId=hot-cake-mix&shape=1:1"
        assertEquals(
            heroPromptFrom(creative, AspectRatio.SQUARE, PromptReference.LOGO),
            client.getJson("$base&provider=gemini").str("fullPrompt")
        )
        assertEquals(
            heroPromptFrom(creative, AspectRatio.SQUARE, false),
            client.getJson(base).str("fullPrompt"),
            "no provider named: no logo"
        )
        assertEquals(
            heroPromptFrom(creative, AspectRatio.SQUARE, true),
            client.getJson("$base&provider=gemini&withReference=true").str("fullPrompt")
        )
        assertEquals(
            heroPromptFrom(creative, AspectRatio.SQUARE, false),
            client.getJson("$base&provider=placeholder").str("fullPrompt"),
            "the placeholder takes no reference"
        )
        assertError(client.get("$base&provider=nobody"), HttpStatusCode.BadRequest, "bad_request")
    }

    @Test
    fun `the product alone with the logo as the reference is asked for on a key color away from the logo's colors`() = testApplication {
        val key = 0x00B140
        val provider = RecordingProvider(usesReference = true, answer = { productOn(0xE6007E) })
        val app = providerApp(dir) { provider }
        application { studioModule(app) }
        // A kit whose logo is all green: the cut-out may not be asked for on green, which green ink would be taken for.
        withContext(Dispatchers.IO) { Files.write(app.assets.originalPath(app.kitLogo()), productOn(key, key)) }
        val c = app.campaigns.require(GOLDEN)
        app.campaigns.write(c.copy(media = c.media + ("hot-cake-mix" to ProductMedia())))
        val preview = client
            .getJson("/api/campaigns/$GOLDEN/prompt?productId=hot-cake-mix&shape=1:1&purpose=product&provider=gemini")
            .str("fullPrompt")
        assertTrue(preview.startsWith("The attached image is the brand's logo. "), preview)
        assertContains(preview, "one pure color, magenta (#E6007E)")
        assertTrue(preview.endsWith(" Add no other text, lettering or watermarks."), preview)
        assertContains(
            client
                .getJson("/api/campaigns/$GOLDEN/prompt?productId=hot-cake-mix&shape=1:1&purpose=product")
                .str("fullPrompt"),
            "one pure color, green (#00B140)"
        )

        val job = app.awaitJob(client.start(request(count = 1, extra = withProduct)).bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(preview, provider.prompts.single())
        assertContentEquals(app.assets.readOriginal(app.kitLogo()), provider.references.single()!!.bytes)
        assertEquals(
            "#E6007E",
            app.assets.require(job.events.single { it.type == "candidateSaved" }.field("assetId")!!).cutout!!.ground
        )
    }

    private val withBackdrop = ",\"purpose\":\"background\""
    private val purposeSentence = "The \"purpose\" must be hero, background or product."
    private val backdropFromPhoto = "The attached photograph shows a product in its setting. " +
        "Make the same setting with the product taken away: the same place, surfaces, light, colors, camera angle and framing, with nothing standing where the product stood."
    private val backdropFromPhotoClosing = "Composition: the framing of the attached photograph, with no product, no people and no new object. No text, lettering, logos or watermarks anywhere in the image."

    @Test
    fun `a backdrop is saved as a CANDIDATE background named for its product and shape, asked for with the backdrop prompt and no reference`() = testApplication {
        val gemini = FakeGenerator(id = "gemini", usesReference = true)
        val app = providerApp(dir) { gemini }
        application { studioModule(app) }
        val response = client.start(request(count = 2, shape = "16:9", extra = withBackdrop))
        assertEquals(HttpStatusCode.Accepted, response.status, response.bodyAsText())
        val job = app.awaitJob(response.bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val c = app.campaigns.require(GOLDEN)
        val creative = backdropCreative(
            c.brief.products.first { it.id == "hot-cake-mix" },
            toBrief(c),
            app.brands.readBrand("migasol")!!
        )
        val expected = backdropPromptFrom(creative, AspectRatio.LANDSCAPE)
        assertEquals(2, gemini.calls.get())
        assertTrue(
            gemini.prompts.all { it == expected },
            "every call was asked with the backdrop prompt: ${gemini.prompts}"
        )
        assertTrue(gemini.references.none { it }, "no reference photo went with a backdrop")
        val saved = job.events
            .filter { it.type == "candidateSaved" }
            .map { app.assets.require(it.field("assetId")!!) }
            .sortedBy { it.name }
        assertEquals(
            listOf(
                "MigaSol Classic Pancake Mix backdrop (16:9) candidate 1",
                "MigaSol Classic Pancake Mix backdrop (16:9) candidate 2"
            ),
            saved.map { it.name }
        )
        saved.forEach {
            assertEquals(AssetKind.BACKGROUND, it.kind); assertEquals(AssetStatus.CANDIDATE, it.status)
            assertEquals("hot-cake-mix", it.productId); assertEquals(GOLDEN, it.campaignId)
            assertEquals(expected, it.provenance.prompt); assertEquals(creative, it.provenance.creativePrompt)
            assertEquals("16:9", it.provenance.shape); assertEquals(emptyList(), it.provenance.derivedFrom)
        }
        assertEquals("background", job.request.getValue("purpose").jsonPrimitive.content)
        assertEquals("background", job.events.single { it.type == "heroStarted" }.field("purpose"))
        assertTrue(
            job.events.first { it.type == "stageStarted" }.message.contains("2 backdrops"),
            job.events.first { it.type == "stageStarted" }.message
        )
    }

    @Test
    fun `a backdrop made by the placeholder says it is a stand-in`() = testApplication {
        val app = providerApp(dir, keys = false) { error("never built") }
        application { studioModule(app) }
        val job = app.awaitJob(
            client.start(request(provider = "placeholder", count = 2, extra = withBackdrop)).bodyAsText().obj().str(
                "jobId"
            )
        )
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val asset = app.assets.require(job.events.single { it.type == "candidateSaved" }.field("assetId")!!)
        assertEquals(AssetKind.BACKGROUND, asset.kind); assertTrue(asset.provenance.placeholder)
        assertEquals("MigaSol Classic Pancake Mix backdrop (1:1) candidate 1", asset.name)
    }

    @Test
    fun `a request without a purpose, and one that says hero, are a hero picture, and only the first is recorded without a purpose`() = testApplication {
        val app = providerApp(dir) { FakeGenerator() }
        application { studioModule(app) }
        val plain = app.awaitJob(client.start(request(count = 1)).bodyAsText().obj().str("jobId"))
        assertFalse(plain.request.containsKey("purpose"), "recorded as it always was: ${plain.request}")
        assertEquals(setOf("productId", "shape", "count", "provider"), plain.request.keys)
        val explicit = app.awaitJob(
            client.start(request(count = 1, extra = ",\"purpose\":\"hero\"")).bodyAsText().obj().str("jobId")
        )
        for (job in listOf(plain, explicit)) {
            assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
            val asset = app.assets.require(job.events.single { it.type == "candidateSaved" }.field("assetId")!!)
            assertEquals(AssetKind.HERO, asset.kind); assertEquals(
                "MigaSol Classic Pancake Mix hero (1:1) candidate 1",
                asset.name
            )
            assertTrue(asset.provenance.prompt!!.contains("Composition: product centered"), "the hero prompt")
            assertFalse(job.events.single { it.type == "heroStarted" }.data!!.containsKey("purpose"))
        }
    }

    @Test
    fun `a purpose that is neither hero nor background is a 400 with its own sentence, whatever else is wrong with the request, and no job starts`() = testApplication {
        val app = providerApp(dir) { FakeGenerator() }
        application { studioModule(app) }
        for (bad in listOf("\"Hero\"", "\"\"", "\"banner\"", "\"hero \"", "7", "true")) {
            val error = assertError(
                client.start(request(extra = ",\"purpose\":$bad")),
                HttpStatusCode.BadRequest,
                "bad_request"
            )
            if (bad.startsWith("\"")) assertEquals(purposeSentence, error.str("message"), bad)
        }
        assertTrue(app.jobs.forCampaign(GOLDEN).isEmpty(), "a refused request starts no job")
    }

    @Test
    fun `a backdrop with a reference photo is a 400 for a provider that cannot take a reference, and for one that can it is made from the photograph as the same setting without the product`() = testApplication {
        val app = providerApp(dir) { name -> FakeGenerator(id = name.flag, usesReference = name == GeneratorName.GEMINI) }
        application { studioModule(app) }
        val reference = app.campaigns.require(GOLDEN).media.getValue("hot-cake-mix").referenceAssetId!!
        for (provider in listOf("openai", "placeholder")) {
            val error = assertError(
                client.start(
                    request(provider = provider, extra = "$withBackdrop,\"referenceAssetId\":\"$reference\"")
                ),
                HttpStatusCode.BadRequest,
                "bad_request"
            )
            assertTrue(
                error.str("message").contains("cannot use a reference photo"),
                "$provider: ${error.str("message")}"
            )
        }
        assertTrue(app.jobs.forCampaign(GOLDEN).isEmpty())
        // A provider that takes a reference makes the backdrop from the photograph: the same setting with the product
        // taken away.
        val fromPhoto = client.start(
            request(provider = "gemini", count = 1, extra = "$withBackdrop,\"referenceAssetId\":\"$reference\"")
        )
        assertEquals(HttpStatusCode.Accepted, fromPhoto.status, fromPhoto.bodyAsText())
        val job = app.awaitJob(fromPhoto.bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val c = app.campaigns.require(GOLDEN)
        val creative = backdropCreative(
            c.brief.products.first { it.id == "hot-cake-mix" },
            toBrief(c),
            app.brands.readBrand("migasol")!!
        )
        val saved = app.assets.require(job.events.single { it.type == "candidateSaved" }.field("assetId")!!)
        assertEquals("$backdropFromPhoto $creative $backdropFromPhotoClosing", saved.provenance.prompt)
        assertEquals(backdropPromptFrom(creative, AspectRatio.SQUARE, true), saved.provenance.prompt)
        assertEquals(AssetKind.BACKGROUND, saved.kind); assertEquals(listOf(reference), saved.provenance.derivedFrom)
        assertEquals(true, job.events.single { it.type == "heroStarted" }.field("withReference").toBoolean())
        // The same reference with a hero picture is still accepted.
        val ok = client.start(request(extra = ",\"referenceAssetId\":\"$reference\""))
        assertEquals(HttpStatusCode.Accepted, ok.status, ok.bodyAsText())
        app.awaitJob(ok.bodyAsText().obj().str("jobId"))
    }

    @Test
    fun `the prompt route takes a purpose, so a backdrop gets the backdrop creative part and prompt, a backdrop with a reference gets the prompt that keeps the photograph's setting, and an unknown purpose is a 400`() = testApplication {
        val app = providerApp(dir) { FakeGenerator(usesReference = true) }
        application { studioModule(app) }
        val c = app.campaigns.require(GOLDEN)
        val product = c.brief.products.first { it.id == "hot-cake-mix" }
        val brand = app.brands.readBrand("migasol")!!
        val creative = "Warm morning light, cream and amber tones, a homely breakfast table, natural product photography. A backdrop for an advertisement of ${product.name} for ${toBrief(c).audience}."
        val base = "/api/campaigns/$GOLDEN/prompt?productId=hot-cake-mix&shape=9:16"
        val backdrop = client.getJson("$base&purpose=background")
        assertEquals(creative, backdrop.str("creativePrompt"))
        assertEquals(backdropPromptFrom(creative, AspectRatio.PORTRAIT), backdrop.str("fullPrompt"))
        assertEquals(backdropCreative(product, toBrief(c), brand), backdrop.str("creativePrompt"))
        // Without a purpose, and with hero, it is today's answer.
        val hero = client.getJson(base)
        assertEquals(hero, client.getJson("$base&purpose=hero"))
        assertEquals(
            heroPromptFrom(fillPromptTemplate(product, toBrief(c), brand), AspectRatio.PORTRAIT, false),
            hero.str("fullPrompt")
        )
        assertEquals(
            purposeSentence,
            assertError(client.get("$base&purpose=banner"), HttpStatusCode.BadRequest, "bad_request").str("message")
        )
        val fromPhoto = client.getJson("$base&purpose=background&withReference=true")
        assertEquals(creative, fromPhoto.str("creativePrompt"))
        assertEquals("$backdropFromPhoto $creative $backdropFromPhotoClosing", fromPhoto.str("fullPrompt"))
    }

    /**
     * A flat 512 x 512 picture of [ground] with a 120 x 200 block of [block] in the middle, as PNG: a product alone on
     * a key color.
     */
    private fun productOn(
        ground: Int,
        block: Int = 0x6A2D12,
        blockWidth: Int = 120,
        blockHeight: Int = 200
    ): ByteArray {
        val image = BufferedImage(512, 512, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.color = Color(ground); g.fillRect(0, 0, 512, 512)
        g.color = Color(block); g.fillRect((512 - blockWidth) / 2, (512 - blockHeight) / 2, blockWidth, blockHeight)
        g.dispose()
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    /** Bars of two colors across the whole picture: no ground to remove. */
    private fun stripes(): ByteArray {
        val image = BufferedImage(512, 512, BufferedImage.TYPE_INT_RGB)
        for (x in 0 until 512) for (y in 0 until 512) image.setRGB(x, y, if ((x / 8) % 2 == 0) 0x101010 else 0xF0F0F0)
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    private val withProduct = ",\"purpose\":\"product\""

    @Test
    fun `the product alone is cut out of what the provider drew and saved as a CANDIDATE cut-out with its facts, asked for with the product prompt and the reference photo`() = testApplication {
        val gemini = FakeGenerator(id = "gemini", usesReference = true, answer = { _, _ -> productOn(0x00B140) })
        val app = providerApp(dir) { gemini }
        application { studioModule(app) }
        val reference = app.campaigns.require(GOLDEN).media.getValue("hot-cake-mix").referenceAssetId!!
        val response = client.start(request(count = 1, extra = "$withProduct,\"referenceAssetId\":\"$reference\""))
        assertEquals(HttpStatusCode.Accepted, response.status, response.bodyAsText())
        val job = app.awaitJob(response.bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val c = app.campaigns.require(GOLDEN)
        val preview = client.getJson(
            "/api/campaigns/$GOLDEN/prompt?productId=hot-cake-mix&shape=1:1&purpose=product&withReference=true"
        )
        val creative = productCreative(c.brief.products.first { it.id == "hot-cake-mix" })
        assertEquals(creative, preview.str("creativePrompt"))
        val prompt = gemini.prompts.single()
        assertEquals(preview.str("fullPrompt"), prompt, "the preview is the prompt the provider is sent")
        assertTrue(prompt.startsWith("The attached photograph shows the product.") && prompt.contains(creative) && prompt.contains("Composition: the product alone, whole and upright"), prompt)
        assertTrue(Regex("one pure color, (green|blue|magenta) \\(#[0-9A-F]{6}\\), lit evenly").containsMatchIn(prompt), prompt)
        assertEquals(listOf(true), gemini.references.toList())

        val asset = app.assets.require(job.events.single { it.type == "candidateSaved" }.field("assetId")!!)
        assertEquals(AssetKind.CUTOUT, asset.kind); assertEquals(AssetStatus.CANDIDATE, asset.status)
        assertEquals("MigaSol Classic Pancake Mix alone (1:1) candidate 1", asset.name)
        assertEquals("image/png", asset.file.mediaType); assertTrue(asset.file.hasAlpha)
        val facts = asset.cutout!!
        // The block stood at 196, 156 in a 512 square, but the facts describe the standard frame of the shape, not
        // where the model drew it.
        assertStandardFrame(asset, 1.0, tallShare = 0.66)
        assertTrue(
            abs(asset.file.width - 124) <= 4 && abs(asset.file.height - 204) <= 4,
            "${asset.file.width} x ${asset.file.height}"
        )
        assertEquals("#00B140", facts.ground)
        val p = asset.provenance
        assertEquals(AssetOrigin.GENERATED, p.origin); assertEquals("gemini", p.provider); assertEquals(prompt, p.prompt); assertEquals(creative, p.creativePrompt)
        assertEquals(listOf(reference), p.derivedFrom); assertEquals("1:1", p.shape)
        assertEquals("product", job.request.getValue("purpose").jsonPrimitive.content)
        assertEquals("product", job.events.single { it.type == "heroStarted" }.field("purpose"))
        assertTrue(
            job.events.first { it.type == "stageStarted" }.message.contains("1 product picture of"),
            job.events.first { it.type == "stageStarted" }.message
        )
    }

    /**
     * The facts of [asset] describe the standard frame of aspect [aspect]: centerd, [tallShare] of the canvas height
     * (or 0.80 of its width when that is wider), base at 0.86.
     */
    private fun assertStandardFrame(
        asset: Asset,
        aspect: Double,
        tallShare: Double? = null,
        wideShare: Double? = null
    ) {
        val facts = asset.cutout!!
        val w = asset.file.width
        val h = asset.file.height
        assertTrue(abs(facts.canvasWidth.toDouble() / facts.canvasHeight - aspect) < 0.01, "canvas ${facts.canvasWidth} x ${facts.canvasHeight} has the aspect ${facts.canvasWidth.toDouble() / facts.canvasHeight}, not $aspect")
        assertTrue(abs(facts.x + w / 2.0 - facts.canvasWidth / 2.0) <= 1.0, "centered across: x ${facts.x}, width $w, canvas ${facts.canvasWidth}")
        assertTrue(abs((facts.y + h).toDouble() / facts.canvasHeight - 0.86) < 0.005, "the base stands at ${(facts.y + h).toDouble() / facts.canvasHeight}")
        tallShare?.let { assertTrue(abs(h.toDouble() / facts.canvasHeight - it) < 0.005, "the height is ${h.toDouble() / facts.canvasHeight} of the canvas, not $it") }
        wideShare?.let { assertTrue(abs(w.toDouble() / facts.canvasWidth - it) < 0.005, "the width is ${w.toDouble() / facts.canvasWidth} of the canvas, not $it") }
        assertEquals("#00B140", facts.ground)
    }

    @Test
    fun `a generated product picture is saved with the standard frame of the requested shape, wherever the model drew the product`() = testApplication {
        var block = 120 to 200
        val gemini = FakeGenerator(
            id = "gemini",
            answer = { _, _ -> productOn(0x00B140, blockWidth = block.first, blockHeight = block.second) }
        )
        val app = providerApp(dir) { gemini }
        application { studioModule(app) }
        suspend fun made(shape: String): Asset {
            val job = app.awaitJob(
                client.start(request(count = 1, shape = shape, extra = withProduct)).bodyAsText().obj().str("jobId")
            )
            assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
            return app.assets.require(job.events.single { it.type == "candidateSaved" }.field("assetId")!!)
        }
        // A tall product is 0.66 of the canvas height in every shape.
        assertStandardFrame(made("1:1"), 1.0, tallShare = 0.66)
        assertStandardFrame(made("9:16"), 9.0 / 16, tallShare = 0.66)
        assertStandardFrame(made("16:9"), 16.0 / 9, tallShare = 0.66)
        // A wide product that would then be wider than 0.80 of the canvas width is 0.80 of it, whatever the shape; the
        // file is not changed.
        block = 400 to 100
        val wide = made("9:16")
        assertStandardFrame(wide, 9.0 / 16, wideShare = 0.80)
        assertTrue(
            abs(wide.file.width - 404) <= 4 && abs(wide.file.height - 104) <= 4,
            "${wide.file.width} x ${wide.file.height}: the cut-out's file is as keyed"
        )
    }

    @Test
    fun `the product alone with the placeholder is a 400 with its own sentence, and no job starts`() = testApplication {
        val app = providerApp(dir, keys = false) { error("never built") }
        application { studioModule(app) }
        val error = assertError(client.start(request(provider = "placeholder", count = 1, extra = withProduct)), HttpStatusCode.BadRequest, "bad_request")
        assertEquals("The placeholder draws a pattern, not a product, so it cannot make the product alone. Choose an image provider.", error.str("message"))
        assertTrue(app.jobs.forCampaign(GOLDEN).isEmpty(), "a refused request starts no job")
    }

    @Test
    fun `a product picture that cannot be cut out is not saved, the call is a warning with the sentence, and a job in which none can be is FAILED with it`() = testApplication {
        var mode = "striped"
        val gemini = FakeGenerator(answer = { number, _ -> if (mode == "striped" || number == 2) stripes() else productOn(0x00B140) })
        val app = providerApp(dir) { gemini }
        application { studioModule(app) }
        val failed = app.awaitJob(client.start(request(count = 1, extra = withProduct)).bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.FAILED, failed.status)
        assertEquals(NOT_PLAIN, failed.error)
        assertEquals(
            "Product picture 1 of 1 was not made: $NOT_PLAIN",
            failed.events.single { it.type == "warning" }.message
        )
        assertTrue(app.assets.all().none { it.provenance.jobId == failed.id }, "nothing was saved")

        mode = "one of two"
        val job = app.awaitJob(client.start(request(count = 2, extra = withProduct)).bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(1, job.events.count { it.type == "candidateSaved" })
        assertEquals(1, job.events.count { it.type == "warning" && it.message.startsWith("Product picture ") && it.message.endsWith(NOT_PLAIN) })
    }

    @Test
    fun `the color a product is asked for on is the one of green, blue and magenta furthest from the colors of its own picture, and green when it has none`() = testApplication {
        val app = providerApp(dir) { FakeGenerator(usesReference = true) }
        application { studioModule(app) }
        val c = app.campaigns.require(GOLDEN)
        fun colorOfPrompt(media: ProductMedia): String {
            app.campaigns.write(c.copy(media = c.media + ("hot-cake-mix" to media)))
            val prompt = runBlocking { client
                .getJson("/api/campaigns/$GOLDEN/prompt?productId=hot-cake-mix&shape=1:1&purpose=product")
                .str("fullPrompt") }
            return Regex("one pure color, (\\w+) \\((#[0-9A-F]{6})\\)")
                .find(prompt)!!
                .groupValues
                .drop(1)
                .joinToString(" ")
        }
        fun pictureOf(rgb: Int, kind: AssetKind) = app.assets.create(
            AssetDraft("A flat picture", kind, "migasol", GOLDEN, "hot-cake-mix", fileName = "flat.png"),
            inspectImage(productOn(rgb, rgb)),
            Provenance(origin = AssetOrigin.UPLOADED, createdAt = "2026-01-01T00:00:00Z")
        ).id
        assertEquals("green #00B140", colorOfPrompt(ProductMedia()))
        assertEquals(
            "magenta #E6007E",
            colorOfPrompt(ProductMedia(referenceAssetId = pictureOf(0x00B140, AssetKind.REFERENCE)))
        )
        assertEquals("green #00B140", colorOfPrompt(ProductMedia(heroAssetId = pictureOf(0xE6007E, AssetKind.HERO))))
        assertEquals("magenta #E6007E", colorOfPrompt(ProductMedia(heroAssetId = pictureOf(0x0047BB, AssetKind.HERO))))
        // The reference photograph is the one asked, not the hero: a green hero with a magenta reference gives green.
        assertEquals(
            "green #00B140",
            colorOfPrompt(
                ProductMedia(
                    heroAssetId = pictureOf(0x00B140, AssetKind.HERO),
                    referenceAssetId = pictureOf(0xE6007E, AssetKind.REFERENCE)
                )
            )
        )
    }

    @Test
    fun `the product creative part is the name and the description, each ended by one full stop, and the prompt for it keeps the framing and no-text sentences`() {
        val product = Product("p", "Fizz.", "A drink")
        assertEquals("Fizz. A drink.", productCreative(product))
        assertEquals("Fizz. A drink!", productCreative(product.copy(description = "A drink!")))
        assertEquals("Fizz.", productCreative(product.copy(description = "")))
        val prompt = productAlonePromptFrom("Fizz. A drink.", "green", "#00B140")
        assertEquals(
            "Fizz. A drink. Composition: the product alone, whole and upright, seen from the front, centered and filling about two thirds of the frame's height, " +
                "on a flat background of one pure color, green (#00B140), lit evenly from edge to edge: no gradient, no texture, no floor line, no shadow, " +
                "no reflection, no props and no other object. Use that color nowhere on the product. No text, lettering, logos or watermarks anywhere in the image.",
            prompt
        )
    }
}
