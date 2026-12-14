package io.github.clacy44.creative.studio.picture.cutout

import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.studio.asset.image.InspectedImage
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.CutoutFacts
import io.github.clacy44.creative.studio.asset.routes.MAX_ASSET_NAME
import io.github.clacy44.creative.studio.asset.store.AssetDraft
import io.github.clacy44.creative.studio.campaign.model.Campaign

/** What a cut-out's name ends with. */
internal const val CUT_OUT_SUFFIX = " cut-out"

/** 409 already_separate: the product already has its two pictures. */
internal const val ALREADY_SEPARATE = "This product is already shown as a product and a backdrop."

/** 409 no_hero: the product has no photograph to take apart. */
internal const val NO_PHOTOGRAPH = "This product has no photograph to separate yet."

/** [name] with [CUT_OUT_SUFFIX], at most [MAX_ASSET_NAME] characters: the name gives way, never the suffix. */
internal fun namedAfter(name: String): String = name.take(MAX_ASSET_NAME - CUT_OUT_SUFFIX.length) + CUT_OUT_SUFFIX

/** The file name of [asset] without its extension. */
internal fun fileBase(asset: Asset): String = asset.file.name.substringBeforeLast('.', asset.file.name)

/** What a cut-out of the library picture [source] is called and filed under; [facts] says where it lies in its canvas. */
internal fun libraryCutoutDraft(source: Asset, facts: CutoutFacts): AssetDraft = AssetDraft(
    name = namedAfter(source.name),
    kind = AssetKind.CUTOUT,
    brandId = source.brandId,
    campaignId = source.campaignId,
    productId = source.productId,
    fileName = fileBase(source) + "-cutout.png",
    cutout = facts
)

/** What the cut-out of [hero] that becomes the picture of [product] is called and filed under. */
internal fun productCutoutDraft(campaign: Campaign, product: Product, hero: Asset, facts: CutoutFacts): AssetDraft = AssetDraft(
    name = "${product.name} alone".take(MAX_ASSET_NAME),
    kind = AssetKind.CUTOUT,
    brandId = campaign.brandId,
    campaignId = campaign.id,
    productId = product.id,
    fileName = fileBase(hero) + "-cutout.png",
    cutout = facts
)

/** What the backdrop that [hero] leaves behind, [plate], is called and filed under for [product]. */
internal fun plateDraft(campaign: Campaign, product: Product, hero: Asset, plate: InspectedImage): AssetDraft = AssetDraft(
    name = "${product.name} backdrop (from ${hero.name})".take(MAX_ASSET_NAME),
    kind = AssetKind.BACKGROUND,
    brandId = campaign.brandId,
    campaignId = campaign.id,
    productId = product.id,
    fileName = fileBase(hero) + "-backdrop." + plate.extension
)
