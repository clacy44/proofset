package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.generate.GeneratorName
import io.github.clacy44.creative.pipeline.generate.placeholder.PlaceholderImageGenerator
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.examplesFolder
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.workspace.seed.seedIfNeeded
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

@Tag("slow")
class SeedProductionTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `a first start leaves the two campaigns it produces with creatives and review results, calls no provider, and leaves the two it finishes later without`() {
        val app = StudioApp(
            StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, examplesFolder), emptyMap(),
            generatorFactory = { name, _ -> if (name == GeneratorName.PLACEHOLDER) PlaceholderImageGenerator() else error("no provider may be built during the seed") }
        )
        val started = System.nanoTime()
        assertTrue(runBlocking { seedIfNeeded(app) { campaigns -> seedProduction(app, campaigns) } })
        val seconds = (System.nanoTime() - started) / 1e9
        println("SEED production and review of both campaigns: $seconds s")
        assertTrue(Files.isRegularFile(app.workspace.workspaceFile))

        assertEquals(
            listOf("migasol-golden-mornings", "own-the-climb", "skin-simplified", "summer-refresh", "turn-it-up"),
            app.campaigns.ids()
        )

        for (later in listOf("own-the-climb", "skin-simplified", "turn-it-up"))
            assertTrue(app.documents.keys(later).isEmpty() && app.jobs.forCampaign(later).isEmpty(), "$later has no creatives and no job until the step after the first start")

        for (c in app.campaigns.all().filter { it.id in listOf("migasol-golden-mornings", "summer-refresh") }) {
            val expected = app.campaignViews.expectedKeys(c)
            assertEquals(
                expected.map { it.toString() }.sorted(),
                app.documents.keys(c.id).map { it.toString() }.sorted(),
                "every expected creative of ${c.id} exists"
            )
            assertTrue(app.documents.failures(c.id).isEmpty(), "none of the example creatives fails its layout")
            expected.forEach { key ->
                val doc = app.documents.read(c.id, key)!!
                assertEquals(doc.revision, app.reviews.readReview(c.id, key)?.revision, "$key is reviewed at its saved revision")
            }
            val jobs = app.jobs.forCampaign(c.id)
            val job = jobs.single { it.kind == JobKind.PRODUCE }
            assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
            assertTrue(job.events.any { it.message == "Seed production: no images generated." })
            assertTrue(job.events.none { it.type == "providerCall" || it.type == "candidateSaved" })
            val counts = app.campaignViews.view(c).counts
            println("SEED ${c.id}: $counts")
            assertEquals(expected.size, counts.documents)
        }

        assertTrue(
            app.assets.all().none { it.provenance.placeholder },
            "no stand-in picture was made: every product already has a hero"
        )
    }
}
