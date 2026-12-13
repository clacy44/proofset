package io.github.clacy44.creative.studio.activity.routes

import io.github.clacy44.creative.studio.activity.model.JobOrigin
import io.github.clacy44.creative.studio.activity.model.JobSurface
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApp
import io.github.clacy44.creative.studio.testApplication
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class ActivityPersistenceTest {
    @TempDir
    lateinit var dir: Path

    private val finishedAt = Instant.now().truncatedTo(ChronoUnit.MINUTES)

    @Test
    fun `a studio opened again on the same folder lists the same jobs, origins and seen marks`() = testApplication {
        val first = testApp(dir)
        first.writeCampaign()
        first.jobs.put(endedJob(1, finishedAt))
        first.jobs.put(endedJob(2, finishedAt.minusSeconds(30)))
        val origin = JobOrigin(JobSurface.EXPORT_PAGE, "/campaigns/$CAMPAIGN/export")
        first.activity.setOrigin("job_000000000001", origin)
        first.activity.markSeen(listOf("job_000000000001"))
        first.activity.dismiss(listOf("job_000000000002"))

        val second = testApp(dir)
        application { studioModule(second) }
        val items = client.activityPage().items

        assertEquals(listOf("job_000000000001"), items.map { it.job.id })
        assertEquals(origin, items.single().origin)
        assertTrue(items.single().seen)
        assertEquals(JobStatus.SUCCEEDED, items.single().job.status)
    }

    @Test
    fun `a file in the jobs folder that is not a job does not stop the feed`() = testApplication {
        val app = testApp(dir)
        app.writeCampaign()
        app.jobs.put(endedJob(1, finishedAt))
        Files.writeString(app.workspace.resolve("jobs", "job_zzzzzzzzzzzz.json"), "{ not json")
        application { studioModule(app) }

        assertEquals(listOf("job_000000000001"), client.activityPage().items.map { it.job.id })
    }

    @Test
    fun `a damaged marks file leaves the feed working with every job unseen`() = testApplication {
        val app = testApp(dir)
        app.writeCampaign()
        app.jobs.put(endedJob(1, finishedAt))
        Files.createDirectories(app.workspace.resolve("activity"))
        Files.writeString(app.workspace.resolve("activity", "marks.json"), "{ not json")
        application { studioModule(app) }

        val item = client.activityPage().items.single()
        assertFalse(item.seen)
        assertNull(item.origin)
    }

    @Test
    fun `removing a campaign's finished jobs also removes them from the feed's memory`() = testApplication {
        val app = testApp(dir)
        app.writeCampaign()
        app.jobs.put(endedJob(1, finishedAt))
        application { studioModule(app) }
        assertEquals(1, client.activityPage().items.size)

        app.jobs.removeFinished(CAMPAIGN)

        assertEquals(emptyList(), app.jobFeed.all())
    }
}
