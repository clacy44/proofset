package io.github.clacy44.creative.studio.picture.routes

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.assetId
import io.github.clacy44.creative.studio.api.cannotCutOut
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.api.slug
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.SeparatedProduct
import io.github.clacy44.creative.studio.asset.routes.MAX_ASSET_NAME
import io.github.clacy44.creative.studio.asset.store.AssetDraft
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.ProductMedia
import io.github.clacy44.creative.studio.picture.cutout.CutOutcome
import io.github.clacy44.creative.studio.picture.cutout.cutOutOriginal
import io.github.clacy44.creative.studio.picture.cutout.cutoutPicture
import io.github.clacy44.creative.studio.picture.cutout.derivedProvenance
import io.github.clacy44.creative.studio.picture.cutout.platePicture
import io.github.clacy44.creative.studio.workspace.nowIso
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val CUT_OUT_SUFFIX = " cut-out"
private const val NO_BACKDROP =
    "This picture is already a cut-out with nothing behind it, so there is no backdrop to keep. Use a photograph " +
        "with its background."

/** What a separation saved: the campaign as it is now, and the two assets it made. */
private class Separation(
    val campaign: Campaign,
    val answer: SeparatedProduct
)

/**
 * The picture routes: removing the background of a library picture (POST /api/assets/{assetId}/cutout) and turning a
 * product's one photograph into a product and a backdrop (POST
 * /api/campaigns/{campaignId}/products/{productId}/separate). The source file is never changed; both routes make new
 * assets.
 */
fun Route.pictureRoutes(app: StudioApp) {
    post("/assets/{assetId}/cutout") {
        val source = app.assets.require(call.assetId())
        val made = withContext(Dispatchers.IO) { keyed(app, source) }
        val draft = AssetDraft(
            name = namedAfter(source.name),
            kind = AssetKind.CUTOUT,
            brandId = source.brandId,
            campaignId = source.campaignId,
            productId = source.productId,
            fileName = fileBase(source) + "-cutout.png",
            cutout = made.facts
        )
        val asset = withContext(Dispatchers.IO) {
            val image = made.cutoutPicture()
            val provenance = derivedProvenance(source, "Background removed from \"${source.name}\".")
            app.assets.create(draft, image, provenance)
        }

        call.respond(HttpStatusCode.Created, asset)
    }

    post("/campaigns/{campaignId}/products/{productId}/separate") {
        val campaignId = call.slug("campaignId")
        val productId = call.slug("productId")
        var before: Campaign? = null
        val separated = app.workspace.withCampaignLock(campaignId) {
            val campaign = app.campaigns.require(campaignId)
            val found = campaign.brief.products.firstOrNull { it.id == productId }
            val product = found ?: throw notFound("There is no product \"$productId\" in this campaign.")
            val media = campaign.media[productId] ?: ProductMedia()
            if (media.productAssetId != null && media.backdropAssetId != null) {
                throw conflict("already_separate", "This product is already shown as a product and a backdrop.")
            }

            val chosen = media.heroAssetId?.let { app.assets.require(it) }
            val hero = chosen ?: throw conflict("no_hero", "This product has no photograph to separate yet.")
            val made = withContext(Dispatchers.IO) { keyed(app, hero) }
            val plate = withContext(Dispatchers.IO) { made.platePicture(hero.file.mediaType) }
                ?: throw cannotCutOut(NO_BACKDROP)

            val cutoutDraft = AssetDraft(
                name = "${product.name} alone".take(MAX_ASSET_NAME),
                kind = AssetKind.CUTOUT,
                brandId = campaign.brandId,
                campaignId = campaign.id,
                productId = product.id,
                fileName = fileBase(hero) + "-cutout.png",
                cutout = made.facts
            )
            val plateDraft = AssetDraft(
                name = "${product.name} backdrop (from ${hero.name})".take(MAX_ASSET_NAME),
                kind = AssetKind.BACKGROUND,
                brandId = campaign.brandId,
                campaignId = campaign.id,
                productId = product.id,
                fileName = fileBase(hero) + "-backdrop." + plate.extension
            )

            var cutout: Asset? = null
            var backdrop: Asset? = null
            try {
                cutout = withContext(Dispatchers.IO) {
                    val image = made.cutoutPicture()
                    val provenance = derivedProvenance(hero, "Background removed from \"${hero.name}\".")
                    app.assets.create(cutoutDraft, image, provenance)
                }
                backdrop = withContext(Dispatchers.IO) {
                    val provenance = derivedProvenance(
                        hero,
                        "The product taken out of \"${hero.name}\"; the ground drawn across the gap."
                    )
                    app.assets.create(plateDraft, plate, provenance)
                }
                before = campaign

                val separate = media.copy(productAssetId = cutout.id, backdropAssetId = backdrop.id)
                val saved = campaign.copy(
                    media = campaign.media + (productId to separate),
                    revision = campaign.revision + 1,
                    updatedAt = nowIso()
                )
                app.campaigns.write(saved)

                Separation(saved, SeparatedProduct(cutout, backdrop))
            } catch (e: Exception) {
                cutout?.let { app.assets.delete(it.id) }
                backdrop?.let { app.assets.delete(it.id) }
                throw e
            }
        }
        app.hooks.campaignSaved(before, separated.campaign)

        call.respond(separated.answer)
    }
}

/**
 * Removes the background of the original of [source]; a picture the studio cannot cut out is a 422 with the sentence
 * that says why.
 */
private fun keyed(app: StudioApp, source: Asset): CutOutcome.CutOut {
    val outcome = cutOutOriginal(app.assets.readOriginal(source))

    return when (outcome) {
        is CutOutcome.CutOut -> outcome
        is CutOutcome.NotCut -> throw cannotCutOut(outcome.sentence)
    }
}

/** [name] with [CUT_OUT_SUFFIX], at most [MAX_ASSET_NAME] characters: the name gives way, never the suffix. */
private fun namedAfter(name: String): String = name.take(MAX_ASSET_NAME - CUT_OUT_SUFFIX.length) + CUT_OUT_SUFFIX

/** The file name of [asset] without its extension. */
private fun fileBase(asset: Asset): String = asset.file.name.substringBeforeLast('.', asset.file.name)
