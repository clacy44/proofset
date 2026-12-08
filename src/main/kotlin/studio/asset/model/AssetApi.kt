package io.github.clacy44.creative.studio.asset.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The "meta" form field of an upload. */
@Serializable
data class AssetUploadMeta(
    val brandId: String,
    val kind: AssetKind,
    val name: String? = null,
    val campaignId: String? = null,
    val productId: String? = null,
    val tags: List<String> = emptyList(),
    val description: String = ""
)

/** PATCH body: an absent field is left alone; for productId and campaignId an empty string clears the value. */
@Serializable
data class AssetPatch(
    val name: String? = null,
    val kind: AssetKind? = null,
    val tags: List<String>? = null,
    val description: String? = null,
    val productId: String? = null,
    val campaignId: String? = null
)

/**
 * What an accepted picture becomes for a product: its one photograph, the product alone (a cut-out), or the backdrop
 * behind the product.
 */
@Serializable
enum class AcceptRole {
    @SerialName("hero") HERO,
    @SerialName("product") PRODUCT,
    @SerialName("backdrop") BACKDROP,
}

/**
 * POST /api/assets/{id}/accept. Empty, or with a campaign only: the asset becomes active. [useAsHeroFor] X means
 * [useAs] hero with [forProduct] X; [useAs] and [forProduct] go together, and neither goes with [useAsHeroFor].
 */
@Serializable
data class AcceptAssetRequest(
    val campaignId: String? = null,
    val useAsHeroFor: String? = null,
    val useAs: AcceptRole? = null,
    val forProduct: String? = null
)

/** The answer of the separate route: the product alone and the backdrop it stood on. */
@Serializable
data class SeparatedProduct(
    val product: Asset,
    val backdrop: Asset
)
