package io.github.clacy44.creative.studio.campaign.model

import kotlinx.serialization.Serializable

/** POST /api/campaigns: everything a new campaign starts with. */
@Serializable
data class CreateCampaignRequest(
    val id: String,
    val name: String,
    val brandId: String,
    val brief: BriefFields,
    val objective: String = "",
    val templateId: String? = null,
    val formatIds: List<String>? = null,
    val copy: Map<String, CampaignCopy> = emptyMap(),
    val media: Map<String, ProductMedia> = emptyMap(),
    val designMode: DesignMode? = null, // null means STANDARD
    val designDirection: String? = null
)

/** PUT /api/campaigns/{id}: the revision the editor started from, and the campaign it now holds. */
@Serializable
data class UpdateCampaignRequest(
    val baseRevision: Long,
    val campaign: Campaign
)

/** POST /api/campaigns/{id}/duplicate: the id and the name of the copy. */
@Serializable
data class DuplicateCampaignRequest(
    val id: String,
    val name: String
)
