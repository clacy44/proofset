package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.PipelineConfig
import io.github.clacy44.creative.pipeline.PreparedRun
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.events.PipelineEvent
import io.github.clacy44.creative.pipeline.finishRun
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.generate.DesignLooker
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.LayoutWriter
import io.github.clacy44.creative.pipeline.generate.SubjectLocator
import io.github.clacy44.creative.pipeline.hero.HeroMode
import io.github.clacy44.creative.pipeline.hero.HeroSource
import io.github.clacy44.creative.pipeline.model.AspectRatio
import io.github.clacy44.creative.pipeline.model.Brief
import io.github.clacy44.creative.pipeline.prepareRun
import io.github.clacy44.creative.pipeline.report.RunReport
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.api.detailsOf
import io.github.clacy44.creative.studio.api.invalid
import io.github.clacy44.creative.studio.api.requireSlug
import io.github.clacy44.creative.studio.asset.AssetLibraryStorage
import io.github.clacy44.creative.studio.asset.model.AssetStatus
import io.github.clacy44.creative.studio.asset.store.AssetStore
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.catalog.store.FormatStore
import io.github.clacy44.creative.studio.design.DesignRegistry
import io.github.clacy44.creative.studio.design.DesignRun
import io.github.clacy44.creative.studio.design.DesignStage
import io.github.clacy44.creative.studio.design.DesignStep
import io.github.clacy44.creative.studio.design.DesignSteps
import io.github.clacy44.creative.studio.design.designChoiceOf
import io.github.clacy44.creative.studio.design.layout.LookMode
import io.github.clacy44.creative.studio.design.library.LayoutChoice
import io.github.clacy44.creative.studio.design.model.ProductionDesign
import io.github.clacy44.creative.studio.design.picture.HeroSubjects
import io.github.clacy44.creative.studio.design.templateIdFor
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.job.JobContext
import io.github.clacy44.creative.studio.job.JobFailure
import io.github.clacy44.creative.studio.job.JobRunner
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.keys.ProviderService
import io.github.clacy44.creative.studio.keys.parseProvider
import io.github.clacy44.creative.studio.picture.RecordingGenerator
import io.github.clacy44.creative.studio.picture.model.ProduceRequest
import io.github.clacy44.creative.studio.render.StudioRenderContexts
import io.github.clacy44.creative.studio.review.ReviewService
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.workspace.newId
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The run ended in a way the person has to read (a legal flag, nothing produced); the message is one sentence and
 * becomes the job's failure.
 */
class ProductionStopped(message: String) : JobFailure(message)

/**
 * What a run will do, decided and checked before the job is queued so that a mistake is an HTTP error and not a failed
 * job.
 */
private class ProductionPlan(
    val campaign: Campaign,
    val brief: Brief,
    val formats: List<Format>,
    val template: Template,
    val generator: ImageGenerator,
    val note: String?,
    val step: DesignStep,
    val writer: LayoutWriter?,
    /**
     * What finds a product in a photograph and what looks at the finished pictures, built with the writer when the job
     * is accepted so that the whole production uses the key it was accepted with; none unless the model designs.
     */
    val locator: SubjectLocator?,
    val looker: DesignLooker?,
    /**
     * What is done with a look, read when the job is accepted like the looker, so that saving the setting later changes
     * no job that is running.
     */
    val lookMode: LookMode
)

/**
 * Production: [start] checks a request and queues a PRODUCE job whose body calls the pipeline's own
 * prepareRun and finishRun over the campaign's brief (BriefMapping.kt), with the campaign's template, formats, copy
 * (ContentMapping.kt) and the asset library as its Storage (studio/asset/AssetLibraryStorage.kt). A production that
 * asks the model for its design makes it between the two calls, once its pictures exist, so that the designer looks at
 * every photograph the creatives use. Every PipelineEvent becomes a job event (PipelineEventMapping.kt); the finished
 * documents are then imported under the campaign lock and reviewed (ProductionImport.kt, review/ReviewService.kt).
 * The run's own files (report.json, report.html, the pictures) are not kept: nothing reads them (the report's facts are
 * in the job, the creatives in their documents).
 */
class PipelineRunner internal constructor(
    private val campaigns: CampaignStore,
    private val formats: FormatStore,
    private val assets: AssetStore,
    private val renderContexts: StudioRenderContexts,
    private val jobRunner: JobRunner,
    private val providerService: ProviderService,
    private val layoutChoice: LayoutChoice,
    private val designSteps: DesignSteps,
    private val designStage: DesignStage,
    private val designRegistry: DesignRegistry,
    private val productionImport: ProductionImport,
    private val reviewService: ReviewService,
    private val heroSubjects: HeroSubjects
) {

    private val lock = Any()

    /**
     * Checks [request] and queues the job. 404 for an unknown campaign, 422 for an invalid brief, 400 for a product,
     * format or provider that does not fit (and for a "design" that is not auto, new or keep, and for a design
     * direction that now fails), 409 provider_unavailable for a provider without a key, 409 no_hero_source when a
     * product has no hero image and nothing could make one, 409 standard_design for a new design of a campaign that
     * uses a standard design, 409 conflict when a run of this campaign is still going or when layouts are being made
     * and this run would ask for a design. [note] is said first in the job.
     */
    suspend fun start(campaignId: String, request: ProduceRequest, note: String? = null): Job {
        val plan = plan(campaignId, request, note)
        val asJson = studioJson.encodeToJsonElement(ProduceRequest.serializer(), request) as JsonObject
        val asksDesign = plan.step is DesignStep.Ask

        synchronized(lock) {
            if (jobRunner.active(campaignId).any { it.kind == JobKind.PRODUCE })
                throw conflict("conflict", "A production run of this campaign is already in progress; wait for it to finish or cancel it.")

            if (asksDesign && jobRunner.active(campaignId).any { it.kind == JobKind.DESIGN_LAYOUT })
                throw conflict("conflict", "Designs are being made for this campaign. Wait for that to finish, or cancel it, and produce again.")

            val job = jobRunner.submit(JobKind.PRODUCE, campaignId, asJson) { jobContext -> produce(jobContext, plan) }

            // From the moment it is queued, so that layouts are not asked for while this production waits for its turn.
            if (asksDesign)
                designRegistry.register(campaignId, job.id)

            return job
        }
    }

    private suspend fun plan(campaignId: String, request: ProduceRequest, note: String?): ProductionPlan {
        val campaign = withContext(Dispatchers.IO) { campaigns.require(campaignId) }
        val issues = briefIssues(campaign)

        if (issues.isNotEmpty())
            throw invalid("The creative brief is not complete, so nothing can be produced yet.", issues)

        val productIds = request.productIds?.map { requireSlug("productIds", it) }
        val unknownProduct = productIds?.firstOrNull { id -> campaign.brief.products.none { it.id == id } }

        if (unknownProduct != null)
            throw badRequest("There is no product \"$unknownProduct\" in this campaign.")

        if (productIds != null && productIds.isEmpty())
            throw badRequest("Choose at least one product, or leave \"productIds\" out for all of them.")

        val formatIds = request.formatIds?.map { requireSlug("formatIds", it) } ?: campaign.formatIds
        val unknownFormat = formatIds.firstOrNull { it !in campaign.formatIds }

        if (unknownFormat != null)
            throw badRequest("\"$unknownFormat\" is not one of this campaign's formats.")

        if (formatIds.isEmpty())
            throw badRequest("Choose at least one format, or leave \"formatIds\" out for all of them.")

        // Decided from the campaign alone: the picture provider named below has no part in it, and no writer is built
        // unless the model will be asked.
        val step = designSteps.designStepFor(campaign, designChoiceOf(request.design))
        val template = layoutChoice.templateChosenFor(campaign, step.templateIdFor(campaign))
        val writer = (step as? DesignStep.Ask)?.let {
            it.direction?.let(designSteps::requireUsableDirection)
            providerService.layoutWriterFor()
        }

        // Built here with the writer, not inside the running job: a key saved or removed while the job waits or runs
        // reaches none of the four, and a look mode saved then changes neither the looker nor what is done with a look.
        val locator = if (step is DesignStep.Ask) providerService.subjectLocatorFor() else null
        val lookMode = if (step is DesignStep.Ask) providerService.layoutLookMode() else LookMode.OFF
        val looker = if (step is DesignStep.Ask) providerService.designLookerFor() else null
        renderContexts.forBrand(campaign.brandId) // 404 or 422 now, not in the middle of the job
        val name = request.provider?.let { parseProvider(it) }
        val generator = providerService.generatorFor(name)
        val inScope = campaign.brief.products.filter { productIds == null || it.id in productIds }

        // With no provider named and no key set, nothing could make a missing hero: say so now rather than fill the
        // creative with a stand-in.
        if (name == null && !providerService.hasRealProvider()) {
            val missing = inScope.filter { !hasHeroSource(campaign, it.id) }

            if (missing.isNotEmpty()) {
                val names = missing.joinToString(", ") { it.name }
                val hint = providerService.addKeyHint()

                throw conflict(
                    "no_hero_source",
                    "No hero picture exists for $names and no image provider is set up. $hint",
                    detailsOf("productIds", missing.map { it.id })
                )
            }
        }

        val brief = toBrief(campaign).copy(products = inScope)

        return ProductionPlan(
            campaign = campaign,
            brief = brief,
            formats = formatIds.map { id -> formats.find(id) ?: throw badRequest("There is no format \"$id\".") },
            template = template,
            generator = generator,
            note = note,
            step = step,
            writer = writer,
            locator = locator,
            looker = looker,
            lookMode = lookMode
        )
    }

    /**
     * True when the product has a real picture to use: a chosen hero that is not a stand-in, its product and backdrop
     * as two pictures, or a hero generated earlier for it.
     */
    private fun hasHeroSource(campaign: Campaign, productId: String): Boolean {
        val chosen = campaign.media[productId]?.heroAssetId?.let(assets::get)

        if (chosen != null && !chosen.provenance.placeholder)
            return true

        if (assets.splitPictures(campaign, productId) != null)
            return true

        return assets.all().any {
            it.brandId == campaign.brandId &&
                it.provenance.pipelineKey?.startsWith("$productId/generated-") == true &&
                it.status == AssetStatus.ACTIVE
        }
    }

    private suspend fun produce(jobContext: JobContext, plan: ProductionPlan): JsonObject {
        val runId = newId("run")
        val brand = renderContexts.forBrand(plan.campaign.brandId)
        plan.note?.let { jobContext.emit("stageStarted", it, "seed") }

        // A production that asks the model for its design makes its pictures first, so that the designer looks at every
        // photograph the creatives will use; any other production settles its design first, as before. The campaign
        // differs from the designed one in its template only, which nothing here reads.
        val campaign = plan.campaign
        val prompts = ConcurrentHashMap<String, String>()
        val documents = ConcurrentHashMap<DocKey, CreativeDocument>()
        val heroAssets = ConcurrentHashMap<String, String>()

        // The asset of each hero, found or made before the layout starts: the layout loop runs on the compute pool and
        // must not read or write the library.
        val heroIds = ConcurrentHashMap<Pair<String, AspectRatio>, String>()
        val storage = AssetLibraryStorage(
            store = assets,
            campaign = campaign,
            jobId = jobContext.jobId,
            generator = plan.generator
        ) { productId, shape -> prompts["$productId|$shape"] }
        val config = PipelineConfig(
            brand = brand.kit,
            assets = storage,
            output = DiscardingStorage,
            generator = RecordingGenerator(plan.generator, jobContext, providerService.secretValues()),
            heroMode = HeroMode.SINGLE,
            template = plan.template,
            formats = plan.formats,
            content = { product, locale, message ->
                campaignContent(
                    campaign = campaign,
                    product = product,
                    locale = locale,
                    message = message,
                    brandCopy = brand.kit.brand.adCopy
                ).withSplit(assets.splitPictures(campaign, product.id))
            },
            fonts = brand.fonts,
            tokens = brand.tokens,
            images = brand.images,
            heroRef = { productId, shape, _ ->
                heroIds.getValue(productId to shape).also { heroAssets.putIfAbsent(productId, it) }
            },
            events = { e -> onEvent(jobContext, campaign, e, prompts, documents) },
            heroSubjects = { hero -> heroSubjects.of(hero.image) }
        )

        val early = if (plan.step is DesignStep.Ask) {
            withContext(Dispatchers.Default) { prepareRun(plan.brief, config) }
        } else {
            null
        }

        val photographs = early?.let { withContext(Dispatchers.IO) { generatedPhotographs(it, storage) } }.orEmpty()
        val design = designed(jobContext, plan, photographs)
        val prepared = early ?: withContext(Dispatchers.Default) { prepareRun(plan.brief, config) }

        if (plan.formats.isNotEmpty())
            withContext(Dispatchers.IO) {
                prepared.heroes.forEach { (key, hero) ->
                    val (productId, shape) = key
                    heroIds[key] = hero.key?.let(storage::assetIdFor) ?: storage.placeholderAssetId(productId, shape, hero)
                }
            }

        val report = withContext(Dispatchers.Default) { finishRun(prepared, design.template) }

        if (report.legalFlags.isNotEmpty())
            throw ProductionStopped(legalMessage(report))

        if (documents.isEmpty() && report.failures.isNotEmpty())
            throw ProductionStopped(report.failures.first())

        val keys = productionImport.importRun(
            jobContext = jobContext,
            campaignId = campaign.id,
            runDocs = documents,
            heroAssets = heroAssets,
            report = report
        )
        jobContext.ensureActive()

        val keySuffix = if (keys.size == 1) "" else "s"
        jobContext.emit("stageStarted", "Reviewing ${keys.size} creative$keySuffix.", "review")
        val reviewed = reviewService.reviewKeys(campaign.id, keys)
        val blocking = reviewed.count { it.worst == Status.BLOCKING }

        val reviewedSuffix = if (reviewed.size == 1) "" else "s"
        jobContext.emit(
            type = "stageFinished",
            message = "Reviewed ${reviewed.size} creative$reviewedSuffix: $blocking to fix.",
            stage = "review",
            data = buildJsonObject {
                put("reviewed", reviewed.size)
                put("blocking", blocking)
            }
        )

        return buildJsonObject {
            put("runId", runId)
            put("built", documents.size)
            put("failed", report.failures.size)
            put("blocked", blocking)
            design.design?.let { put("design", studioJson.encodeToJsonElement(ProductionDesign.serializer(), it)) }
        }
    }

    /**
     * The design stage of [plan], with the [photographs] the production generated or found (by product id); while the
     * model is being asked, the campaign is marked as designing so that no other job asks for designs at the same time.
     */
    private suspend fun designed(
        jobContext: JobContext,
        plan: ProductionPlan,
        photographs: Map<String, String>
    ): DesignRun {
        val campaign = plan.campaign

        if (plan.step !is DesignStep.Ask)
            return designStage.runDesignStage(
                jobContext = jobContext,
                campaign = campaign,
                step = plan.step,
                template = plan.template,
                writer = plan.writer
            )

        designRegistry.register(campaign.id, jobContext.jobId)

        try {
            return designStage.runDesignStage(
                jobContext = jobContext,
                campaign = campaign,
                step = plan.step,
                template = plan.template,
                writer = plan.writer,
                photographs = photographs,
                locator = plan.locator,
                looker = plan.looker,
                lookMode = plan.lookMode
            )
        } finally {
            designRegistry.remove(campaign.id, jobContext.jobId)
        }
    }

    private fun onEvent(
        jobContext: JobContext,
        campaign: Campaign,
        e: PipelineEvent,
        prompts: ConcurrentHashMap<String, String>,
        documents: ConcurrentHashMap<DocKey, CreativeDocument>
    ) {
        when (e) {
            is PipelineEvent.HeroStarted -> prompts["${e.productId}|${e.shape}"] = e.prompt
            is PipelineEvent.CreativeDone -> {
                e.document?.let { documents[DocKey(e.productId, e.formatId, e.locale)] = it }
            }
            else -> {}
        }

        val forwarded = forwardPipelineEvent(
            e = e,
            campaign = campaign,
            heroOrigin = { productId -> campaign.media[productId]?.heroAssetId?.let(assets::get)?.provenance?.origin }
        ) { formats.find(it)?.name }
        jobContext.emit(forwarded.type, forwarded.message, forwarded.stage, forwarded.data)

        // The layout loop has no suspension point, so this is where a cancellation stops it.
        if (e is PipelineEvent.CreativeDone || e is PipelineEvent.CreativeFailed)
            jobContext.ensureActive()
    }

    private fun legalMessage(report: RunReport): String {
        val words = report.legalFlags.map { "\"${it.word}\" (${it.locale})" }.distinct().joinToString(", ")

        return "The run was stopped before anything was made: the copy contains prohibited words, $words. Reword it and run again."
    }
}

/**
 * The photograph of each product that this run generated or found from an earlier generation, as an asset id: what the
 * designer looks at when the product has no chosen photograph.
 */
private fun generatedPhotographs(prepared: PreparedRun, storage: AssetLibraryStorage): Map<String, String> =
    prepared.heroes.entries
        .filter { (key, hero) ->
            val (_, shape) = key

            shape == AspectRatio.SQUARE && (hero.source == HeroSource.GENERATED_NOW || hero.source == HeroSource.GENERATED_EARLIER)
        }
        .mapNotNull { (key, hero) ->
            val (productId, _) = key

            hero.key?.let(storage::assetIdFor)?.let { productId to it }
        }
        .toMap()
