package io.github.clacy44.creative.studio.asset

import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.asset.model.AcceptRole
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetKind

private val backdropKinds = setOf(AssetKind.BACKGROUND, AssetKind.HERO, AssetKind.LIFESTYLE, AssetKind.PACKSHOT)

/** What a person is told when a picture is asked to be the backdrop of a product that is one photograph. */
internal const val NOT_SEPARATE_MESSAGE = "This product is one photograph. Separate it into a product and a backdrop first."

/**
 * 400 unless [asset] can be what [role] says: a cut-out for the product, a picture of a place for the backdrop; any
 * picture can be the hero.
 */
internal fun requireFitsRole(role: AcceptRole, asset: Asset) {
    when (role) {
        AcceptRole.HERO -> {}
        AcceptRole.PRODUCT -> if (asset.kind != AssetKind.CUTOUT || asset.cutout == null) {
            throw badRequest("Only a picture the studio cut out can be the product. Choose Remove background on it first.")
        }
        AcceptRole.BACKDROP -> if (asset.kind !in backdropKinds) {
            throw badRequest("Only a background, hero, lifestyle or packshot picture can be the backdrop.")
        }
    }
}
