package io.github.clacy44.creative.studio.job.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class Job(
    val id: String, // "job_" + 12
    val kind: JobKind,
    val campaignId: String,
    val status: JobStatus,
    val request: JsonObject,
    val createdAt: String,
    val startedAt: String? = null,
    val finishedAt: String? = null,
    val events: List<JobEvent> = emptyList(),
    // GENERATE_HERO {"assetIds"}; PRODUCE {"runId","built","failed"}; EXPORT {"exportId"}; DELIVER {"delivered","held"};
    // SEPARATE {"productAssetId","backdropAssetId","cutBy","backdrop","backdropBy"?,"reused"?}
    val result: JsonObject? = null,
    val error: String? = null
)

@Serializable
enum class JobKind {
    @SerialName("generateHero") GENERATE_HERO,
    @SerialName("produce") PRODUCE,
    @SerialName("export") EXPORT,
    @SerialName("designLayout") DESIGN_LAYOUT,
    @SerialName("deliver") DELIVER,
    @SerialName("separate") SEPARATE,
}

@Serializable
enum class JobStatus {
    @SerialName("queued") QUEUED,
    @SerialName("running") RUNNING,
    @SerialName("succeeded") SUCCEEDED,
    @SerialName("failed") FAILED,
    @SerialName("cancelled") CANCELLED,
}

/** True while the job can still change: it is waiting to start or running. */
val JobStatus.isActive: Boolean get() = this == JobStatus.QUEUED || this == JobStatus.RUNNING

@Serializable
data class JobEvent(
    val seq: Int,
    val at: String,
    val type: String,
    val stage: String? = null,
    val message: String,
    val data: JsonObject? = null
)
