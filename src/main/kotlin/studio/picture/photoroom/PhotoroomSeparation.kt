package io.github.clacy44.creative.studio.picture.photoroom

import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.studio.StudioHooks
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.asset.createPlainBackdrop
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.AssetStatus
import io.github.clacy44.creative.studio.asset.store.AssetStore
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.ProductMedia
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.job.JobContext
import io.github.clacy44.creative.studio.job.JobFailure
import io.github.clacy44.creative.studio.job.JobRunner
import io.github.clacy44.creative.studio.job.clientMessage
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.keys.ProviderKey
import io.github.clacy44.creative.studio.keys.ProviderService
import io.github.clacy44.creative.studio.keys.providerKeyOf
import io.github.clacy44.creative.studio.picture.HeroGeneration
import io.github.clacy44.creative.studio.picture.cutout.ALREADY_SEPARATE
import io.github.clacy44.creative.studio.picture.cutout.CutOutcome
import io.github.clacy44.creative.studio.picture.cutout.NO_PHOTOGRAPH
import io.github.clacy44.creative.studio.picture.cutout.cutOutOriginal
import io.github.clacy44.creative.studio.picture.cutout.cutoutPicture
import io.github.clacy44.creative.studio.picture.cutout.derivedProvenance
import io.github.clacy44.creative.studio.picture.cutout.plateDraft
import io.github.clacy44.creative.studio.picture.cutout.platePicture
import io.github.clacy44.creative.studio.picture.cutout.productCutoutDraft
import io.github.clacy44.creative.studio.production.briefProblems
import io.github.clacy44.creative.studio.render.StudioRenderContexts
import io.github.clacy44.creative.studio.workspace.CampaignLocks
import io.github.clacy44.creative.studio.workspace.nowIso
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * Separates a product's flat photograph in one job: the studio's own cut-out first, Photoroom only when the studio
 * refuses, then the backdrop, then both layers of the product in one save. Nothing is sent to Photoroom without the
 * click that queued the job, and nothing is sent when the studio can cut the photograph out itself. A photograph that
 * Photoroom already cut out, in a job that did not finish, is not sent a second time: the cut-out kept is used. Who makes the
 * backdrop is decided when the job is accepted and kept, whatever the providers are when the job runs.
 */
class PhotoroomSeparation(
    private val campaigns: CampaignStore,
    private val assets: AssetStore,
    private val jobRunner: JobRunner,
    private val providerService: ProviderService,
    private val heroGeneration: HeroGeneration,
    private val photoroom: PhotoroomCutout,
    private val renderContexts: StudioRenderContexts,
    private val hooks: StudioHooks,
    private val locks: CampaignLocks
) {

    private val lock = Any()

    /**
     * Checks [productId] of [campaignId] and queues the job: 404 for a campaign or product that is not there; 409
     * already_separate, no_hero, provider_unavailable, stand_in and already_separating. All of it is checked before
     * anything is queued, read or sent.
     */
    fun start(campaignId: String, productId: String): Job {
        val campaign = campaigns.require(campaignId)
        val found = campaign.brief.products.firstOrNull { it.id == productId }
        val product = found ?: throw notFound("There is no product \"$productId\" in this campaign.")
        val media = campaign.media[productId] ?: ProductMedia()

        if (media.productAssetId != null && media.backdropAssetId != null)
            throw conflict("already_separate", ALREADY_SEPARATE)

        val chosen = media.heroAssetId?.let { assets.require(it) }
        val hero = chosen ?: throw conflict("no_hero", NO_PHOTOGRAPH)
        photoroom.requireKey()

        if (hero.provenance.placeholder)
            throw conflict("stand_in", PHOTOROOM_STAND_IN_SENTENCE)

        val request = buildJsonObject { put("productId", productId) }
        val maker = backdropMakerFor(campaign)

        synchronized(lock) {
            if (jobRunner.active(campaignId).any { it.isSeparating(productId) })
                throw conflict("already_separating", ALREADY_SEPARATING_SENTENCE)

            return jobRunner.submit(JobKind.SEPARATE, campaignId, request) { jobContext -> separate(jobContext, campaignId, product, hero, maker) }
        }
    }

    /**
     * Who makes the backdrop of a photograph that Photoroom cuts out, as of now: a picture provider that is set up and takes
     * a photograph draws it, unless no prompt can be written for it yet (the brief of [campaign] is not complete); any other
     * case is a plain color, with the sentence that says why.
     */
    private fun backdropMakerFor(campaign: Campaign): BackdropMaker {
        val drawer = providerService.providers().firstOrNull { it.available && !it.isPlaceholder }
            ?: return BackdropMaker.Plain(NO_DRAWER_SENTENCE)
        val label = providerKeyOf(drawer.id)?.label ?: drawer.id

        return when {
            !drawer.usesReference -> BackdropMaker.Plain(descriptionOnlySentence(label))
            briefProblems(campaign).isNotEmpty() -> BackdropMaker.Plain(BRIEF_INCOMPLETE_SENTENCE)
            else -> BackdropMaker.Draws(drawer.id, label)
        }
    }

    /** True when this job separates the product [productId]. */
    private fun Job.isSeparating(productId: String): Boolean =
        kind == JobKind.SEPARATE && (request["productId"] as? JsonPrimitive)?.contentOrNull == productId

    private suspend fun separate(
        jobContext: JobContext,
        campaignId: String,
        product: Product,
        hero: Asset,
        maker: BackdropMaker
    ): JsonObject {
        val campaign = campaigns.require(campaignId)
        requireUnchanged(campaign, product, hero)
        val cutout = cutOut(jobContext, campaign, product, hero)
        jobContext.ensureActive()

        val backdrop = backdropFor(jobContext, campaign, product, hero, cutout, maker)
        jobContext.ensureActive()
        setLayers(jobContext, campaignId, product, hero, cutout, backdrop)

        return buildJsonObject {
            put("productAssetId", cutout.asset.id)
            put("backdropAssetId", backdrop.asset.id)
            put("cutBy", cutout.cutBy)
            put("backdrop", backdrop.kind)
            backdrop.drawnBy?.let { put("backdropBy", it) }
        }
    }

    /**
     * Fails the job, before anything is sent, when [product] has left the brief of [campaign], or when its photograph is
     * no longer [hero] or both its pictures are already set: the photograph this job holds is not the product's any more.
     */
    private fun requireUnchanged(campaign: Campaign, product: Product, hero: Asset) {
        if (campaign.brief.products.none { it.id == product.id })
            throw JobFailure(PRODUCT_GONE_SENTENCE)

        val media = campaign.media[product.id] ?: ProductMedia()

        if (media.heroAssetId != hero.id || (media.productAssetId != null && media.backdropAssetId != null))
            throw JobFailure(PICTURES_CHANGED_EARLY_SENTENCE)
    }

    /** The product's own picture: the studio's cut-out when it can make one, else Photoroom's, which is saved at once. */
    private suspend fun cutOut(jobContext: JobContext, campaign: Campaign, product: Product, hero: Asset): SeparatedCutout {
        jobContext.emit("stageStarted", tryingOwnSentence(hero.name), CUTOUT_STAGE)

        when (val own = withContext(Dispatchers.IO) { cutOutOriginal(assets.readOriginal(hero)) }) {
            is CutOutcome.CutOut -> {
                val asset = withContext(Dispatchers.IO) {
                    val provenance = derivedProvenance(hero, "Background removed from \"${hero.name}\".")
                    assets.create(productCutoutDraft(campaign, product, hero, own.facts), own.cutoutPicture(), provenance)
                }
                jobContext.emit("stageFinished", STUDIO_CUT_SENTENCE, CUTOUT_STAGE)

                return SeparatedCutout(asset, CUT_BY_STUDIO, own)
            }
            is CutOutcome.NotCut -> jobContext.emit("stageFinished", ownRefusedSentence(own.sentence), CUTOUT_STAGE)
        }

        requireUnchanged(campaigns.require(campaign.id), product, hero)
        jobContext.ensureActive()

        val kept = keptCutOutOf(hero)

        if (kept != null) {
            jobContext.emit("stageStarted", REUSING_SENTENCE, PHOTOROOM_STAGE)
            jobContext.emit("stageFinished", REUSED_SENTENCE, PHOTOROOM_STAGE)

            return SeparatedCutout(kept, CUT_BY_PHOTOROOM, null)
        }

        // A send of this photograph that is already under way fails the job here, before anything is said or sent. Once the
        // send starts an image may be used, so the call, the reading of its answer and the save run to the end whatever a
        // cancel says; the cancel takes effect when the stage is over.
        val asset = photoroom.sendingOnce(hero) {
            jobContext.emit("stageStarted", SENDING_SENTENCE, PHOTOROOM_STAGE)

            withContext(NonCancellable) { sendAndSave(jobContext, campaign, product, hero) }
        }

        return SeparatedCutout(asset, CUT_BY_PHOTOROOM, null)
    }

    /**
     * The cut-out that Photoroom made from [hero] and that is still in the library, the newest when there are several: one
     * that a job kept when a later step failed. A cut-out that was rejected, or deleted, is not one.
     */
    private fun keptCutOutOf(hero: Asset): Asset? = assets.all()
        .filter { it.kind == AssetKind.CUTOUT && it.status != AssetStatus.REJECTED && it.cutout != null }
        .filter { it.provenance.provider == ProviderKey.PHOTOROOM.id && it.provenance.derivedFrom == listOf(hero.id) }
        .maxByOrNull { it.provenance.createdAt }

    /** Sends the photograph to Photoroom once and saves what comes back at once, before anything else can go wrong. */
    private suspend fun sendAndSave(jobContext: JobContext, campaign: Campaign, product: Product, hero: Asset): Asset {
        val cut = photoroom.cutOut(hero)
        jobContext.emit(
            type = "providerCall",
            message = photoroomAnsweredSentence(cut.ms),
            stage = PHOTOROOM_STAGE,
            data = buildJsonObject {
                put("provider", CUT_BY_PHOTOROOM)
                put("ms", cut.ms)
                put("ok", true)
                cut.uncertainty?.let { put("uncertainty", it) }
            }
        )
        val asset = withContext(Dispatchers.IO) {
            photoroom.save(hero, cut, productCutoutDraft(campaign, product, hero, cut.made.facts), jobContext.jobId)
        }
        cut.warning?.let { jobContext.emit("warning", it, PHOTOROOM_STAGE) }
        jobContext.emit("stageFinished", PHOTOROOM_SAVED_SENTENCE, PHOTOROOM_STAGE)

        return asset
    }

    /**
     * The backdrop: the photograph's own ground when the studio cut the product out, else what [maker] says (decided when the
     * job was accepted): one a picture provider draws from the photograph, or a plain color. A provider that cannot draw it
     * when the step runs (its key is gone, say) fails the draw with its own sentence; the choice is never made again here.
     */
    private suspend fun backdropFor(
        jobContext: JobContext,
        campaign: Campaign,
        product: Product,
        hero: Asset,
        cutout: SeparatedCutout,
        maker: BackdropMaker
    ): SeparatedBackdrop {
        jobContext.emit("stageStarted", BACKDROP_START_SENTENCE, BACKDROP_STAGE)

        val studioCut = cutout.studioCut

        if (studioCut != null) {
            val plate = withContext(Dispatchers.IO) { studioCut.platePicture(hero.file.mediaType) }

            if (plate == null)
                return plain(jobContext, campaign, product, cutout, NO_GROUND_SENTENCE)

            val asset = withContext(Dispatchers.IO) {
                val provenance = derivedProvenance(hero, "The product taken out of \"${hero.name}\"; the ground drawn across the gap.")
                assets.create(plateDraft(campaign, product, hero, plate), plate, provenance)
            }
            jobContext.emit("stageFinished", PHOTO_GROUND_SENTENCE, BACKDROP_STAGE)

            return SeparatedBackdrop(asset, PHOTO_BACKDROP)
        }

        val draws = when (maker) {
            is BackdropMaker.Plain -> return plain(jobContext, campaign, product, cutout, maker.ending)
            is BackdropMaker.Draws -> maker
        }
        val label = draws.label

        try {
            val shape = nearestShape(hero.file.width, hero.file.height)
            val drawnId = heroGeneration.backdropFromPhoto(jobContext, campaign.id, product.id, hero.id, draws.provider, shape)
            val drawn = withContext(Dispatchers.IO) { assets.modify(drawnId) { it.copy(status = AssetStatus.ACTIVE) } }
            jobContext.emit("stageFinished", drawnSentence(label), BACKDROP_STAGE)

            return SeparatedBackdrop(drawn, GENERATED_BACKDROP, draws.provider)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            jobContext.emit("warning", drawFailedSentence(label, clientMessage(e)), BACKDROP_STAGE)

            return plain(jobContext, campaign, product, cutout, PLAIN_AFTER_FAILURE_SENTENCE)
        }
    }

    /** A plain backdrop, with [ending] as what the stage says it came to. */
    private suspend fun plain(
        jobContext: JobContext,
        campaign: Campaign,
        product: Product,
        cutout: SeparatedCutout,
        ending: String
    ): SeparatedBackdrop {
        val asset = withContext(Dispatchers.IO) { assets.createPlainBackdrop(renderContexts, campaign, product, cutout.asset) }
        jobContext.emit("stageFinished", ending, BACKDROP_STAGE)

        return SeparatedBackdrop(asset, PLAIN_BACKDROP)
    }

    /**
     * Sets the product picture and the backdrop together, in one save under the campaign lock, and tells the hooks so
     * that the creatives are made again. When the product's pictures changed meanwhile, or the save fails, the backdrop
     * this job made is deleted and the cut-out is kept.
     */
    private suspend fun setLayers(
        jobContext: JobContext,
        campaignId: String,
        product: Product,
        hero: Asset,
        cutout: SeparatedCutout,
        backdrop: SeparatedBackdrop
    ) {
        jobContext.emit("stageStarted", LAYERS_START_SENTENCE, LAYERS_STAGE)

        val change = try {
            locks.withCampaignLock(campaignId) {
                val before = campaigns.require(campaignId)
                val media = before.media[product.id] ?: ProductMedia()

                if (media.heroAssetId != hero.id || (media.productAssetId != null && media.backdropAssetId != null))
                    throw JobFailure(PICTURES_CHANGED_SENTENCE)

                val separate = media.copy(productAssetId = cutout.asset.id, backdropAssetId = backdrop.asset.id)
                val saved = before.copy(
                    media = before.media + (product.id to separate),
                    revision = before.revision + 1,
                    updatedAt = nowIso()
                )
                campaigns.write(saved)

                before to saved
            }
        } catch (e: Exception) {
            if (backdrop.onlyHere)
                withContext(NonCancellable + Dispatchers.IO) { assets.delete(backdrop.asset.id) }

            throw e
        }

        hooks.campaignSaved(change.first, change.second)
        jobContext.emit("stageFinished", LAYERS_SET_SENTENCE, LAYERS_STAGE)
    }
}
