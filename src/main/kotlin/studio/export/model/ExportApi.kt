package io.github.clacy44.creative.studio.export.model

import io.github.clacy44.creative.pipeline.check.CheckOutcome
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.studio.asset.model.Provenance
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Which creatives an export takes (G.2): the ones named, the ones approved at their current revision, or every one that
 * exists.
 */
@Serializable
enum class ExportSelection {
    @SerialName("keys") KEYS,
    @SerialName("approved") APPROVED,
    @SerialName("all") ALL,
}

/** POST /api/campaigns/{cid}/exports. [keys] belongs to the selection "keys" only; [format] is PNG when left out. */
@Serializable
data class ExportRequest(
    val selection: ExportSelection,
    val keys: List<String>? = null,
    val format: ExportFormat = ExportFormat.PNG
)

/** The 202 answer: the job to watch; its result holds the exportId. */
@Serializable
data class ExportStarted(val jobId: String)

/** manifest.json in the ZIP (G.4): the ExportRecord, with each item's review and its hero's provenance. */
@Serializable
data class ExportManifest(
    val id: String,
    val campaignId: String,
    val createdAt: String,
    val format: ExportFormat,
    val items: List<ManifestItem>,
    val zip: String,
    val skipped: List<ExportSkipped> = emptyList()
)

/**
 * One exported creative. [review] is "reviewed" when a review of exactly this revision is stored (then [reviewedAt] and
 * [outcomes] say what it found and [worst] is its worst status) or "not reviewed" (no review, or one of an older
 * revision; [worst] is NOT_CHECKED).
 */
@Serializable
data class ManifestItem(
    val key: String,
    val file: String,
    val revision: Long,
    val worst: Status,
    val approved: Boolean,
    val bytes: Long,
    val review: String,
    val reviewedAt: String? = null,
    val outcomes: List<CheckOutcome>? = null,
    val hero: ManifestHero? = null,
    /**
     * The seal of the brand kit the picture was drawn with, and the one the approval and the review were judged against
     * (BrandKitMeta.sealRevision, or revision when absent; never compare it with meta.revision).
     */
    val brandRevision: Long? = null,
    /**
     * Which kit that revision is of (the kit's instance), so that a kit made again under the same id is not mistaken
     * for the one before.
     */
    val brandInstance: String? = null
)

/**
 * The picture in the creative's hero layer: its asset and, from the asset's record, where it came from ([provenance] is
 * null when the asset no longer exists).
 */
@Serializable
data class ManifestHero(
    val assetId: String,
    val name: String? = null,
    val sha256: String? = null,
    val provenance: Provenance? = null
)
