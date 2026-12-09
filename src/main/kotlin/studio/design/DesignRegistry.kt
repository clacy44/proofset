package io.github.clacy44.creative.studio.design

import io.github.clacy44.creative.studio.job.JobRunner
import io.github.clacy44.creative.studio.job.model.isActive
import java.util.concurrent.ConcurrentHashMap

/**
 * The campaigns whose design a production is making now, shared by the production that makes it and the job that
 * writes layouts, so that the two are never asked for at the same time.
 */
class DesignRegistry(private val jobRunner: JobRunner) {
    /** The campaigns whose design a production is making now, by the id of that production's job. */
    private val designing = ConcurrentHashMap<String, String>()

    /**
     * True while a production that will ask the model for the design of [campaignId] is queued or running; an entry of
     * a job that ended or was cancelled before it started is ignored.
     */
    fun isDesigning(campaignId: String): Boolean = designing[campaignId]?.let { jobId ->
        jobRunner
            .find(jobId)
            ?.status
            ?.isActive
    } == true

    /** Marks [campaignId] as designing for the production whose job is [jobId]. */
    fun register(campaignId: String, jobId: String) {
        designing[campaignId] = jobId
    }

    /** Removes the mark of [campaignId] when it is still the one of the production whose job is [jobId]. */
    fun remove(campaignId: String, jobId: String) {
        designing.remove(campaignId, jobId)
    }
}
