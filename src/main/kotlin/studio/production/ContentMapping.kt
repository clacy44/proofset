package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.localize.LocalizedMessage
import io.github.clacy44.creative.pipeline.model.AdCopy
import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.product.ProductCut
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.asset.store.AssetStore
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.ProductMedia

/**
 * F.3: the words of one creative from the campaign. The headline is the localized message of the brief (so the brief
 * stays the single source of the campaign message); the rest comes from copy[locale]. A blank string counts as no text.
 * The hero is left null: whoever builds the document sets it after choosing the hero shape for the format (C.9). The
 * button text and the legal line the campaign leaves out (or leaves blank) for a locale are the brand's own for that
 * same locale ([brandCopy], matched exactly as the pipeline does), when it has one: that is the brand's default,
 * applied when a creative is built and never written into the campaign. Nothing else falls back to the brand.
 *
 * Wrap it as the layout engine's ContentSource with: ContentSource { product, locale, message -> campaignContent(c,
 * product, locale, message) }.
 */
fun campaignContent(
    campaign: Campaign,
    product: Product,
    locale: String,
    message: LocalizedMessage,
    brandCopy: Map<String, AdCopy> = emptyMap()
): CreativeContent {
    val words = campaign.copy[locale]
    val brandWords = brandCopy[locale]
    fun text(value: String?) = value?.takeIf { it.isNotBlank() }
    return CreativeContent(
        productId = product.id,
        locale = locale,
        headline = message.text,
        eyebrow = text(words?.eyebrow),
        subheadline = text(words?.subheadline),
        cta = text(words?.cta) ?: text(brandWords?.cta),
        legal = text(words?.legal) ?: text(brandWords?.legal),
        badge = words?.badge?.filter { it.isNotBlank() } ?: emptyList(),
        legalRequired = words?.legalRequired ?: false,
        hero = null
    )
}

/**
 * The product alone and its backdrop for [media]: the cut-out placed in the picture it was cut from, and the backdrop's
 * asset id. Non-null only when both ids are set, both assets exist and the cut-out has facts (a campaign is split only
 * when it has both pictures).
 */
fun AssetStore.splitPictures(media: ProductMedia?): Pair<ProductCut, String>? {
    val cutout = media?.productAssetId?.let(::get) ?: return null
    val backdrop = media.backdropAssetId?.let(::get) ?: return null
    val facts = cutout.cutout ?: return null
    return ProductCut(cutout.id, facts.canvasWidth, facts.canvasHeight, facts.x, facts.y, cutout.file.width, cutout.file.height) to backdrop.id
}

/** [AssetStore.splitPictures] for the product [productId] of [campaign]. */
fun StudioApp.splitPictures(campaign: Campaign, productId: String): Pair<ProductCut, String>? = assets.splitPictures(
    campaign.media[productId]
)

/** [this] showing [split] as two pictures, the product alone over its backdrop, when there is one; otherwise [this]. */
fun CreativeContent.withSplit(split: Pair<ProductCut, String>?): CreativeContent =
    if (split == null) this else copy(product = split.first, backdrop = split.second)
