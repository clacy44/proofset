package io.github.clacy44.creative.studio.activity.store

import io.github.clacy44.creative.studio.activity.instantOrNull
import io.github.clacy44.creative.studio.activity.model.JobOrigin
import io.github.clacy44.creative.studio.serverLog
import io.github.clacy44.creative.studio.workspace.Workspace
import java.io.IOException
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

/** How long a mark is kept, counted from the moment it was first made, in hours. */
const val MARKS_KEPT_HOURS = 168L

/**
 * What the studio holds about one job beyond the job itself: the moment [at] the mark was first made, where the job was
 * started from ([origin]), and when the person saw how it ended ([seenAt]) or cleared it from the feed ([dismissedAt]).
 */
@Serializable
data class JobMark(
    val at: String,
    val origin: JobOrigin? = null,
    val seenAt: String? = null,
    val dismissedAt: String? = null
)

/** The content of activity/marks.json: the marks by job id. */
@Serializable
data class ActivityMarks(val jobs: Map<String, JobMark> = emptyMap())

/**
 * activity/marks.json: the origin, the seen moment and the dismissed moment of jobs. It is kept apart from the jobs
 * folder, whose every file is read as a job. A change reads the file, edits it and writes it back under one lock, so
 * calls made at the same moment all land; every write drops the marks older than [MARKS_KEPT_HOURS]. A file that cannot
 * be read is treated as empty (and logged once), so the feed never fails for a damaged marks file. [clock] gives the time
 * of a change.
 */
class ActivityMarkStore(
    private val ws: Workspace,
    private val clock: () -> Instant = Instant::now
) {

    private val marksFile = ws.resolve("activity", "marks.json")
    private val mutex = Mutex()
    private val warned = AtomicBoolean(false)

    /** The marks as they are now. */
    suspend fun read(): ActivityMarks = withContext(Dispatchers.IO) { mutex.withLock { load() } }

    /** Keeps [origin] as the origin of the job [jobId], replacing any origin held. */
    suspend fun setOrigin(jobId: String, origin: JobOrigin) = change { marks, at ->
        marks[jobId] = (marks[jobId] ?: JobMark(at)).copy(origin = origin)
    }

    /** Marks the jobs [jobIds] as seen; a job already seen keeps the moment it was first seen. */
    suspend fun markSeen(jobIds: List<String>) = change { marks, at ->
        jobIds.forEach { id ->
            val held = marks[id] ?: JobMark(at)
            marks[id] = held.copy(seenAt = held.seenAt ?: at)
        }
    }

    /** Marks the jobs [jobIds] as cleared from the feed; a job already cleared keeps the moment it was first cleared. */
    suspend fun dismiss(jobIds: List<String>) = change { marks, at ->
        jobIds.forEach { id ->
            val held = marks[id] ?: JobMark(at)
            marks[id] = held.copy(dismissedAt = held.dismissedAt ?: at)
        }
    }

    private suspend fun change(edit: (MutableMap<String, JobMark>, at: String) -> Unit) {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val now = clock()
                val marks = load().jobs.toMutableMap()
                edit(marks, now.toString())
                val oldest = now.minus(MARKS_KEPT_HOURS, ChronoUnit.HOURS)
                marks.values.removeAll { isOlder(it, oldest) }
                ws.writeJsonAtomic(marksFile, ActivityMarks(marks))
            }
        }
    }

    private fun isOlder(mark: JobMark, oldest: Instant): Boolean {
        val made = instantOrNull(mark.at) ?: return true

        return made.isBefore(oldest)
    }

    private fun load(): ActivityMarks = try {
        ws.readJson<ActivityMarks>(marksFile) ?: ActivityMarks()
    } catch (e: SerializationException) {
        unreadable(e)
    } catch (e: IllegalArgumentException) {
        unreadable(e)
    } catch (e: IOException) {
        unreadable(e)
    }

    private fun unreadable(e: Exception): ActivityMarks {
        if (warned.compareAndSet(false, true))
            serverLog.warn("The activity marks file could not be read and is treated as empty ({}).", e.javaClass.simpleName)

        return ActivityMarks()
    }
}
