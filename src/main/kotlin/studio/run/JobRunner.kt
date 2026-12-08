package io.github.clacy44.creative.studio.run

import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.storage.ObjectStoreException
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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job as CoroutineJob
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject

/**
 * A job failure whose message was written for the person reading it: it is shown as it is. Any other exception ends a
 * job with a plain sentence only, because its message may carry a file path or a name from the machine; its details go
 * to the server log.
 */
open class JobFailure(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

/** What a client is told of a job that ended with an error nobody wrote a message for. */
private const val SERVER_PROBLEM_SENTENCE = "The job could not finish because of a problem on the server. The details are in the server log."

/** What a client may be told of an exception that ended a job. */
private fun clientMessage(e: Throwable): String = when (e) {
    is ApiException, is JobFailure, is ImageGenerationException, is ObjectStoreException -> e.message?.lineSequence()?.first()?.takeIf { it.isNotBlank() } ?: "The job failed."
    else -> {
        serverLog.error("A job failed with an unexpected error.", e)
        SERVER_PROBLEM_SENTENCE
    }
}

/**
 * What a job's block works with: a sink for its events and the check for a cancellation (which also cancels the block's
 * coroutine).
 */
class JobContext internal constructor(private val live: LiveJob) {
    val jobId: String get() = live.id

    /**
     * Records one event (G.2: queued, started, stageStarted, creativeDone, ...) and sends it to everyone watching.
     * [message] is one plain sentence.
     */
    fun emit(type: String, message: String, stage: String? = null, data: JsonObject? = null) = live.emit(
        type,
        message,
        stage,
        data
    )

    /** True once someone asked for the job to be cancelled; a block with no suspension points checks this itself. */
    val isCancelled: Boolean get() = live.cancelRequested

    /** Throws [CancellationException] when the job was cancelled. */
    fun ensureActive() {
        if (live.cancelRequested) throw CancellationException("The job was cancelled.")
    }
}

/** The work of a job: reports through the context and returns the job's result object (or null). */
typealias JobBody = suspend (JobContext) -> JsonObject?

/**
 * One thing a watcher is sent: a recorded or live event, a keep-alive when nothing happened for a while, and the end.
 */
sealed interface StreamItem {
    data class Event(val event: JobEvent) : StreamItem
    data object KeepAlive : StreamItem
    data class End(val status: JobStatus) : StreamItem
}

private const val SAVE_EVERY_EVENTS = 20

/** The most jobs that may be queued or running at once; the next submission is refused with 429 busy. */
const val MAX_ACTIVE_JOBS = 8

/**
 * The state of a job that is queued or running, in memory; the file under jobs/ is rewritten at every status change and
 * every 20 events (F.1).
 */
class LiveJob internal constructor(
    val id: String,
    private val kind: JobKind,
    private val campaignId: String,
    private val request: JsonObject,
    private val createdAt: String,
    private val store: JobStore,
    private val scrub: (String) -> String = { it }
) {
    private val lock = Any()
    private val events = ArrayList<JobEvent>()
    private var status = JobStatus.QUEUED
    private var startedAt: String? = null
    private var finishedAt: String? = null
    private var result: JsonObject? = null
    private var error: String? = null

    /**
     * True from a save that was started until one has completed, so a refused save leaves it set and the job's file is
     * older than the job.
     */
    private var unsaved = false

    /** Set while one retry of the save of this ended job is running, so that reads start no second one. */
    internal val retrying = AtomicBoolean(false)

    /**
     * Bumped on every change, so a watcher can wait for "something new" without missing a change between reading and
     * waiting.
     */
    internal val version = MutableStateFlow(0)

    @Volatile var cancelRequested = false
        internal set

    internal var coroutine: CoroutineJob? = null

    fun snapshot(withEvents: Boolean = true): Job = synchronized(lock) { snapshotLocked(withEvents) }

    private fun snapshotLocked(withEvents: Boolean) = Job(
        id, kind, campaignId, status, request, createdAt, startedAt, finishedAt,
        if (withEvents) events.toList() else emptyList(), result, error
    )

    private fun addLocked(type: String, message: String, stage: String? = null, data: JsonObject? = null) {
        events += JobEvent(events.size + 1, nowIso(), type, stage, scrub(message), data?.mapStrings(scrub))
        version.value += 1
    }

    fun emit(type: String, message: String, stage: String?, data: JsonObject?) = synchronized(lock) {
        if (status.isActive) {
            addLocked(type, message, stage, data)
            if (events.size % SAVE_EVERY_EVENTS == 0) save()
        }
    }

    internal fun queued() = synchronized(lock) {
        addLocked("queued", "The job is waiting for its turn.")
        save(required = true)
    }

    /** QUEUED to RUNNING; false when the job was cancelled while it waited. */
    internal fun begin(): Boolean = synchronized(lock) {
        if (status != JobStatus.QUEUED || cancelRequested) return false
        status = JobStatus.RUNNING
        startedAt = nowIso()
        addLocked("started", "The job started.")
        save()
        true
    }

    /** Ends the job once; later calls change nothing. The final event and the status appear together. */
    internal fun finish(to: JobStatus, result: JsonObject? = null, error: String? = null): Boolean = synchronized(lock) {
        if (!status.isActive) return false
        // Scrubbed before anything is changed, so a scrub that throws leaves the job active and the caller can still
        // end it.
        val scrubbedResult = result?.mapStrings(scrub)
        val scrubbedError = error?.let(scrub)
        status = to
        finishedAt = nowIso()
        this.result = scrubbedResult
        this.error = scrubbedError
        when (to) {
            JobStatus.SUCCEEDED -> addLocked("finished", "The job finished.")
            JobStatus.CANCELLED -> addLocked("cancelled", "The job was cancelled.")
            else -> addLocked("failed", error ?: "The job failed.")
        }
        save()
        true
    }

    /**
     * Writes the job's file. A save made while the job runs (an event, a status change) that the bucket refuses is not
     * fatal to the job, which goes on in memory and is saved again at the next change; the first save, when the job is
     * queued, is: a job that cannot be recorded is not started.
     */
    private fun save(required: Boolean = false) {
        unsaved = true
        try {
            store.put(snapshotLocked(true))
            unsaved = false
        } catch (e: ObjectStoreException) {
            if (required) throw e
            logSaveFailure(e)
        }
    }

    private fun logSaveFailure(e: Exception) {
        serverLog.warn("The file of job {} could not be saved: {}", id, e.message)
    }

    /**
     * True when the job must stay readable from memory: it has not ended, or it has and its file does not yet say so.
     */
    internal fun heldInMemory(): Boolean = synchronized(lock) { status.isActive || unsaved }

    /**
     * Saves the file of an ended job, which no longer changes: the snapshot is taken under the lock and written outside
     * it, so that a slow store holds up no reader. True when the file now says what the job says; a failure is logged
     * and false, and the save is tried again at a later read.
     */
    internal fun saveEnded(): Boolean {
        val snapshot = synchronized(lock) {
            if (status.isActive) return false
            if (!unsaved) return true
            snapshotLocked(true)
        }
        try {
            store.put(snapshot)
        } catch (e: Exception) {
            logSaveFailure(e)
            return false
        }
        synchronized(lock) { unsaved = false }
        return true
    }

    internal fun read(after: Int): Triple<List<JobEvent>, JobStatus, Int> = synchronized(lock) {
        Triple(events.filter { it.seq > after }, status, version.value)
    }
}

/**
 * The job queue (A.3): at most [maxConcurrent] jobs run at once, the rest wait in the order they came; each job is a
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
        val reason = "The studio was restarted while this job was running."
        store.all().filter { it.status.isActive }.forEach { stale ->
            val events = stale.events + JobEvent(stale.events.size + 1, nowIso(), "failed", null, reason)
            store.put(stale.copy(status = JobStatus.FAILED, finishedAt = nowIso(), error = reason, events = events))
        }
    }

    /**
     * Queues a job and returns it as stored (QUEUED, with its "queued" event); [body] starts when one of the slots is
     * free.
     */
    fun submit(kind: JobKind, campaignId: String, request: JsonObject, body: JobBody): Job {
        // The request is kept and served as it is read here, so it passes the same scrub as the events: whatever a
        // request quotes, no job holds a key or a folder of this machine.
        val job = LiveJob(newId("job"), kind, campaignId, request.mapStrings(scrub), nowIso(), store, scrub)
        // Refused before anything is written: the ninth job of the queue leaves no file behind.
        synchronized(admission) {
            if (live.values.count { it.snapshot(withEvents = false).status.isActive } >= MAX_ACTIVE_JOBS) {
                throw ApiException(HttpStatusCode.TooManyRequests, "busy", "The studio already has $MAX_ACTIVE_JOBS jobs queued or running. Wait for one to finish, or cancel one.")
            }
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
        job.coroutine = scope.launch(start = CoroutineStart.LAZY) { run(job, body) }.also { coroutine ->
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
        }
        return queued
    }

    private suspend fun run(job: LiveJob, body: JobBody) {
        permits.withPermit {
            if (!job.begin()) throw CancellationException("The job was cancelled before it started.")
            try {
                val result = body(JobContext(job))
                if (job.cancelRequested) job.finish(JobStatus.CANCELLED, result) else job.finish(JobStatus.SUCCEEDED, result)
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
        if (job.heldInMemory()) ended[job.id] = job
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
        if (!job.retrying.compareAndSet(false, true)) return
        scope.launch {
            try {
                if (job.saveEnded()) ended.remove(job.id, job)
            } finally {
                job.retrying.set(false)
            }
        }
    }

    /**
     * The job with its events: the live one while it runs, one that ended unsaved, else the stored file; null when
     * there is none.
     */
    fun find(jobId: String): Job? = (live[jobId] ?: endedJob(jobId))?.snapshot() ?: store.get(jobId)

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
        if (!job.snapshot(withEvents = false).status.isActive) throw conflict(
            "job_finished",
            "That job has already finished."
        )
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
            news.forEach { out(StreamItem.Event(it)); sent = it.seq }
            if (!status.isActive) {
                out(StreamItem.End(status))
                return true
            }
            if (withTimeoutOrNull(keepAliveMs.milliseconds) { job.version.first { it != version } } == null) out(
                StreamItem.KeepAlive
            )
        }
    }

    /**
     * True while the job [jobId] is queued or running. A job that is not live has finished, also one that ended unsaved
     * (a restart ends the ones that were running), so no file is read.
     */
    fun isActive(jobId: String): Boolean = live[jobId]?.snapshot(withEvents = false)?.status?.isActive == true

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
}
