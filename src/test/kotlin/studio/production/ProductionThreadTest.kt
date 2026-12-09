package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.storage.impl.MemoryObjectStore
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.workspace.HoldingStore
import io.github.clacy44.creative.studio.workspace.defaultPoolIsFree
import io.github.clacy44.creative.studio.workspace.mirroredApp
import io.ktor.client.statement.bodyAsText
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.io.TempDir

/**
 * A production writes the stand-in picture of a hero it could not make, and then saves its creatives; neither write
 * may hold a compute thread.
 */
class ProductionThreadTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `the write of a stand-in hero, held by a slow bucket, leaves the default dispatcher free`() = testApplication {
        val store = HoldingStore(MemoryObjectStore()) { "/assets/" in it }
        val app = mirroredApp(dir, store)
        application { studioModule(app) }
        val campaign = app.campaigns.require("summer-refresh")
        app.campaigns.write(campaign.copy(media = campaign.media - "citrus-sparkling-water"))

        try {
            store.armed = true
            val body = """{"productIds":["citrus-sparkling-water"],"formatIds":["social-square"],"provider":"placeholder"}"""
            val started = client.postJson("/api/campaigns/summer-refresh/produce", body).bodyAsText()
            val jobId = Regex("\"jobId\"\\s*:\\s*\"([^\"]+)\"").find(started)?.groupValues?.get(1) ?: fail(started)
            assertTrue(
                withContext(Dispatchers.IO) { store.entered.await(120, TimeUnit.SECONDS) },
                "the production never wrote a stand-in picture"
            )

            if (!defaultPoolIsFree())
                fail("a thread of Dispatchers.Default was held by the write of the stand-in")

            store.release.countDown()
            assertEquals(JobStatus.SUCCEEDED, app.awaitJob(jobId).status)
        } finally {
            store.release.countDown()
        }
    }

    @Test
    fun `the save of the creatives, held by a slow bucket, leaves the default dispatcher free`() = testApplication {
        val store = HoldingStore(MemoryObjectStore()) { "/documents/" in it && !it.endsWith("failures.json") }
        val app = mirroredApp(dir, store)
        application { studioModule(app) }

        try {
            store.armed = true
            val body = """{"productIds":["citrus-sparkling-water"],"formatIds":["social-square"],"provider":"placeholder"}"""
            val started = client.postJson("/api/campaigns/summer-refresh/produce", body).bodyAsText()
            val jobId = Regex("\"jobId\"\\s*:\\s*\"([^\"]+)\"").find(started)?.groupValues?.get(1) ?: fail(started)
            assertTrue(
                withContext(Dispatchers.IO) { store.entered.await(120, TimeUnit.SECONDS) },
                "the production never saved a creative"
            )

            if (!defaultPoolIsFree())
                fail("a thread of Dispatchers.Default was held by the save of the creatives")

            store.release.countDown()
            assertEquals(JobStatus.SUCCEEDED, app.awaitJob(jobId).status)
        } finally {
            store.release.countDown()
        }
    }
}
