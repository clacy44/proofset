package io.github.clacy44.creative.studio.activity.model

import io.github.clacy44.creative.studio.job.model.Job
import kotlinx.serialization.Serializable

/**
 * One job of the feed with what the studio knows around it: the name of its [campaignName] (absent when the campaign no
 * longer exists), the [subject] of a picture job (the name of its product), where it was started from ([origin]) and
 * whether the person has seen how it ended ([seen], never true for a job that is still active).
 */
@Serializable
data class ActivityItem(
    val job: Job,
    val campaignName: String? = null,
    val subject: String? = null,
    val origin: JobOrigin? = null,
    val seen: Boolean
)

/** The answer of the activity feed: the studio's active jobs, then the ones that ended lately. */
@Serializable
data class ActivityPage(val items: List<ActivityItem>)

/** The body of the calls that mark jobs seen or dismissed: the ids of 1 to 20 jobs. */
@Serializable
data class JobIdsRequest(val jobIds: List<String>)
