package io.github.clacy44.creative.studio.campaign.model

import io.github.clacy44.creative.pipeline.model.Market
import io.github.clacy44.creative.pipeline.model.Product
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One campaign (F.2). The brief's campaignId is [id]; everything else about it lives beside it in campaign.json. */
@Serializable
data class Campaign(
    val id: String, // = the brief's campaignId: [a-z0-9]+(-[a-z0-9]+)*, at most 64
    val name: String,
    val brandId: String,
    val revision: Long = 0,
    val archived: Boolean = false,
    val seeded: Boolean = false, // demonstration content; the UI labels it
    val brief: BriefFields,
    val objective: String = "",
    val templateId: String = "diagonal",
    val formatIds: List<String>, // the deliverables; default: presets with inDefaultSet
    val copy: Map<String, CampaignCopy> = emptyMap(), // locale -> copy beyond the message
    val media: Map<String, ProductMedia> = emptyMap(), // productId -> chosen images
    val createdAt: String,
    val updatedAt: String,
    val designMode: DesignMode = DesignMode.STANDARD, // a file or a body without it reads as STANDARD
    // what the person wants of a design: trimmed, 1 to 200 characters, one line, no key
    val designDirection: String? = null
)

/**
 * Who designs the creatives of a campaign: the model ([AI]) or one of the standard designs ([STANDARD], which is what a
 * campaign without the field has).
 */
@Serializable
enum class DesignMode {
    @SerialName("ai") AI,
    @SerialName("standard") STANDARD,
}

/** The pipeline Brief without campaignId; may be incomplete while the campaign is a draft. */
@Serializable
data class BriefFields(
    val market: Market,
    val audience: String,
    val message: String,
    val translations: Map<String, String> = emptyMap(),
    val products: List<Product> = emptyList()
)

@Serializable
data class CampaignCopy(
    val eyebrow: String? = null,
    val subheadline: String? = null,
    val cta: String? = null,
    val legal: String? = null,
    val badge: List<String> = emptyList(),
    val legalRequired: Boolean = false,
    /**
     * The fields of this language that a model wrote and no person has confirmed or edited since, by the names the
     * translator gives them ("headline", "eyebrow", "subheadline", "cta", "legal", "badge"). The review reports each
     * such field as machine-translated. A file without it reads as none.
     */
    val machineTranslated: List<String> = emptyList()
)

@Serializable
data class ProductMedia(
    val heroAssetId: String? = null,
    val referenceAssetId: String? = null,
    val productAssetId: String? = null,
    val backdropAssetId: String? = null
)

/**
 * Computed, never stored: ARCHIVED if archived; DRAFT if validateBrief finds problems; READY if there are no documents;
 * APPROVED if every expected key has an approval at its current revision; otherwise IN_PRODUCTION.
 */
@Serializable
enum class CampaignStatus {
    @SerialName("draft") DRAFT,
    @SerialName("ready") READY,
    @SerialName("inProduction") IN_PRODUCTION,
    @SerialName("approved") APPROVED,
    @SerialName("archived") ARCHIVED,
}
