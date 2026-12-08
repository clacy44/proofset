package io.github.clacy44.creative.studio.asset.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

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
