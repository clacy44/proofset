package io.github.clacy44.creative.studio.asset.store

import io.github.clacy44.creative.pipeline.model.InvalidInputException
import io.github.clacy44.creative.studio.asset.model.Dependent
import io.github.clacy44.creative.studio.asset.model.UsageRole
import io.github.clacy44.creative.studio.brand.store.BrandStore
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.catalog.store.FormatStore
import io.github.clacy44.creative.studio.document.store.DocumentStore

/**
 * What uses an asset (G.2 usage, and the guard on delete): campaign heroes, product cut-outs, backdrops and reference
 * photos, documents that draw it and brand kits that hold it as a logo or a reference. An asset with any dependent is
 * never deleted. Every dependent says in fields which campaign and product use the asset, in what role, and for a
 * creative which size and language, so a page never has to read the label.
 */
class AssetUsage(
    private val campaigns: CampaignStore,
    private val brands: BrandStore,
    private val documents: DocumentStore,
    private val formats: FormatStore
) {
    fun dependents(assetId: String): List<Dependent> = buildList {
        // Read once: a size's name is looked up for every creative. A formats file that cannot be read leaves the
        // presets, so a guard on delete still answers.
        val allFormats = try {
            formats.all()
        } catch (_: InvalidInputException) {
            formats.presets()
        }
        val formatNames = allFormats.associate { it.id to it.name }

        for (campaign in campaigns.all()) {
            for ((productId, media) in campaign.media) {
                val productName = productNameOf(campaign, productId)
                val product = productName ?: productId

                if (media.heroAssetId == assetId) {
                    add(
                        Dependent(
                            type = "campaignHero",
                            label = "Hero picture of $product in the campaign \"${campaign.name}\"",
                            campaignId = campaign.id,
                            role = UsageRole.HERO,
                            campaignName = campaign.name,
                            productId = productId,
                            productName = productName
                        )
                    )
                }

                if (media.productAssetId == assetId) {
                    add(
                        Dependent(
                            type = "campaignProduct",
                            label = "Product cut-out of $product in the campaign \"${campaign.name}\"",
                            campaignId = campaign.id,
                            role = UsageRole.OTHER,
                            campaignName = campaign.name,
                            productId = productId,
                            productName = productName
                        )
                    )
                }

                if (media.backdropAssetId == assetId) {
                    add(
                        Dependent(
                            type = "campaignBackdrop",
                            label = "Backdrop of $product in the campaign \"${campaign.name}\"",
                            campaignId = campaign.id,
                            role = UsageRole.OTHER,
                            campaignName = campaign.name,
                            productId = productId,
                            productName = productName
                        )
                    )
                }

                if (media.referenceAssetId == assetId) {
                    add(
                        Dependent(
                            type = "campaignReference",
                            label = "Reference photo of $product in the campaign \"${campaign.name}\"",
                            campaignId = campaign.id,
                            role = UsageRole.REFERENCE,
                            campaignName = campaign.name,
                            productId = productId,
                            productName = productName
                        )
                    )
                }
            }

            for (key in documents.keys(campaign.id)) {
                if (assetId in documents.assetRefs(campaign.id, key)) {
                    add(
                        Dependent(
                            type = "document",
                            label = "Creative $key in the campaign \"${campaign.name}\"",
                            campaignId = campaign.id,
                            key = key.toString(),
                            role = UsageRole.CREATIVE,
                            campaignName = campaign.name,
                            productId = key.productId,
                            productName = productNameOf(campaign, key.productId),
                            formatId = key.formatId,
                            formatName = formatNames[key.formatId],
                            locale = key.locale
                        )
                    )
                }
            }
        }

        for (brandId in brands.ids()) {
            val meta = brands.readMeta(brandId) ?: continue

            if (assetId in meta.logoAssets.values) {
                add(
                    Dependent(
                        type = "brandLogo",
                        label = "Logo lockup of the brand kit \"${meta.name}\"",
                        brandId = brandId,
                        role = UsageRole.BRAND_LOGO,
                        brandName = meta.name
                    )
                )
            }

            if (assetId in meta.packagingReferences || assetId in meta.referenceImagery) {
                add(
                    Dependent(
                        type = "brandReference",
                        label = "Reference photo of the brand kit \"${meta.name}\"",
                        brandId = brandId,
                        role = UsageRole.OTHER,
                        brandName = meta.name
                    )
                )
            }
        }
    }

    /** The product's name in the brief, or null when the brief no longer has that product. */
    private fun productNameOf(campaign: Campaign, productId: String): String? = campaign.brief.products
        .firstOrNull { it.id == productId }
        ?.name
}
