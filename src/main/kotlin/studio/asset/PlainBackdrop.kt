package io.github.clacy44.creative.studio.asset

import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.studio.asset.image.inspectImage
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.model.Provenance
import io.github.clacy44.creative.studio.asset.routes.MAX_ASSET_NAME
import io.github.clacy44.creative.studio.asset.store.AssetDraft
import io.github.clacy44.creative.studio.asset.store.AssetStore
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.render.StudioRenderContexts
import io.github.clacy44.creative.studio.render.encodePng
import io.github.clacy44.creative.studio.workspace.nowIso
import java.awt.Color
import java.awt.image.BufferedImage

/** The side, in pixels, of the plain backdrop the studio makes for a product that is shown alone. */
const val PLAIN_BACKDROP_SIDE = 64

/** A [PLAIN_BACKDROP_SIDE] square picture that is all [color] (its alpha is left out). */
fun plainBackdropImage(color: Color): BufferedImage {
    val image = BufferedImage(PLAIN_BACKDROP_SIDE, PLAIN_BACKDROP_SIDE, BufferedImage.TYPE_INT_RGB)
    val graphics = image.createGraphics()
    graphics.color = Color(color.red, color.green, color.blue)
    graphics.fillRect(0, 0, PLAIN_BACKDROP_SIDE, PLAIN_BACKDROP_SIDE)
    graphics.dispose()

    return image
}

/**
 * A 64 x 64 picture of the brand's surface color, filed as a background of [product] of [campaign]: what the product
 * stands on until a person chooses a backdrop. [cutout] is the product's picture it goes with. It keeps the file name
 * plain-backdrop.png and its note, which the page knows a plain backdrop by.
 */
internal suspend fun AssetStore.createPlainBackdrop(
    renderContexts: StudioRenderContexts,
    campaign: Campaign,
    product: Product,
    cutout: Asset
): Asset {
    val color = resolveColor("brand:surface", renderContexts.forBrand(campaign.brandId).tokens)
    val image = plainBackdropImage(color)
    val hex = "#%02X%02X%02X".format(color.red, color.green, color.blue)
    val draft = AssetDraft(
        name = "${product.name} plain backdrop".take(MAX_ASSET_NAME),
        kind = AssetKind.BACKGROUND,
        brandId = campaign.brandId,
        campaignId = campaign.id,
        productId = product.id,
        fileName = "plain-backdrop.png"
    )
    val provenance = Provenance(
        origin = AssetOrigin.DERIVED,
        derivedFrom = listOf(cutout.id),
        note = "A plain backdrop in $hex, made when the product was first shown alone.",
        createdAt = nowIso()
    )

    return create(draft, inspectImage(encodePng(image)), provenance)
}
