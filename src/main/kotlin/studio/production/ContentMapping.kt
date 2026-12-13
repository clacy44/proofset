package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.localize.LocalizedMessage
import io.github.clacy44.creative.pipeline.model.AdCopy
import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.product.ProductCut
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.store.AssetStore
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.ProductMedia

/**
 * The words of one creative from the campaign. The headline is the localized message of the brief (so the brief
 * stays the single source of the campaign message); the rest comes from copy[locale]. A blank string counts as no text.
 * The hero is left null: whoever builds the document sets it after choosing the hero shape for the format. The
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

/** The product alone, placed in the picture it was cut from, and the asset id of the backdrop it stands on. */
data class ProductOnBackdrop(val product: ProductCut, val backdropId: String)

/** [cutout] as the product alone, placed in the picture it was cut from; null when it has no cut-out facts. */
fun productCutOf(cutout: Asset): ProductCut? {
    val facts = cutout.cutout ?: return null

    return ProductCut(
        asset = cutout.id,
        canvasWidth = facts.canvasWidth,
        canvasHeight = facts.canvasHeight,
        x = facts.x,
        y = facts.y,
        width = cutout.file.width,
        height = cutout.file.height
    )
}

/**
 * The product alone and its backdrop for [media]: the cut-out placed in the picture it was cut from, and the backdrop's
 * asset id. Non-null only when both ids are set, both assets exist and the cut-out has facts (a campaign is split only
 * when it has both pictures).
 */
fun AssetStore.splitPictures(media: ProductMedia?): ProductOnBackdrop? {
    val cutout = media?.productAssetId?.let(::get) ?: return null
    val backdrop = media.backdropAssetId?.let(::get) ?: return null
    val product = productCutOf(cutout) ?: return null

    return ProductOnBackdrop(product, backdrop.id)
}

/** [AssetStore.splitPictures] for the product [productId] of [campaign]. */
fun AssetStore.splitPictures(campaign: Campaign, productId: String): ProductOnBackdrop? = splitPictures(campaign.media[productId])

/** [this] showing [split] as two pictures, the product alone over its backdrop, when there is one; otherwise [this]. */
fun CreativeContent.withSplit(split: ProductOnBackdrop?): CreativeContent =
    if (split == null) this else copy(product = split.product, backdrop = split.backdropId)
