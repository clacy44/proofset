package io.github.clacy44.creative.studio.job

import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobEvent
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.job.model.isActive
import io.github.clacy44.creative.studio.job.store.JobStore
import io.github.clacy44.creative.studio.mapStrings
import io.github.clacy44.creative.studio.serverLog
import io.github.clacy44.creative.studio.workspace.newId
import io.github.clacy44.creative.studio.workspace.nowIso
import io.ktor.http.HttpStatusCode
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject

/** The most jobs that may be queued or running at once; the next submission is refused with 429 busy. */
const val MAX_ACTIVE_JOBS = 8

/**
 * The job queue: at most [maxConcurrent] jobs run at once, the rest wait in the order they came; each job is a
 * suspend block given a [JobContext]. Events are numbered from 1, kept with the job (and so replayable after the job
 * ends and after a restart), and streamed to watchers. A job found running at start-up belongs to a studio that
 * stopped, and is marked failed.
 */
class JobRunner(
    private val store: JobStore,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    val maxConcurrent: Int = 2,
    /**
     * Applied to every message and error a job records: removes what must not leave the server (the folders of this
     * machine).
     */
    private val scrub: (String) -> String = { it }
) {

    /**
     * How long a watcher waits for news before it is sent a comment line to keep the connection open (15 s; shorter in
     * tests).
     */
    var keepAliveMs: Long = 15_000

    /**
     * How many streams are being sent at this moment; a stream whose client has gone is not counted once it has ended.
     */
    val watchers = AtomicInteger()

    private val live = ConcurrentHashMap<String, LiveJob>()

    /**
     * The jobs that ended and left [live] while their file still said queued or running, because the bucket refused the
     * save at the end. Reads of them are answered from here, and each read tries the save again; a job leaves the map
     * once its file is saved. A job in it is not active.
     */
    private val ended = ConcurrentHashMap<String, LiveJob>()
    private val admission = Any()
    private val permits = Semaphore(maxConcurrent)

    init {
        val reason = RESTARTED_SENTENCE
        val unreadable = store.unreadableCount()

        if (unreadable > 0)
            serverLog.warn("{} job files could not be read and were left as they are.", unreadable)

        store.readable().filter { it.status.isActive }.forEach { stale ->
            val events = stale.events + JobEvent(
                seq = stale.events.size + 1,
                at = nowIso(),
                type = "failed",
                stage = null,
                message = reason
            )

            store.put(
                stale.copy(
                    status = JobStatus.FAILED,
                    finishedAt = nowIso(),
                    error = reason,
                    events = events
                )
            )
        }
    }

    /**
     * Queues a job and returns it as stored (QUEUED, with its "queued" event); [body] starts when one of the slots is
     * free.
     */
    fun submit(kind: JobKind, campaignId: String, request: JsonObject, body: JobBody): Job {
        // The request is kept and served as it is read here, so it passes the same scrub as the events: whatever a
        // request quotes, no job holds a key or a folder of this machine.
        val job = LiveJob(
            id = newId("job"),
            kind = kind,
            campaignId = campaignId,
            request = request.mapStrings(scrub),
            createdAt = nowIso(),
            store = store,
            scrub = scrub
        )

        // Refused before anything is written: the ninth job of the queue leaves no file behind.
        synchronized(admission) {
            val active = live.values.count { it.snapshot(withEvents = false).status.isActive }

            if (active >= MAX_ACTIVE_JOBS)
                throw ApiException(
                    HttpStatusCode.TooManyRequests,
                    "busy",
                    "The studio already has $MAX_ACTIVE_JOBS jobs queued or running. Wait for one to finish, or cancel one."
                )

            live[job.id] = job
        }

        try {
            job.queued()
        } catch (e: Throwable) {
            // The file could not be written: the job never started and never will, so it must not keep one of the
            // places.
            live.remove(job.id)
            throw e
        }

        val queued = job.snapshot()
        val coroutine = scope.launch(start = CoroutineStart.LAZY) { run(job, body) }
        // A job cancelled before its block ever ran never reaches the code in run(); this settles it.
        coroutine.invokeOnCompletion { cause ->
            try {
                when (cause) {
                    null -> job.finish(JobStatus.SUCCEEDED)
                    is CancellationException -> job.finish(JobStatus.CANCELLED)
                    else -> job.finish(JobStatus.FAILED, error = clientMessage(cause))
                }
            } catch (e: Exception) {
                // Not a storage error (those are kept in the job): the job still ends, as failed, unless it had
                // already ended.
                serverLog.error("The end of job {} could not be recorded.", job.id, e)
                job.finish(JobStatus.FAILED, error = SERVER_PROBLEM_SENTENCE)
            } finally {
                retire(job)
            }
        }
        coroutine.start()
        job.coroutine = coroutine

        return queued
    }

    /**
     * The job with its events: the live one while it runs, one that ended unsaved, else the stored file; null when
     * there is none.
     */
    fun find(jobId: String): Job? {
        val job = live[jobId] ?: endedJob(jobId)

        return job?.snapshot() ?: store.get(jobId)
    }

    /**
     * Cancels a job that is queued or running and returns it once it has stopped (waiting up to two seconds for a block
     * that does not look at its cancellation). 404 for an unknown job, 409 job_finished for one that has ended.
     */
    suspend fun cancel(jobId: String): Job {
        val job = live[jobId] ?: ended[jobId]

        if (job == null) {
            store.get(jobId) ?: throw notFound("There is no job $jobId.")
            throw conflict("job_finished", "That job has already finished.")
        }

        if (!job.snapshot(withEvents = false).status.isActive)
            throw conflict("job_finished", "That job has already finished.")

        job.cancelRequested = true
        job.coroutine?.cancel()
        withTimeoutOrNull(2_000.milliseconds) { job.coroutine?.join() }

        return job.snapshot()
    }

    /**
     * Sends [out] the recorded events after [afterSeq], then the live ones as they happen, a [StreamItem.KeepAlive]
     * whenever [keepAliveMs] pass without news, and finally [StreamItem.End]. False when there is no such job. Returns
     * when the job has ended or [out] fails.
     */
    suspend fun watch(jobId: String, afterSeq: Int, out: suspend (StreamItem) -> Unit): Boolean {
        watchers.incrementAndGet()

        try {
            return watching(jobId, afterSeq, out)
        } finally {
            watchers.decrementAndGet()
        }
    }

    /**
     * True while the job [jobId] is queued or running. A job that is not live has finished, also one that ended unsaved
     * (a restart ends the ones that were running), so no file is read.
     */
    fun isActive(jobId: String): Boolean {
        val job = live[jobId] ?: return false

        return job.snapshot(withEvents = false).status.isActive
    }

    /**
     * The jobs of a campaign, newest first, as the files hold them except that a job held in memory (live, or ended
     * with its file not yet saved) is given as it is there. The jobs held are taken before the files are read, so a job
     * that ends and is saved in between is not read from an older file.
     */
    fun forCampaign(campaignId: String): List<Job> {
        val held = ended.toMap() + live

        return store.forCampaign(campaignId).map { held[it.id]?.snapshot() ?: it }
    }

    /** The jobs of a campaign that are queued or running, newest first. */
    fun active(campaignId: String): List<Job> = forCampaign(campaignId).filter { it.status.isActive }

    private suspend fun run(job: LiveJob, body: JobBody) {
        permits.withPermit {
            if (!job.begin())
                throw CancellationException("The job was cancelled before it started.")

            try {
                val result = body(JobContext(job))
                val status = if (job.cancelRequested) JobStatus.CANCELLED else JobStatus.SUCCEEDED
                job.finish(status, result)
            } catch (e: CancellationException) {
                job.finish(JobStatus.CANCELLED)
                throw e
            } catch (e: Exception) {
                job.finish(JobStatus.FAILED, error = clientMessage(e))
            }
        }
        retire(job)
    }

    /**
     * Takes a job out of [live]. One whose final save was refused is put in [ended] first, so that no read finds the
     * file it never replaced; so is one that is still active here (its end could not be recorded at all), which is then
     * read as it is in memory and not as its file says.
     */
    private fun retire(job: LiveJob) {
        if (job.heldInMemory())
            ended[job.id] = job

        live.remove(job.id)
    }

    /** The job of [jobId] in [ended]; a read of it starts a retry of its save (see [retrySave]). */
    private fun endedJob(jobId: String): LiveJob? {
        val job = ended[jobId] ?: return null
        retrySave(job)

        return job
    }

    /**
     * Starts a try at saving an ended job's file, unless one is running; the read that asked does not wait for it. The
     * job leaves [ended] when the file is saved.
     */
    private fun retrySave(job: LiveJob) {
        if (!job.retrying.compareAndSet(false, true))
            return

        scope.launch {
            try {
                if (job.saveEnded())
                    ended.remove(job.id, job)
            } finally {
                job.retrying.set(false)
            }
        }
    }

    private suspend fun watching(jobId: String, afterSeq: Int, out: suspend (StreamItem) -> Unit): Boolean {
        val job = live[jobId] ?: endedJob(jobId)

        if (job == null) {
            val stored = store.get(jobId) ?: return false
            stored.events.filter { it.seq > afterSeq }.forEach { out(StreamItem.Event(it)) }
            out(StreamItem.End(stored.status))

            return true
        }

        var sent = afterSeq

        while (true) {
            val (news, status, version) = job.read(sent)
            news.forEach {
                out(StreamItem.Event(it))
                sent = it.seq
            }

            if (!status.isActive) {
                out(StreamItem.End(status))
                return true
            }

            val changed = withTimeoutOrNull(keepAliveMs.milliseconds) { job.version.first { it != version } }

            if (changed == null)
                out(StreamItem.KeepAlive)
        }
    }
}
