package io.github.clacy44.creative.studio.picture

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.pngBytes
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.FakeGenerator
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.production.field
import io.github.clacy44.creative.studio.production.providerApp
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.upload
import io.ktor.client.HttpClient
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

/** S7: a production run says where a hero came from by what the library recorded, not by "supplied by you". */
class HeroWordingTest {
    @TempDir
    lateinit var dir: Path

    private val summer = "summer-refresh"
    private val product = "citrus-sparkling-water"
    private val body = "{\"productIds\":[\"$product\"],\"formatIds\":[\"social-square\"],\"provider\":\"placeholder\"}"

    private suspend fun HttpClient.heroMessage(app: StudioApp): String {
        val started = postJson("/api/campaigns/$summer/produce", body)
        assertEquals(HttpStatusCode.Accepted, started.status, started.bodyAsText())
        val job = app.awaitJob(started.bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val resolved = job.events.single { it.type == "heroResolved" }
        assertEquals("supplied", resolved.field("source"), "the pipeline's own word is unchanged")
        return resolved.message
    }

    private suspend fun HttpClient.chooseHero(assetId: String) {
        val answer = postJson(
            "/api/assets/$assetId/accept",
            "{\"useAsHeroFor\":\"$product\",\"campaignId\":\"$summer\"}"
        )
        assertEquals(HttpStatusCode.OK, answer.status, answer.bodyAsText())
    }

    @Test
    fun `the event for a hero names its recorded origin, whether a starting picture, an upload or a generated one chosen earlier`() = testApplication {
        val gemini = FakeGenerator(id = "gemini", model = "fake-image-model")
        val app = providerApp(dir) { gemini }
        application { studioModule(app) }
        val brandId = app.campaigns.require(summer).brandId
        // The example's own pictures are the starting ones: choose one as the hero.
        val seeded = app.assets.all().first { it.productId == product && it.provenance.origin == AssetOrigin.SEEDED }
        client.chooseHero(seeded.id)
        val starting = client.heroMessage(app)
        assertTrue("starting pictures" in starting, starting)

        val uploaded = client.upload(
            pngBytes(600, 600, 0x884422),
            "mine.png",
            "{\"brandId\":\"$brandId\",\"kind\":\"hero\",\"productId\":\"$product\"}",
            "image/png"
        )
        assertEquals(HttpStatusCode.Created, uploaded.status, uploaded.bodyAsText())
        client.chooseHero(uploaded.bodyAsText().obj().str("id"))
        val mine = client.heroMessage(app)
        assertTrue("uploaded by you" in mine, mine)

        val generation = client.postJson(
            "/api/campaigns/$summer/generations",
            "{\"productId\":\"$product\",\"shape\":\"1:1\",\"count\":1,\"provider\":\"gemini\"}"
        )
        val made = app.awaitJob(generation.bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, made.status, made.error)
        client.chooseHero(made.events.single { it.type == "candidateSaved" }.field("assetId")!!)
        val generated = client.heroMessage(app)
        assertTrue("generated earlier" in generated, generated)
        for (text in listOf(starting, mine, generated)) assertTrue("supplied by you" !in text, text)
    }
}
