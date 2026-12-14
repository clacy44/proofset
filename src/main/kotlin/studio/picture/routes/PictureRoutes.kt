package io.github.clacy44.creative.studio.picture.routes

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.assetId
import io.github.clacy44.creative.studio.api.cannotCutOut
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.api.slug
import io.github.clacy44.creative.studio.asset.image.ImageGate
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.CutoutFacts
import io.github.clacy44.creative.studio.asset.model.SeparatedProduct
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.ProductMedia
import io.github.clacy44.creative.studio.picture.cutout.ALREADY_SEPARATE
import io.github.clacy44.creative.studio.picture.cutout.CutOutcome
import io.github.clacy44.creative.studio.picture.cutout.NOT_A_CUTOUT
import io.github.clacy44.creative.studio.picture.cutout.NO_PHOTOGRAPH
import io.github.clacy44.creative.studio.picture.cutout.ONE_THING_ONLY
import io.github.clacy44.creative.studio.picture.cutout.cutOutOriginal
import io.github.clacy44.creative.studio.picture.cutout.cutoutPicture
import io.github.clacy44.creative.studio.picture.cutout.derivedProvenance
import io.github.clacy44.creative.studio.picture.cutout.keepLargest
import io.github.clacy44.creative.studio.picture.cutout.largestCutoutDraft
import io.github.clacy44.creative.studio.picture.cutout.largestProvenance
import io.github.clacy44.creative.studio.picture.cutout.libraryCutoutDraft
import io.github.clacy44.creative.studio.picture.cutout.piecesOf
import io.github.clacy44.creative.studio.picture.cutout.plateDraft
import io.github.clacy44.creative.studio.picture.cutout.platePicture
import io.github.clacy44.creative.studio.picture.cutout.productCutoutDraft
import io.github.clacy44.creative.studio.picture.cutout.readPicture
import io.github.clacy44.creative.studio.picture.cutout.requireCutOutKind
import io.github.clacy44.creative.studio.workspace.nowIso
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val NO_BACKDROP = "This picture is already a cut-out with nothing behind it, so there is no backdrop to keep. Use a photograph with its background."

/** What a separation saved: the campaign as it is now, and the two assets it made. */
private class Separation(
    val campaign: Campaign,
    val answer: SeparatedProduct
)

/**
 * The picture routes: removing the background of a library picture (POST /api/assets/{assetId}/cutout), keeping only the
 * largest thing of a cut-out that holds several (POST /api/assets/{assetId}/cutout/largest, which sends nothing anywhere) and
 * turning a product's one photograph into a product and a backdrop (POST
 * /api/campaigns/{campaignId}/products/{productId}/separate). The source file is never changed; every route makes new
 * assets.
 */
fun Route.pictureRoutes(app: StudioApp) {
    post("/assets/{assetId}/cutout") {
        val source = app.assets.require(call.assetId())
        requireCutOutKind(source)
        val made = withContext(Dispatchers.IO) { keyed(app, source) }
        val draft = libraryCutoutDraft(source, made.facts)
        val asset = withContext(Dispatchers.IO) {
            val image = made.cutoutPicture()
            val provenance = derivedProvenance(source, "Background removed from \"${source.name}\".")
            app.assets.create(draft, image, provenance)
        }

        call.respond(HttpStatusCode.Created, asset)
    }

    post("/assets/{assetId}/cutout/largest") {
        val source = app.assets.require(call.assetId())
        val facts = source.cutout?.takeIf { source.kind == AssetKind.CUTOUT } ?: throw cannotCutOut(NOT_A_CUTOUT)
        val asset = withContext(Dispatchers.IO) { keptLargest(app, source, facts) }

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

            if (media.productAssetId != null && media.backdropAssetId != null)
                throw conflict("already_separate", ALREADY_SEPARATE)

            val chosen = media.heroAssetId?.let { app.assets.require(it) }
            val hero = chosen ?: throw conflict("no_hero", NO_PHOTOGRAPH)
            val made = withContext(Dispatchers.IO) { keyed(app, hero) }
            val plate = withContext(Dispatchers.IO) { made.platePicture(hero.file.mediaType) } ?: throw cannotCutOut(NO_BACKDROP)

            val cutoutDraft = productCutoutDraft(campaign, product, hero, made.facts)
            val backdropDraft = plateDraft(campaign, product, hero, plate)

            var cutout: Asset? = null
            var backdrop: Asset? = null

            try {
                cutout = withContext(Dispatchers.IO) {
                    val image = made.cutoutPicture()
                    val provenance = derivedProvenance(hero, "Background removed from \"${hero.name}\".")
                    app.assets.create(cutoutDraft, image, provenance)
                }
                backdrop = withContext(Dispatchers.IO) {
                    val provenance = derivedProvenance(hero, "The product taken out of \"${hero.name}\"; the ground drawn across the gap.")
                    app.assets.create(backdropDraft, plate, provenance)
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
 * Saves the cut-out [source] reduced to its largest thing as a new asset. The route counts the things in the picture
 * itself and does not trust the number [facts] records: 422 cannot_cut_out when it holds one.
 */
private fun keptLargest(app: StudioApp, source: Asset, facts: CutoutFacts): Asset {
    val original = app.assets.readOriginal(source)
    val made = ImageGate.decoding {
        val picture = readPicture(original)

        if (piecesOf(picture) < 2)
            throw cannotCutOut(ONE_THING_ONLY)

        keepLargest(picture, facts)
    }

    return app.assets.create(largestCutoutDraft(source, made.facts), made.cutoutPicture(), largestProvenance(source))
}

/**
 * Removes the background of the original of [source]; a picture the studio cannot cut out is a 422 with the sentence
 * that says why.
 */
private fun keyed(app: StudioApp, source: Asset): CutOutcome.CutOut {
    return when (val outcome = cutOutOriginal(app.assets.readOriginal(source))) {
        is CutOutcome.CutOut -> outcome
        is CutOutcome.NotCut -> throw cannotCutOut(outcome.sentence)
    }
}
