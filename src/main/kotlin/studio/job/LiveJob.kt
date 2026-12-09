package io.github.clacy44.creative.studio.job

import io.github.clacy44.creative.pipeline.storage.ObjectStoreException
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobEvent
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.job.model.isActive
import io.github.clacy44.creative.studio.job.store.JobStore
import io.github.clacy44.creative.studio.mapStrings
import io.github.clacy44.creative.studio.serverLog
import io.github.clacy44.creative.studio.workspace.nowIso
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Job as CoroutineJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.JsonObject

private const val SAVE_EVERY_EVENTS = 20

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

    fun emit(type: String, message: String, stage: String?, data: JsonObject?) = synchronized(lock) {
        if (status.isActive) {
            addLocked(type, message, stage, data)

            if (events.size % SAVE_EVERY_EVENTS == 0)
                save()
        }
    }

    internal fun queued() = synchronized(lock) {
        addLocked("queued", "The job is waiting for its turn.")
        save(required = true)
    }

    /** QUEUED to RUNNING; false when the job was cancelled while it waited. */
    internal fun begin(): Boolean = synchronized(lock) {
        if (status != JobStatus.QUEUED || cancelRequested)
            return false

        status = JobStatus.RUNNING
        startedAt = nowIso()
        addLocked("started", "The job started.")
        save()

        true
    }

    /** Ends the job once; later calls change nothing. The final event and the status appear together. */
    internal fun finish(
        to: JobStatus,
        result: JsonObject? = null,
        error: String? = null
    ): Boolean = synchronized(lock) {
        if (!status.isActive)
            return false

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
            if (status.isActive)
                return false

            if (!unsaved)
                return true

            snapshotLocked(withEvents = true)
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

    /** The events a reader has not seen yet, with the job's [status] and [version] at the time of the read. */
    internal data class JobUpdate(
        val events: List<JobEvent>,
        val status: JobStatus,
        val version: Int
    )

    internal fun read(after: Int): JobUpdate = synchronized(lock) {
        JobUpdate(events.filter { it.seq > after }, status, version.value)
    }

    private fun snapshotLocked(withEvents: Boolean) = Job(
        id = id,
        kind = kind,
        campaignId = campaignId,
        status = status,
        request = request,
        createdAt = createdAt,
        startedAt = startedAt,
        finishedAt = finishedAt,
        events = if (withEvents) events.toList() else emptyList(),
        result = result,
        error = error
    )

    private fun addLocked(type: String, message: String, stage: String? = null, data: JsonObject? = null) {
        events += JobEvent(
            seq = events.size + 1,
            at = nowIso(),
            type = type,
            stage = stage,
            message = scrub(message),
            data = data?.mapStrings(scrub)
        )
        version.value += 1
    }

    /**
     * Writes the job's file. A save made while the job runs (an event, a status change) that the bucket refuses is not
     * fatal to the job, which goes on in memory and is saved again at the next change; the first save, when the job is
     * queued, is: a job that cannot be recorded is not started.
     */
    private fun save(required: Boolean = false) {
        unsaved = true

        try {
            store.put(snapshotLocked(withEvents = true))
            unsaved = false
        } catch (e: ObjectStoreException) {
            if (required)
                throw e

            logSaveFailure(e)
        }
    }

    private fun logSaveFailure(e: Exception) {
        serverLog.warn("The file of job {} could not be saved: {}", id, e.message)
    }
}
