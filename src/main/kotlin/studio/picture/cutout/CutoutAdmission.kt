package io.github.clacy44.creative.studio.picture.cutout

import io.github.clacy44.creative.studio.api.cannotCutOut
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetKind

/** 422 cannot_cut_out: an exported creative is a finished design, so no background is removed from it. */
const val EXPORT_NOT_CUT_SENTENCE = "An exported creative is a finished design, not a photograph, so no cut-out is made from it."

/**
 * 422 cannot_cut_out for a picture that a cut-out is not made from. The pages offer a cut-out for every kind of picture
 * a person can place or choose (photographs of a product, backdrops, logos, icons, decorations), and for none of the
 * creatives the studio exported. The studio's own cut-out and Photoroom's both check it here, before anything is read or sent.
 */
fun requireCutOutKind(source: Asset) {
    if (source.kind == AssetKind.EXPORT)
        throw cannotCutOut(EXPORT_NOT_CUT_SENTENCE)
}
