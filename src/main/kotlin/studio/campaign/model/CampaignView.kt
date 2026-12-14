package io.github.clacy44.creative.studio.campaign.model

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.model.InputProblem
import io.github.clacy44.creative.pipeline.template.layout.LayoutFailure
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The progress of a campaign's matrix of creatives (products x formats x locales). [reviewed] is how many built
 * creatives have a review that counts now, whatever its worst status, so "never reviewed" (0) is told apart from
 * "reviewed, nothing to fix" (blocking 0).
 */
@Serializable
data class Counts(
    val expected: Int,
    val documents: Int,
    val failed: Int,
    val blocking: Int,
    val warnings: Int,
    val approved: Int,
    val reviewed: Int = 0
)

/**
 * What a product's chosen hero picture is: nothing, a real photo, a generated picture, or a stand-in made by the
 * placeholder provider.
 */
@Serializable
enum class HeroState {
    @SerialName("none") NONE,
    @SerialName("photo") PHOTO,
    @SerialName("generated") GENERATED,
    @SerialName("standIn") STAND_IN,
}

/**
 * A campaign and what is known about it: [briefIssues] are the [briefProblems] again with a field and a kind each (same
 * order and sentences); [heroes] says, for each product id of the brief, what its chosen hero picture is.
 */
@Serializable
data class CampaignView(
    val campaign: Campaign,
    val status: CampaignStatus,
    val locales: List<String>,
    val briefProblems: List<String>,
    val counts: Counts,
    val briefIssues: List<InputProblem> = emptyList(),
    val heroes: Map<String, HeroState> = emptyMap()
)

@Serializable
data class CampaignSummary(
    val id: String,
    val name: String,
    val brandId: String,
    val brandName: String,
    val status: CampaignStatus,
    val archived: Boolean,
    val seeded: Boolean,
    /**
     * The moment of the campaign's latest activity: the latest of the campaign record's own time (moved by the brief,
     * the product pictures, the design and the archive flag), the newest review or approval of its creatives, and its
     * newest export.
     */
    val updatedAt: String,
    val coverKey: String?,
    val counts: Counts
)

@Serializable
data class MatrixCell(
    val key: String,
    val productId: String,
    val formatId: String,
    val locale: String,
    val exists: Boolean,
    val revision: Long? = null,
    val worst: Status? = null,
    val approved: Boolean = false,
    val approvalStale: Boolean = false,
    val failure: LayoutFailure? = null
)

/**
 * A slot the creative does not show, and why: deleted by the person, or left out by the layout ([kind]). [reason] is
 * the layout's sentence; a deleted slot has none.
 */
@Serializable
data class NotShownSlot(
    val slot: String,
    val kind: DropKind,
    val reason: String? = null
)
