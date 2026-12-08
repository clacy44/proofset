package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.document.ImageLayer
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.asset.model.AssetStatus
import io.github.clacy44.creative.studio.changingLayer
import io.github.clacy44.creative.studio.document
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.getJson
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.layer
import io.github.clacy44.creative.studio.long
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.save
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.withText
import io.ktor.client.HttpClient
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

@Tag("slow")
class PipelineRunnerTest {
    @TempDir
    lateinit var dir: Path

    private val summer = "summer-refresh"
    private val twoFormats = """"formatIds":["social-square","leaderboard"]"""

    private suspend fun HttpClient.produce(
        campaign: String,
        body: String
    ): HttpResponse =
        postJson("/api/campaigns/$campaign/produce", body)

    @Test
    fun `a PRODUCE job on a seeded campaign with the placeholder generator emits stageStarted and stageFinished for every stage in order and creativeDone for every key`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val assetsBefore = app.assets.all().size
        val started = client.produce(summer, "{$twoFormats,\"provider\":\"placeholder\"}")
        assertEquals(HttpStatusCode.Accepted, started.status, started.bodyAsText())
        val job = app.awaitJob(started.bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)

        val stages = listOf("localize", "legalCheck", "resolveHeroes", "composeAndCheck", "report")
        val seen = job.events.filter { it.type == "stageStarted" || it.type == "stageFinished" }.map { it.type to it.stage }
        assertEquals(
            stages.flatMap { listOf("stageStarted" to it, "stageFinished" to it) },
            seen.take(10),
            "the pipeline's five stages, each started then finished, in order"
        )
        assertEquals(
            listOf(
                "stageStarted" to "import",
                "stageFinished" to "import",
                "stageStarted" to "review",
                "stageFinished" to "review"
            ),
            seen.drop(10)
        )

        val campaign = app.campaigns.require(summer)
        val expected = campaign.brief.products.flatMap { p -> listOf("social-square", "leaderboard").flatMap { f -> app.campaignViews.locales(campaign).map { "${p.id}/$f/$it" } } }
        assertEquals(8, expected.size)
        val done = job.events.filter { it.type == "creativeDone" && it.stage == "composeAndCheck" }.mapNotNull { it.field("key") }
        assertEquals(expected.sorted(), done.sorted(), "creativeDone for every key, once")
        assertEquals(
            expected.sorted(),
            app.documents.keys(summer).map { it.toString() }.sorted(),
            "every creative was imported"
        )
        expected.forEach { text ->
            val key = DocKey.parse(text)!!
            val doc = app.documents.read(summer, key)!!
            assertEquals(
                doc.revision,
                app.reviews.readReview(summer, key)?.revision,
                "$text is reviewed at its saved revision"
            )
        }
        assertTrue(
            job.events.none { it.type == "providerCall" },
            "every product has a hero, so no generator was called"
        )
        assertEquals(assetsBefore, app.assets.all().size, "and no picture was made")
        assertTrue(job.events.filter { it.type == "heroResolved" }.all { it.field("source") in setOf("supplied", "generatedEarlier") })
        val result = job.result!!
        assertEquals(8, result.getValue("built").toString().toInt())
        val runId = result.str("runId")
        assertFalse(
            Files.exists(app.workspace.runDir(summer, runId)),
            "the run's own files (report, pictures) are not kept: nothing reads them"
        )
        assertFalse(
            Files.exists(app.workspace.resolve("campaigns", summer, "runs")),
            "and there is no runs folder at all"
        )
        // The job file on disk carries the same events, and the campaign lists the job.
        assertEquals(job.events.size, app.jobs.get(job.id)!!.events.size)
        assertEquals(listOf(job.id), app.jobs.forCampaign(summer).map { it.id })
    }

    @Test
    fun `the run's result counts the creatives that use a stand-in as blocked, the way their review does, and a run with real pictures has none`() = testApplication {
        val app = providerApp(dir, keys = false) { error("never") }
        application { studioModule(app) }
        // Every product has its own picture: nothing is blocked.
        val real = app.awaitJob(client.produce(summer, "{\"formatIds\":[\"social-square\"],\"provider\":\"placeholder\"}").bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, real.status, real.error)
        assertEquals(4, real.result!!.getValue("built").toString().toInt())
        assertEquals(0, real.result.getValue("blocked").toString().toInt())
        assertEquals(
            "Reviewed 4 creatives: 0 to fix.",
            real.events.single { it.type == "stageFinished" && it.stage == "review" }.message
        )
        // One product has none: the placeholder makes it, and the creatives drawn from it (one per language) are
        // blocked.
        val c = app.campaigns.require(summer)
        app.campaigns.write(c.copy(media = c.media - "citrus-sparkling-water"))
        val job = app.awaitJob(client.produce(summer, "{\"formatIds\":[\"social-square\"],\"provider\":\"placeholder\"}").bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val built = job.result!!.getValue("built").toString().toInt()
        val blocked = job.result.getValue("blocked").toString().toInt()
        assertEquals(4, built)
        assertEquals(2, blocked)
        val reviewedBlocked = app.documents.keys(summer).count { key ->
            app.reviews.readReview(summer, key)?.outcomes.orEmpty().any { it.check == "placeholder_image" && it.status == Status.BLOCKING }
        }
        assertEquals(
            blocked,
            reviewedBlocked,
            "the number the run says is the number of creatives whose review is blocked by the stand-in"
        )
    }

    @Test
    fun `a second run while the first is going is a conflict, and a run with no way to make a missing hero says which products`() = testApplication {
        val app = providerApp(dir, keys = false) { error("no provider is built without a key") }
        application { studioModule(app) }
        val first = client.produce(summer, "{$twoFormats,\"provider\":\"placeholder\"}")
        assertEquals(HttpStatusCode.Accepted, first.status)
        assertError(client.produce(summer, "{\"provider\":\"placeholder\"}"), HttpStatusCode.Conflict, "conflict")
        app.awaitJob(first.bodyAsText().obj().str("jobId"))

        // A product without a hero image, no provider named and no key set: nothing could make it, so the request is
        // refused.
        val c = app.campaigns.require(summer)
        app.campaigns.write(c.copy(media = c.media - "citrus-sparkling-water"))
        val refused = assertError(client.produce(summer, "{}"), HttpStatusCode.Conflict, "no_hero_source")
        assertEquals(
            "No hero picture exists for Citrus Sparkling Water and no image provider is set up. Upload a photo, or add a provider key and restart the studio.",
            refused.str("message"), "the sentence names the product, not its id"
        )
        assertEquals(listOf("citrus-sparkling-water"), refused.getValue("details").jsonObject.getValue("productIds").jsonArray.map { it.toString().trim('"') })
        // A product subset that does not include it is fine.
        val ok = client.produce(summer, "{\"productIds\":[\"sea-salt-dark-chocolate\"],$twoFormats}")
        assertEquals(HttpStatusCode.Accepted, ok.status, ok.bodyAsText())
        assertEquals(JobStatus.SUCCEEDED, app.awaitJob(ok.bodyAsText().obj().str("jobId")).status)
        // A provider that needs a key it has not got, a provider that does not exist, a product or format outside the
        // campaign.
        assertError(
            client.produce(summer, "{\"provider\":\"gemini\"}"),
            HttpStatusCode.Conflict,
            "provider_unavailable"
        )
        assertError(client.produce(summer, "{\"provider\":\"midjourney\"}"), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.produce(summer, "{\"productIds\":[\"nope\"]}"), HttpStatusCode.BadRequest, "bad_request")
        assertError(
            client.produce(summer, "{\"formatIds\":[\"billboard-xl\"]}"),
            HttpStatusCode.BadRequest,
            "bad_request"
        )
        assertError(client.produce("no-such-campaign", "{}"), HttpStatusCode.NotFound, "not_found")
    }

    @Test
    fun `a product without a hero is made once by the provider, kept in the library with its provenance, and reused by the next run`() = testApplication {
        val gemini = FakeGenerator(id = "gemini", model = "fake-image-model", usesReference = true)
        val app = providerApp(dir) { gemini }
        application { studioModule(app) }
        val c = app.campaigns.require(summer)
        // it has a reference photo, not a chosen hero, in the example
        app.campaigns.write(c.copy(media = c.media - "citrus-sparkling-water"))
        val body = "{\"productIds\":[\"citrus-sparkling-water\"],$twoFormats,\"provider\":\"gemini\"}"
        val job = app.awaitJob(client.produce(summer, body).bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals(1, gemini.calls.get(), "one hero for one product in the single-hero mode")
        val call = job.events.single { it.type == "providerCall" }
        assertEquals("gemini", call.field("provider")); assertEquals("fake-image-model", call.field("model"))
        assertNotNull(call.field("ms")?.toLongOrNull())
        val resolved = job.events.single { it.type == "heroResolved" }
        assertEquals("generatedNow", resolved.field("source"))
        val key = resolved.field("key")!!
        val made = app.assets.all().single { it.provenance.pipelineKey == key }
        assertEquals("gemini", made.provenance.provider); assertEquals("fake-image-model", made.provenance.model)
        assertEquals(gemini.prompts.single(), made.provenance.prompt); assertEquals(job.id, made.provenance.jobId)
        assertEquals(AssetStatus.ACTIVE, made.status)
        assertEquals(
            made.id,
            app.campaigns.require(summer).media.getValue("citrus-sparkling-water").heroAssetId,
            "the product now has the picture as its chosen hero"
        )
        val hero = app.documents
            .read(summer, DocKey.parse("citrus-sparkling-water/social-square/en")!!)!!
            .layers
            .filterIsInstance<ImageLayer>()
            .single { it.slot == "hero" }
        assertEquals(made.id, hero.asset, "the document shows the asset, not a path inside the run")
        assertTrue(app.reviews.readReview(summer, DocKey.parse("citrus-sparkling-water/social-square/en")!!)!!.outcomes.any { it.check == "generated_lettering" }, "a generated picture is flagged for a person to look at")

        // Second run: the chosen hero is supplied, so nothing is generated again.
        val again = app.awaitJob(client.produce(summer, body).bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, again.status, again.error)
        assertEquals(1, gemini.calls.get())
        assertEquals("supplied", again.events.single { it.type == "heroResolved" }.field("source"))
        assertFalse(
            listOf(job, again).any { j -> j.events.any { it.message.contains(FAKE_KEY) } || app.jobs.get(j.id)!!.toString().contains(FAKE_KEY) }
        )
    }

    @Test
    fun `with the placeholder generator a missing hero becomes a stand-in asset, and the review calls the creative blocking`() = testApplication {
        val app = providerApp(dir, keys = false) { error("never") }
        application { studioModule(app) }
        val c = app.campaigns.require(summer)
        app.campaigns.write(c.copy(media = c.media - "citrus-sparkling-water"))
        val body = "{\"productIds\":[\"citrus-sparkling-water\"],\"formatIds\":[\"social-square\"],\"provider\":\"placeholder\"}"
        val job = app.awaitJob(client.produce(summer, body).bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        assertEquals("placeholder", job.events.single { it.type == "heroResolved" }.field("source"))
        val stand = app.assets.get(app.campaigns.require(summer).media.getValue("citrus-sparkling-water").heroAssetId!!)!!
        assertTrue(stand.provenance.placeholder, "it is flagged as a stand-in")
        val review = app.reviews.readReview(summer, DocKey.parse("citrus-sparkling-water/social-square/en")!!)!!
        assertEquals(Status.BLOCKING, review.worst)
        assertEquals(Status.BLOCKING, review.outcomes.single { it.check == "placeholder_image" }.status)
        // The next run does not treat the stand-in as a supplied hero, and does not make a second copy.
        val again = app.awaitJob(client.produce(summer, body).bodyAsText().obj().str("jobId"))
        assertEquals("placeholder", again.events.single { it.type == "heroResolved" }.field("source"))
        assertEquals(1, app.assets.all().count { it.provenance.placeholder })
    }

    @Test
    fun `a legal flag stops the run before anything is made, and the job says so`() = testApplication {
        val app = providerApp(dir) { FakeGenerator() }
        application { studioModule(app) }
        val c = app.campaigns.require(summer)
        app.campaigns.write(c.copy(copy = c.copy.mapValues { (_, v) -> v.copy(cta = "Free shipping today") }))
        val job = app.awaitJob(
            client.produce(summer, "{$twoFormats,\"provider\":\"placeholder\"}").bodyAsText().obj().str("jobId")
        )
        assertEquals(JobStatus.FAILED, job.status)
        assertTrue(job.error!!.contains("free", ignoreCase = true) && job.error.contains("stopped"), job.error)
        assertTrue(job.events.any { it.type == "legalFlag" })
        assertTrue(job.events.none { it.type == "creativeDone" || it.type == "heroStarted" })
        assertTrue(app.documents.keys(summer).isEmpty(), "nothing was saved")
    }

    @Test
    fun `a run can be cancelled while a provider call is slow, and nothing half-made is saved`() = testApplication {
        val slow = FakeGenerator(onCall = { delay(60.seconds) })
        val app = providerApp(dir) { slow }
        application { studioModule(app) }
        val c = app.campaigns.require(summer)
        app.campaigns.write(c.copy(media = c.media - "citrus-sparkling-water"))
        val id = client
            .produce(summer, "{\"productIds\":[\"citrus-sparkling-water\"],\"provider\":\"gemini\"}")
            .bodyAsText()
            .obj()
            .str("jobId")
        app.awaitEvent(id, "heroStarted")
        delay(200.milliseconds)
        val cancelled = app.jobRunner.cancel(id)
        assertEquals(JobStatus.CANCELLED, cancelled.status)
        assertTrue(app.documents.keys(summer).isEmpty())
        assertTrue(app.assets.all().none { it.provenance.jobId == id })
    }

    @Test
    fun `a creative the person edited is merged with the new run, not replaced`() = testApplication {
        val app = providerApp(dir, keys = false) { error("never") }
        application { studioModule(app) }
        val body = "{\"productIds\":[\"citrus-sparkling-water\"],\"formatIds\":[\"social-square\"],\"provider\":\"placeholder\"}"
        assertEquals(
            JobStatus.SUCCEEDED,
            app.awaitJob(client.produce(summer, body).bodyAsText().obj().str("jobId")).status
        )
        val path = "/api/campaigns/$summer/documents/citrus-sparkling-water/social-square/en"
        val view = client.getJson(path)
        val saved = client.save(
            path,
            view,
            view.document().changingLayer("headline") { it.withText("text", "Edited by a person") }
        )
        assertEquals(HttpStatusCode.OK, saved.status, saved.bodyAsText())
        val editedRevision = saved.bodyAsText().obj().document().long("revision")
        assertEquals(
            JobStatus.SUCCEEDED,
            app.awaitJob(client.produce(summer, body).bodyAsText().obj().str("jobId")).status
        )
        val after = client.getJson(path).document()
        assertEquals(
            "Edited by a person",
            after.layer("headline").str("text"),
            "the edit is an override, so the run keeps it"
        )
        assertEquals(
            editedRevision,
            after.long("revision"),
            "and a run that changes nothing writes nothing, so an approval of it would still count"
        )
    }
}
