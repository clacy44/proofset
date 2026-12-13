package io.github.clacy44.creative.studio.activity

import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.isActive
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The studio's jobs as short summaries (a job without its events), kept in memory so that the activity feed never reads
 * the jobs folder on a request: the job store tells it about every save and every removal, and the folder is read once, at
 * the first use.
 */
class JobFeed {
    private val summaries = ConcurrentHashMap<String, Job>()
    private val removedBeforeFill: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val fill = Mutex()

    @Volatile
    private var filled = false

    /**
     * Keeps [job] as it was just saved. It only puts into a map: the job store calls it while the job's own lock is held,
     * so it must not wait for anything or throw.
     */
    fun saved(job: Job) {
        summaries[job.id] = job.copy(events = emptyList())
    }

    /** Forgets the job [id], whose file was removed; also when the first read of the folder has not finished yet. */
    fun removed(id: String) {
        if (!filled)
            removedBeforeFill += id

        summaries.remove(id)
    }

    /**
     * Reads the jobs folder through [read], once for the whole life of the feed (a call made while another is reading
     * waits for it), and keeps what it found. A job saved before the read finished stays as it was saved, because the
     * read may hold an older copy of its file; a read that fails is tried again by the next call.
     */
    suspend fun fillOnce(read: () -> List<Job>) {
        if (filled)
            return

        withContext(Dispatchers.IO) {
            fill.withLock {
                if (!filled) {
                    read()
                        .filter { it.id !in removedBeforeFill }
                        .forEach { summaries.putIfAbsent(it.id, it.copy(events = emptyList())) }
                    removedBeforeFill.forEach { summaries.remove(it) }
                    filled = true
                    removedBeforeFill.clear()
                }
            }
        }
    }

    /** Every job held, in no particular order. */
    fun all(): List<Job> = summaries.values.toList()

    /** Forgets the jobs that have ended and were created before [before]; a job that is still active is never dropped. */
    fun prune(before: Instant) {
        summaries.values.removeIf { !it.status.isActive && (instantOrNull(it.createdAt) ?: Instant.MIN).isBefore(before) }
    }
}
