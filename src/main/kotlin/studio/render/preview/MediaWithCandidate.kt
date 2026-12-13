package io.github.clacy44.creative.studio.render.preview

import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.asset.NOT_SEPARATE_MESSAGE
import io.github.clacy44.creative.studio.asset.model.AcceptRole
import io.github.clacy44.creative.studio.campaign.model.ProductMedia

/**
 * [current] with the picture [assetId] in the role [role] gives it: the media an accept of that picture would save,
 * made in memory and never saved. It mirrors what AssetAcceptance does without the plain backdrop it files for a
 * product that has none: here such a product keeps no backdrop, and the preview draws a plain one from memory. A hero
 * clears the product alone and the backdrop; a backdrop for a product that is one photograph is a 409 not_separate.
 */
fun mediaWithCandidate(current: ProductMedia, role: AcceptRole, assetId: String): ProductMedia = when (role) {
    AcceptRole.HERO -> current.copy(heroAssetId = assetId, productAssetId = null, backdropAssetId = null)
    AcceptRole.PRODUCT -> current.copy(productAssetId = assetId)
    AcceptRole.BACKDROP -> {
        if (current.productAssetId == null)
            throw conflict("not_separate", NOT_SEPARATE_MESSAGE)

        current.copy(backdropAssetId = assetId)
    }
}
