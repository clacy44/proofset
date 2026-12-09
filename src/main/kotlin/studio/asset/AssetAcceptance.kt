package io.github.clacy44.creative.studio.asset

import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.studio.StudioHooks
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.api.requireSlug
import io.github.clacy44.creative.studio.asset.image.inspectImage
import io.github.clacy44.creative.studio.asset.model.AcceptAssetRequest
import io.github.clacy44.creative.studio.asset.model.AcceptRole
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.model.AssetStatus
import io.github.clacy44.creative.studio.asset.model.Provenance
import io.github.clacy44.creative.studio.asset.routes.MAX_ASSET_NAME
import io.github.clacy44.creative.studio.asset.store.AssetDraft
import io.github.clacy44.creative.studio.asset.store.AssetStore
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.ProductMedia
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.render.StudioRenderContexts
import io.github.clacy44.creative.studio.render.encodePng
import io.github.clacy44.creative.studio.workspace.CampaignLocks
import io.github.clacy44.creative.studio.workspace.nowIso
import java.awt.Color
import java.awt.image.BufferedImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val backdropKinds = setOf(AssetKind.BACKGROUND, AssetKind.HERO, AssetKind.LIFESTYLE, AssetKind.PACKSHOT)

private const val PLAIN_BACKDROP_SIDE = 64

/** A picture's new role and the product it is for, as an accept request names them. */
private class AcceptChoice(
    val role: AcceptRole,
    val productId: String
)

/** A campaign as it was before an accept and as the accept saved it. */
private class CampaignChange(
    val before: Campaign,
    val after: Campaign
)

/**
 * What a person's accept of a picture does: the picture becomes active, and a role it is given changes the campaign's
 * media for the product.
 */
class AssetAcceptance(
    private val assets: AssetStore,
    private val campaigns: CampaignStore,
    private val renderContexts: StudioRenderContexts,
    private val hooks: StudioHooks,
    private val locks: CampaignLocks
) {
    /** The asset [id] made active, after [request]'s role for it, if it names one, is saved in the campaign. */
    suspend fun accept(id: String, request: AcceptAssetRequest): Asset {
        val asset = assets.require(id)
        val choice = choiceOf(request) ?: return activate(id)

        requireFitsRole(choice.role, asset)

        val campaignId = requireSlug("campaignId", request.campaignId ?: asset.campaignId)
        val change = locks.withCampaignLock(campaignId) {
            val campaign = campaigns.require(campaignId)
            CampaignChange(campaign, withPicture(campaign, asset, choice))
        }
        hooks.campaignSaved(change.before, change.after)

        return activate(id)
    }

    private fun activate(id: String): Asset = assets.modify(id) { it.copy(status = AssetStatus.ACTIVE) }

    /** The role [request] gives its picture, or null when it gives none (the picture is only made active). */
    private fun choiceOf(request: AcceptAssetRequest): AcceptChoice? {
        if (request.useAsHeroFor != null && (request.useAs != null || request.forProduct != null)) {
            throw badRequest("Send \"useAsHeroFor\", or \"useAs\" with \"forProduct\", not both.")
        }

        val role = if (request.useAsHeroFor != null) AcceptRole.HERO else request.useAs
        val named = request.useAsHeroFor ?: request.forProduct
        if ((role == null) != (named == null)) throw badRequest(
            "\"useAs\" and \"forProduct\" go together: say what the picture is and which product it is for."
        )

        if (role == null) return null

        val productId = requireSlug(if (request.useAsHeroFor != null) "useAsHeroFor" else "forProduct", named)

        return AcceptChoice(role, productId)
    }

    /**
     * 400 unless [asset] can be what [role] says: a cut-out for the product, a picture of a place for the backdrop; any
     * picture can be the hero.
     */
    private fun requireFitsRole(role: AcceptRole, asset: Asset) {
        when (role) {
            AcceptRole.HERO -> {}
            AcceptRole.PRODUCT -> if (asset.kind != AssetKind.CUTOUT || asset.cutout == null) {
                throw badRequest(
                    "Only a picture the studio cut out can be the product. Choose Remove background on it first."
                )
            }
            AcceptRole.BACKDROP -> if (asset.kind !in backdropKinds) {
                throw badRequest("Only a background, hero, lifestyle or packshot picture can be the backdrop.")
            }
        }
    }

    /** [campaign] saved with [asset] in the role [choice] gives it; a backdrop made for it goes if the save fails. */
    private suspend fun withPicture(campaign: Campaign, asset: Asset, choice: AcceptChoice): Campaign {
        if (campaign.brandId != asset.brandId) {
            throw badRequest("The asset belongs to another brand kit than the campaign.")
        }

        val productId = choice.productId
        val found = campaign.brief.products.firstOrNull { it.id == productId }
        val product = found ?: throw badRequest("There is no product \"$productId\" in this campaign.")
        val current = campaign.media[productId] ?: ProductMedia()
        // The product alone and its backdrop are set together, in one save: a creative is split only when
        // it has both.
        var plain: Asset? = null
        val chosen = when (choice.role) {
            // One photograph again: a hero picture holds the product in its scene, so the two layers of a
            // split product are cleared in the same save.
            AcceptRole.HERO -> current.copy(
                heroAssetId = asset.id,
                productAssetId = null,
                backdropAssetId = null
            )
            AcceptRole.PRODUCT -> {
                val existing = current.backdropAssetId?.takeIf { assets.get(it) != null }
                val backdrop = existing ?: withContext(Dispatchers.IO) { plainBackdrop(campaign, product, asset) }
                    .also { plain = it }
                    .id
                current.copy(productAssetId = asset.id, backdropAssetId = backdrop)
            }
            AcceptRole.BACKDROP -> {
                if (current.productAssetId == null) throw conflict(
                    "not_separate",
                    "This product is one photograph. Separate it into a product and a backdrop first."
                )
                current.copy(backdropAssetId = asset.id)
            }
        }

        return try {
            campaign.copy(
                media = campaign.media + (productId to chosen),
                revision = campaign.revision + 1,
                updatedAt = nowIso()
            ).also { campaigns.write(it) }
        } catch (e: Exception) {
            plain?.let { assets.delete(it.id) }
            throw e
        }
    }

    /**
     * A 64 x 64 picture of the brand's surface color, filed as a background of [product]: what the product stands on
     * until a person chooses a backdrop.
     */
    private suspend fun plainBackdrop(campaign: Campaign, product: Product, cutout: Asset): Asset {
        val color = resolveColor("brand:surface", renderContexts.forBrand(campaign.brandId).tokens)
        val image = BufferedImage(PLAIN_BACKDROP_SIDE, PLAIN_BACKDROP_SIDE, BufferedImage.TYPE_INT_RGB)
        val graphics = image.createGraphics()
        graphics.color = Color(color.red, color.green, color.blue)
        graphics.fillRect(0, 0, PLAIN_BACKDROP_SIDE, PLAIN_BACKDROP_SIDE)
        graphics.dispose()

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

        return assets.create(draft, inspectImage(encodePng(image)), provenance)
    }
}
