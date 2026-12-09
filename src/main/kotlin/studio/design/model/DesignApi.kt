package io.github.clacy44.creative.studio.design.model

import io.github.clacy44.creative.studio.campaign.model.DesignMode
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Where a design comes from: one of the standard designs that ship, one a model made, one a person imported, or one
 * that is not there.
 */
@Serializable
enum class DesignSource {
    @SerialName("standard") STANDARD,
    @SerialName("model") MODEL,
    @SerialName("file") FILE,
    @SerialName("missing") MISSING,
}

/**
 * What the design stage of a production came to: a design was made and adopted, the campaign's own was kept, or the
 * studio fell back to a standard one.
 */
@Serializable
enum class DesignOutcome {
    @SerialName("made") MADE,
    @SerialName("kept") KEPT,
    @SerialName("fallback") FALLBACK,
}

/**
 * Why no design was made: the writer is not set up, the legal line is required, the folder is full, the brief holds the
 * key, no answer passed, no answer passed in time, no call worked, or the campaign changed.
 */
@Serializable
enum class FallbackReason {
    @SerialName("unavailable") UNAVAILABLE,
    @SerialName("legalRequired") LEGAL_REQUIRED,
    @SerialName("limit") LIMIT,
    @SerialName("keyInBrief") KEY_IN_BRIEF,
    @SerialName("nonePassed") NONE_PASSED,
    @SerialName("callsFailed") CALLS_FAILED,
    @SerialName("timeLimit") TIME_LIMIT,
    @SerialName("changed") CHANGED,
}

/** What the next production of a campaign would do about its design. */
@Serializable
enum class NextDesign {
    @SerialName("design") DESIGN,
    @SerialName("fallback") FALLBACK,
    @SerialName("keep") KEEP,
    @SerialName("standard") STANDARD,
}

/**
 * One design as the API describes it. [family] is the standard design whose wide and strip sizes a made design uses
 * ([familyName] is its name); both are absent for a standard design. [problem] is present for a design that cannot be
 * used (a file that cannot be read, or none at all).
 */
@Serializable
data class DesignInfo(
    val templateId: String,
    val source: DesignSource,
    val name: String,
    val idea: String,
    val status: LayoutStatus? = null,
    val provider: String? = null,
    val model: String? = null,
    val createdAt: String? = null,
    val jobId: String? = null,
    val direction: String? = null,
    val family: String? = null,
    val familyName: String? = null,
    val problem: String? = null
)

/**
 * What the design stage of one production did, kept in the production's result for a campaign the model designs.
 * [candidates] are the ids of the designs this production's stage saved, by candidate number. [index] is the chosen
 * candidate's number; [reason] and [message] are present for a fallback only.
 */
@Serializable
data class ProductionDesign(
    val outcome: DesignOutcome,
    val templateId: String,
    val name: String,
    val source: DesignSource,
    val candidates: List<String> = emptyList(),
    val index: Int? = null,
    val reason: FallbackReason? = null,
    val message: String? = null
)

/** The newest production that finished with a design block in its result. */
@Serializable
data class LastProductionDesign(
    val jobId: String,
    val finishedAt: String? = null,
    val design: ProductionDesign
)

/**
 * GET /api/campaigns/{cid}/design: who designs the campaign, whether the model could be asked now, what the next
 * production would do, and what the last one did.
 */
@Serializable
data class CampaignDesignView(
    val campaignId: String,
    val mode: DesignMode,
    val direction: String? = null,
    val writerAvailable: Boolean,
    val writerModel: String? = null,
    val unavailableNote: String? = null,
    val legalRequired: Boolean,
    val next: NextDesign,
    val nextReason: FallbackReason? = null,
    val current: DesignInfo,
    val lastProduction: LastProductionDesign? = null
)
