package io.github.clacy44.creative.studio.model

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.FontRef
import io.github.clacy44.creative.pipeline.model.AdCopy
import io.github.clacy44.creative.pipeline.model.BrandColors
import io.github.clacy44.creative.pipeline.model.DEFAULT_PROMPT_TEMPLATE
import io.github.clacy44.creative.pipeline.model.InputProblem
import io.github.clacy44.creative.pipeline.model.Typography
import io.github.clacy44.creative.pipeline.render.LayerMetrics
import io.github.clacy44.creative.pipeline.template.LayoutFailure
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.brand.model.BrandKitMeta
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.CampaignStatus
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
    val updatedAt: String,
    val coverKey: String?,
    val counts: Counts
)

/** The pipeline's Brand without the file paths, which the server owns. */
@Serializable
data class BrandInput(
    val name: String,
    val textColor: String,
    val accentColor: String,
    val imageStyle: String,
    val promptTemplate: String = DEFAULT_PROMPT_TEMPLATE,
    val prohibitedWords: List<String> = emptyList(),
    val prohibitedWordsByLocale: Map<String, List<String>> = emptyMap(),
    val colors: BrandColors? = null,
    val typography: Typography? = null,
    val template: String = "diagonal",
    val formats: List<String> = emptyList(),
    val adCopy: Map<String, AdCopy> = emptyMap()
)

@Serializable
data class BrandView(
    val id: String,
    val brand: BrandInput,
    val meta: BrandKitMeta,
    val tokens: Map<String, String>, // token -> "#RRGGBB", after derivation (D.2)
    val display: FontRef,
    val text: FontRef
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

/**
 * What a Restore did for one slot: whether the layer is in the saved creative now, and when it is not, why (absent when
 * the campaign has no text for the slot).
 */
@Serializable
data class RestoreOutcome(
    val slot: String,
    val shown: Boolean,
    val kind: DropKind? = null
)

/**
 * [notShown] lists every slot missing from the creative; [restored] is present only on the answer to a rebuild that
 * restored slots.
 */
@Serializable
data class DocumentView(
    val key: String,
    val document: CreativeDocument,
    val metrics: Map<String, LayerMetrics>,
    val brandRevision: Long,
    val brandInstance: String = "",
    val notShown: List<NotShownSlot> = emptyList(),
    val restored: List<RestoreOutcome>? = null
)

/** What a brand-kit save would do to one campaign's reviews and approvals. */
@Serializable
data class BrandSaveImpact(
    val campaignId: String,
    val campaignName: String,
    val reviewed: Int,
    val approved: Int
)

/** The answer to "what would this save do": whether it takes approvals away, and from which campaigns. */
@Serializable
data class BrandSaveCheck(
    val resets: Boolean,
    val campaigns: List<BrandSaveImpact>
)

/** One page of the asset library; [nextCursor] is absent on the last page. */
@Serializable
data class AssetPage(
    val items: List<Asset>,
    val nextCursor: String? = null
)

/** The role an asset plays in a [Dependent]: the machine reading of its type. */
@Serializable
enum class UsageRole {
    @SerialName("hero") HERO,
    @SerialName("reference") REFERENCE,
    @SerialName("creative") CREATIVE,
    @SerialName("brandLogo") BRAND_LOGO,
    @SerialName("other") OTHER,
}

/**
 * Something that uses an asset; deleting the asset would break it. [type]: document, campaignHero, campaignReference,
 * brandLogo or brandReference; [label] is the sentence for it. The rest says in fields which campaign and product use
 * it, in what [role], and for a creative which size, language and key. A name is absent when the thing it names is gone
 * (a product left the brief, a custom size deleted).
 */
@Serializable
data class Dependent(
    val type: String,
    val label: String,
    val campaignId: String? = null,
    val key: String? = null,
    val brandId: String? = null,
    val role: UsageRole = UsageRole.OTHER,
    val campaignName: String? = null,
    val productId: String? = null,
    val productName: String? = null,
    val formatId: String? = null,
    val formatName: String? = null,
    val locale: String? = null,
    val brandName: String? = null
)

@Serializable
data class ProviderInfo(
    val id: String,
    val available: Boolean,
    val usesReference: Boolean,
    val model: String?,
    val isPlaceholder: Boolean,
    val note: String,
    /** The model that writes layouts, when this provider is available and can; absent otherwise. */
    val layoutModel: String? = null
)

/**
 * Where a template comes from: the standard designs that ship with the studio, or a layout a model or a person made.
 */
@Serializable
enum class TemplateSource {
    @SerialName("builtIn") BUILT_IN,
    @SerialName("made") MADE,
}

/**
 * One entry of the template catalog. For a made design [provider] and [model] say who wrote it (absent for an
 * imported file), [family] is the standard design whose wide and strip sizes it uses and [familyName] that design's
 * name; all four are absent for a standard design.
 */
@Serializable
data class TemplateInfo(
    val id: String,
    val name: String,
    val description: String,
    val categories: List<String>,
    val source: TemplateSource = TemplateSource.BUILT_IN,
    val provider: String? = null,
    val model: String? = null,
    val family: String? = null,
    val familyName: String? = null
)
