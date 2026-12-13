package io.github.clacy44.creative.studio.job.store

import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.isActive
import io.github.clacy44.creative.studio.workspace.Workspace
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.SerializationException

/** jobs/<jobId>.json: a job, rewritten at every status change and every 20 events (F.1). */
class JobStore(private val ws: Workspace) {

    fun get(jobId: String): Job? = ws.readJson<Job>(ws.jobFile(jobId))

    fun put(job: Job) = ws.writeJsonAtomic(ws.jobFile(job.id), job)

    fun all(): List<Job> = jobFiles().mapNotNull { ws.readJson<Job>(it) }

    /**
     * Removes the finished jobs of a campaign that has been deleted, so a later campaign with the same id does not list
     * them as its own history.
     */
    fun removeFinished(campaignId: String): Int {
        val gone = forCampaign(campaignId).filter { !it.status.isActive }
        gone.forEach { ws.delete(ws.jobFile(it.id)) }

        return gone.size
    }

    /** The campaign's jobs, newest first. */
    fun forCampaign(campaignId: String): List<Job> = all()
        .filter { it.campaignId == campaignId }
        .sortedByDescending { it.createdAt }

    /**
     * The campaign's jobs, newest first, as [forCampaign] lists them, except that a file that cannot be read
     * (malformed, or not a job) is skipped and not thrown.
     */
    fun readableForCampaign(campaignId: String): List<Job> {
        val readable = jobFiles().mapNotNull { file ->
            try {
                ws.readJson<Job>(file)
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            } catch (_: IOException) {
                null
            }
        }

        return readable
            .filter { it.campaignId == campaignId }
            .sortedByDescending { it.createdAt }
    }

    /** The files of the jobs folder: every file whose name ends in ".json". */
    private fun jobFiles(): List<Path> {
        val folder = ws.resolve("jobs")

        if (!Files.isDirectory(folder))
            return emptyList()

        return Files.list(folder).use { files -> files.filter { it.fileName.toString().endsWith(".json") }.toList() }
    }
}
