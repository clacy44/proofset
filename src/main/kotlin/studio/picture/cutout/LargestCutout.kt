package io.github.clacy44.creative.studio.picture.cutout

import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.model.CutoutFacts
import io.github.clacy44.creative.studio.asset.model.Provenance
import io.github.clacy44.creative.studio.asset.routes.MAX_ASSET_NAME
import io.github.clacy44.creative.studio.asset.store.AssetDraft

/** What the name of a cut-out reduced to its largest thing ends with. */
internal const val LARGEST_SUFFIX = " (largest only)"

/** 422 cannot_cut_out: the picture is not a cut-out, so there is no largest thing to keep. */
internal const val NOT_A_CUTOUT = "Only a cut-out can be reduced to its largest thing, and this picture is not a cut-out."

/** 422 cannot_cut_out: the cut-out holds one thing already. */
internal const val ONE_THING_ONLY = "This cut-out holds only one thing, so there is nothing to leave out."

/** What the cut-out of [source] reduced to its largest thing is called and filed under; [facts] says where it lies in its canvas. */
internal fun largestCutoutDraft(source: Asset, facts: CutoutFacts): AssetDraft = AssetDraft(
    name = source.name.take(MAX_ASSET_NAME - LARGEST_SUFFIX.length) + LARGEST_SUFFIX,
    kind = AssetKind.CUTOUT,
    brandId = source.brandId,
    campaignId = source.campaignId,
    productId = source.productId,
    fileName = fileBase(source) + "-largest.png",
    cutout = facts
)

/**
 * Where the cut-out of [source] reduced to its largest thing says it came from: as [derivedProvenance] says, and with the
 * provider that made [source], so that a cut-out Photoroom made still reads as Photoroom's.
 */
internal fun largestProvenance(source: Asset): Provenance {
    val given = derivedProvenance(source, "Only the largest thing of \"${source.name}\" was kept; the rest was removed.")

    return if (given.origin == AssetOrigin.DERIVED) given.copy(provider = source.provenance.provider) else given
}
