package io.github.clacy44.creative.studio.job.store

import io.github.clacy44.creative.studio.activity.routes.endedJob
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.workspace.Workspace
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class JobStoreTest {
    @TempDir
    lateinit var dir: Path

    private val workspace by lazy { Workspace(dir.resolve("workspace")) }
    private val now = Instant.parse("2026-06-01T12:00:00Z")
    private val heard = mutableListOf<String>()
    private val removed = mutableListOf<String>()

    private val store by lazy {
        JobStore(
            ws = workspace,
            onSaved = { job -> heard += job.id + " " + Files.isRegularFile(workspace.jobFile(job.id)) },
            onRemoved = { id -> removed += id + " " + Files.exists(workspace.jobFile(id)) }
        )
    }

    private fun job(number: Int, campaignId: String, minutesAgo: Long, status: JobStatus = JobStatus.SUCCEEDED): Job =
        endedJob(number, now.minus(minutesAgo, ChronoUnit.MINUTES), campaignId, status)

    @Test
    fun `a save is announced after its file has been written`() {
        store.put(job(1, "alpha-camp", 5))

        assertEquals(listOf("job_000000000001 true"), heard)
    }

    @Test
    fun `removing a campaign's finished jobs announces each removed file and no other job`() {
        listOf(
            job(1, "alpha-camp", 5),
            job(2, "alpha-camp", 4, JobStatus.RUNNING),
            job(3, "alpha-camp", 3, JobStatus.FAILED),
            job(4, "beta-camp", 2)
        ).forEach(store::put)

        assertEquals(2, store.removeFinished("alpha-camp"))

        assertEquals(setOf("job_000000000001 false", "job_000000000003 false"), removed.toSet())
        assertEquals(2, removed.size)
    }

    @Test
    fun `readable lists every job newest first and skips a file that is not a job`() {
        store.put(job(1, "alpha-camp", 30))
        store.put(job(2, "beta-camp", 10))
        store.put(job(3, "alpha-camp", 20))
        Files.writeString(workspace.resolve("jobs", "job_zzzzzzzzzzzz.json"), "{ not json")
        Files.writeString(workspace.resolve("jobs", "job_yyyyyyyyyyyy.json"), """{"hello":"world"}""")

        assertEquals(listOf(2, 3, 1).map { "job_" + it.toString().padStart(12, '0') }, store.readable().map { it.id })
        assertEquals(listOf("job_000000000003", "job_000000000001"), store.readableForCampaign("alpha-camp").map { it.id })
        assertTrue(store.readableForCampaign("no-such").isEmpty())
    }
}
