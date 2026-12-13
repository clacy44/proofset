package io.github.clacy44.creative.studio.activity

import io.github.clacy44.creative.studio.activity.routes.endedJob
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobStatus
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.runBlocking

class JobFeedTest {
    private val now = Instant.parse("2026-06-01T12:00:00Z")

    private fun running(number: Int, createdAt: Instant) = endedJob(number, createdAt).copy(
        status = JobStatus.RUNNING,
        createdAt = createdAt.toString(),
        finishedAt = null
    )

    @Test
    fun `a job saved while the folder is being read wins over the older copy the read found`() = runBlocking {
        val feed = JobFeed()
        val older = running(1, now)
        val newer = endedJob(1, now.plusSeconds(30))

        feed.fillOnce {
            feed.saved(newer)
            listOf(older)
        }

        assertEquals(JobStatus.SUCCEEDED, feed.all().single().status)
        assertEquals(newer.finishedAt, feed.all().single().finishedAt)
    }

    @Test
    fun `a job saved before the read stays as saved, and a job only the read found is added`() = runBlocking {
        val feed = JobFeed()
        feed.saved(endedJob(1, now))

        feed.fillOnce { listOf(running(1, now), running(2, now)) }

        val statuses = feed.all().associate { it.id to it.status }
        assertEquals(mapOf("job_000000000001" to JobStatus.SUCCEEDED, "job_000000000002" to JobStatus.RUNNING), statuses)
    }

    @Test
    fun `the folder is read once, and a read that failed is tried again`() = runBlocking {
        val feed = JobFeed()
        var reads = 0

        assertFailsWith<IllegalStateException> { feed.fillOnce { reads++; error("the disk is busy") } }
        feed.fillOnce { reads++; listOf(endedJob(1, now)) }
        feed.fillOnce { reads++; listOf(endedJob(2, now)) }

        assertEquals(2, reads)
        assertEquals(listOf("job_000000000001"), feed.all().map { it.id })
    }

    @Test
    fun `a job removed while the folder is being read does not come back from the read`() = runBlocking {
        val feed = JobFeed()

        feed.fillOnce {
            feed.removed("job_000000000001")
            listOf(endedJob(1, now), endedJob(2, now))
        }
        feed.removed("job_000000000002")

        assertEquals(emptyList(), feed.all())
    }

    @Test
    fun `a job removed during the iteration of the list the read returns does not come back`() = runBlocking {
        val feed = JobFeed()
        val jobs = listOf(endedJob(1, now), endedJob(2, now))
        val watched = object : AbstractList<Job>() {
            override val size = jobs.size

            override fun get(index: Int): Job {
                if (index == 1)
                    feed.removed("job_000000000001")

                return jobs[index]
            }
        }

        feed.fillOnce { watched }

        assertEquals(listOf("job_000000000002"), feed.all().map { it.id })
    }

    @Test
    fun `a summary holds no events`() {
        val feed = JobFeed()

        feed.saved(endedJob(1, now))

        assertEquals(emptyList(), feed.all().single().events)
    }

    @Test
    fun `prune drops ended jobs created before the moment and keeps every active job`() {
        val feed = JobFeed()
        val cutoff = now.minus(48, ChronoUnit.HOURS)
        feed.saved(running(1, cutoff.minus(1, ChronoUnit.DAYS)))
        feed.saved(endedJob(2, cutoff.minus(1, ChronoUnit.DAYS)))
        feed.saved(endedJob(3, cutoff.plus(2, ChronoUnit.HOURS)))
        feed.saved(endedJob(4, cutoff.plus(3, ChronoUnit.DAYS)).copy(createdAt = "not a time"))

        feed.prune(cutoff)

        assertEquals(setOf("job_000000000001", "job_000000000003"), feed.all().map { it.id }.toSet())
    }
}
