package io.github.clacy44.creative.studio.activity

import io.github.clacy44.creative.studio.activity.model.ActivityItem
import io.github.clacy44.creative.studio.activity.model.ActivityPage
import io.github.clacy44.creative.studio.activity.model.JobOrigin
import io.github.clacy44.creative.studio.activity.store.ActivityMarkStore
import io.github.clacy44.creative.studio.activity.store.JobMark
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.api.requireJobId
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.job.JobRunner
import io.github.clacy44.creative.studio.job.RESTARTED_SENTENCE
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.job.model.isActive
import io.github.clacy44.creative.studio.job.store.JobStore
import java.io.IOException
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** How long a job that ended stays in the feed, in hours, counted from the moment it ended. */
const val ACTIVITY_WINDOW_HOURS = 12L

/** The most items the feed holds: every active job, and as many of the jobs that ended as the rest of the room allows. */
const val MAX_ACTIVITY_ITEMS = 20

/** How long the feed keeps a job it has read, in hours, counted from the moment the job was created. */
const val FEED_KEEP_HOURS = 48L

/** The most job ids one call that marks jobs may name. */
const val MAX_MARKED_JOBS = 20

/**
 * The studio's activity feed: what is running, what ended lately, and what the person has already seen, for every
 * campaign at once. The jobs come from [feed] (and, for one that is active, from [runner], which holds its live state and
 * events); the origin, seen and dismissed marks come from [marks]; [clock] tells what time it is.
 */
class Activity(
    private val feed: JobFeed,
    private val jobs: JobStore,
    private val runner: JobRunner,
    private val campaigns: CampaignStore,
    private val marks: ActivityMarkStore,
    private val clock: () -> Instant = Instant::now
) {

    /**
     * Every active job (newest created first) and then the jobs that ended within [ACTIVITY_WINDOW_HOURS] and were not
     * dismissed (newest ended first), cut so that the list holds [MAX_ACTIVITY_ITEMS] at most. An active job carries its
     * events after the number [since] holds for it (all of them when it holds none); an ended job carries none. A job
     * of a campaign that no longer exists is listed only while it is active.
     */
    suspend fun page(since: Map<String, Int>): ActivityPage = withContext(Dispatchers.IO) {
        val now = clock()
        feed.fillOnce { jobs.readable() }
        feed.prune(now.minus(FEED_KEEP_HOURS, ChronoUnit.HOURS))

        val current = feed.all().mapNotNull { held -> if (held.status.isActive) runner.find(held.id) else held }
        val marked = marks.read().jobs
        val windowStart = now.minus(ACTIVITY_WINDOW_HOURS, ChronoUnit.HOURS)
        val active = current.filter { it.status.isActive }.sortedWith(compareByDescending<Job> { createdOf(it) }.thenBy { it.id })
        val recent = current.filter { !it.status.isActive && endedOf(it) >= windowStart && marked[it.id]?.dismissedAt == null }

        val listed = buildList {
            addAll(active)
            addAll(recent)
        }
        val campaignOf = listed.map { it.campaignId }.distinct().associateWith { readCampaign(it) }

        val ended = recent
            .filter { campaignOf.getValue(it.campaignId) != null }
            .sortedWith(compareByDescending<Job> { endedOf(it) }.thenBy { it.id })
            .take((MAX_ACTIVITY_ITEMS - active.size).coerceAtLeast(0))

        val shown = buildList {
            addAll(active)
            addAll(ended)
        }

        ActivityPage(shown.map { itemOf(it, since, campaignOf[it.campaignId], marked[it.id]) })
    }

    /**
     * Keeps [origin] as the place the job [jobId] was started from, replacing any held; also for a job that has ended.
     * 404 for a job that does not exist, 400 for an origin that does not fit the job's campaign (see [originProblem]).
     */
    suspend fun setOrigin(jobId: String, origin: JobOrigin) {
        val job = withContext(Dispatchers.IO) { runner.find(jobId) } ?: throw notFound("There is no such job.")
        originProblem(origin, job.campaignId)?.let { throw badRequest(it) }

        marks.setOrigin(jobId, origin)
    }

    /**
     * Marks the jobs [jobIds] as seen at this moment: 1 to [MAX_MARKED_JOBS] ids, each a valid job id (400 otherwise). An id
     * that names no job is ignored; a job that is still active is accepted too, but its mark counts only once the job has
     * ended after it (see [isSeen]); a job already marked keeps the moment it was first marked.
     */
    suspend fun markSeen(jobIds: List<String>) {
        val ids = checkedIds(jobIds)

        marks.markSeen(withContext(Dispatchers.IO) { ids.filter { runner.find(it) != null } })
    }

    /**
     * Clears the jobs [jobIds] from the feed: 1 to [MAX_MARKED_JOBS] ids, each a valid job id (400 otherwise). An id that
     * names no job, and a job that is still active, is ignored.
     */
    suspend fun dismiss(jobIds: List<String>) {
        val ids = checkedIds(jobIds)

        marks.dismiss(withContext(Dispatchers.IO) { ids.filter { !runner.isActive(it) && runner.find(it) != null } })
    }

    private fun checkedIds(jobIds: List<String>): List<String> {
        if (jobIds.size !in 1..MAX_MARKED_JOBS)
            throw badRequest("The \"jobIds\" list must hold 1 to $MAX_MARKED_JOBS job ids.")

        return jobIds.map { requireJobId(it, "jobIds") }.distinct()
    }

    private fun itemOf(job: Job, since: Map<String, Int>, campaign: Campaign?, mark: JobMark?): ActivityItem {
        val events = if (job.status.isActive) job.events.filter { it.seq > (since[job.id] ?: 0) } else emptyList()

        return ActivityItem(
            job = job.copy(events = events),
            campaignName = campaign?.name,
            subject = subjectOf(job, campaign),
            origin = mark?.origin,
            seen = isSeen(job, mark)
        )
    }

    /** The name of the product a picture job is for; none for any other job, or when the product is not in the brief. */
    private fun subjectOf(job: Job, campaign: Campaign?): String? {
        if (job.kind != JobKind.GENERATE_HERO && job.kind != JobKind.SEPARATE)
            return null

        val productId = (job.request["productId"] as? JsonPrimitive)?.contentOrNull

        return campaign?.brief?.products?.firstOrNull { it.id == productId }?.name
    }

    /**
     * Whether the person saw how the job ended: never while it is active; always for a cancelled job and for one that a
     * restart cut short; otherwise only when the mark's moment is at or after the moment the job ended, so a mark made while
     * the job was still running does not count.
     */
    private fun isSeen(job: Job, mark: JobMark?): Boolean = when {
        job.status.isActive -> false
        job.status == JobStatus.CANCELLED || job.error == RESTARTED_SENTENCE -> true
        else -> instantOrNull(mark?.seenAt)?.let { it >= endedOf(job) } ?: false
    }

    /** The campaign, or null when it does not exist or its file cannot be read. */
    private fun readCampaign(campaignId: String): Campaign? = try {
        campaigns.read(campaignId)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: IOException) {
        null
    }

    private fun createdOf(job: Job): Instant = instantOrNull(job.createdAt) ?: Instant.MIN

    private fun endedOf(job: Job): Instant = instantOrNull(job.finishedAt ?: job.createdAt) ?: Instant.MIN
}
