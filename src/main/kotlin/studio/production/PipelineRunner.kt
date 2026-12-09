package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.PipelineConfig
import io.github.clacy44.creative.pipeline.PreparedRun
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.events.CreativeDone
import io.github.clacy44.creative.pipeline.events.CreativeFailed
import io.github.clacy44.creative.pipeline.events.HeroStarted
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
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.api.detailsOf
import io.github.clacy44.creative.studio.api.invalid
import io.github.clacy44.creative.studio.api.requireSlug
import io.github.clacy44.creative.studio.asset.AssetLibraryStorage
import io.github.clacy44.creative.studio.asset.model.AssetStatus
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.design.DesignRun
import io.github.clacy44.creative.studio.design.DesignStep
import io.github.clacy44.creative.studio.design.designChoiceOf
import io.github.clacy44.creative.studio.design.designStepFor
import io.github.clacy44.creative.studio.design.library.templateChosenFor
import io.github.clacy44.creative.studio.design.model.ProductionDesign
import io.github.clacy44.creative.studio.design.requireUsableDirection
import io.github.clacy44.creative.studio.design.runDesignStage
import io.github.clacy44.creative.studio.design.templateIdFor
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.job.JobContext
import io.github.clacy44.creative.studio.job.JobFailure
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.isActive
import io.github.clacy44.creative.studio.keys.addKeyHint
import io.github.clacy44.creative.studio.keys.parseProvider
import io.github.clacy44.creative.studio.picture.RecordingGenerator
import io.github.clacy44.creative.studio.picture.model.ProduceRequest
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
    val looker: DesignLooker?
)

/**
 * Production (E.2, F.4): [start] checks a request and queues a PRODUCE job whose body calls the pipeline's own
 * prepareRun and finishRun over the campaign's brief (run/BriefMapping.kt), with the campaign's template, formats, copy
 * (run/ContentMapping.kt) and the asset library as its Storage (run/AssetLibraryStorage.kt). A production that asks the
 * model for its design makes it between the two calls, once its pictures exist, so that the designer looks at every
 * photograph the creatives use. Every PipelineEvent becomes a job event (run/PipelineEventMapping.kt); the finished
 * documents are then imported under the campaign lock and reviewed (run/ProductionImport.kt, review/ReviewService.kt).
 * The run's own files (report.json, report.html, the pictures) are not kept: nothing reads them (the report's facts are
 * in the job, the creatives in their documents).
 */
class PipelineRunner(private val app: StudioApp) {
    private val lock = Any()

    /** The campaigns whose design a production is making now, by the id of that production's job. */
    private val designing = ConcurrentHashMap<String, String>()

    /**
     * True while a production that will ask the model for the design of [campaignId] is queued or running; an entry of
     * a job that ended or was cancelled before it started is ignored.
     */
    fun isDesigning(campaignId: String): Boolean = designing[campaignId]?.let { app.jobRunner
        .find(it)
        ?.status
        ?.isActive } == true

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
        synchronized(lock) {
            if (app.jobRunner.active(campaignId).any { it.kind == JobKind.PRODUCE }) {
                throw conflict(
                    "conflict",
                    "A production run of this campaign is already in progress; wait for it to finish or cancel it."
                )
            }
            if (plan.step is DesignStep.Ask && app.jobRunner.active(campaignId).any { it.kind == JobKind.DESIGN_LAYOUT }) {
                throw conflict("conflict", "Designs are being made for this campaign. Wait for that to finish, or cancel it, and produce again.")
            }
            val job = app.jobRunner.submit(JobKind.PRODUCE, campaignId, asJson) { jobContext -> produce(jobContext, plan) }
            // From the moment it is queued, so that layouts are not asked for while this production waits for its turn.
            if (plan.step is DesignStep.Ask) designing[campaignId] = job.id
            return job
        }
    }

    private suspend fun plan(campaignId: String, request: ProduceRequest, note: String?): ProductionPlan {
        val campaign = withContext(Dispatchers.IO) { app.campaigns.require(campaignId) }
        val issues = briefIssues(campaign)
        if (issues.isNotEmpty()) throw invalid(
            "The creative brief is not complete, so nothing can be produced yet.",
            issues
        )
        val productIds = request.productIds?.map { requireSlug("productIds", it) }
        productIds?.firstOrNull { id -> campaign.brief.products.none { it.id == id } }?.let { throw badRequest("There is no product \"$it\" in this campaign.") }
        if (productIds != null && productIds.isEmpty()) throw badRequest("Choose at least one product, or leave \"productIds\" out for all of them.")
        val formatIds = request.formatIds?.map { requireSlug("formatIds", it) } ?: campaign.formatIds
        formatIds.firstOrNull { it !in campaign.formatIds }?.let { throw badRequest("\"$it\" is not one of this campaign's formats.") }
        if (formatIds.isEmpty()) throw badRequest("Choose at least one format, or leave \"formatIds\" out for all of them.")
        // Decided from the campaign alone: the picture provider named below has no part in it, and no writer is built
        // unless the model will be asked.
        val step = app.designStepFor(campaign, designChoiceOf(request.design))
        val template = app.templateChosenFor(campaign, step.templateIdFor(campaign))
        val writer = (step as? DesignStep.Ask)?.let {
            it.direction?.let(app::requireUsableDirection)
            app.layoutWriterFor()
        }
        // Built here with the writer, not inside the running job: a key saved or removed while the job waits or runs
        // reaches none of the four.
        val locator = if (step is DesignStep.Ask) app.subjectLocatorFor() else null
        val looker = if (step is DesignStep.Ask) app.designLookerFor() else null
        app.renderContexts.forBrand(campaign.brandId) // 404 or 422 now, not in the middle of the job
        val name = request.provider?.let { parseProvider(it) }
        val generator = app.generatorFor(name)
        val inScope = campaign.brief.products.filter { productIds == null || it.id in productIds }
        // With no provider named and no key set, nothing could make a missing hero: say so now rather than fill the
        // creative with a stand-in.
        if (name == null && !app.hasRealProvider()) {
            val missing = inScope.filter { !hasHeroSource(campaign, it.id) }
            if (missing.isNotEmpty()) {
                throw conflict(
                    "no_hero_source",
                    "No hero picture exists for ${missing.joinToString(", ") { it.name }} and no image provider is set up. ${addKeyHint(app)}",
                    detailsOf("productIds", missing.map { it.id })
                )
            }
        }
        val brief = toBrief(campaign).copy(products = inScope)
        return ProductionPlan(
            campaign,
            brief,
            formatIds.map { id -> app.formats.find(id) ?: throw badRequest("There is no format \"$id\".") },
            template,
            generator,
            note,
            step,
            writer,
            locator,
            looker
        )
    }

    /**
     * True when the product has a real picture to use: a chosen hero that is not a stand-in, its product and backdrop
     * as two pictures, or a hero generated earlier for it.
     */
    private fun hasHeroSource(campaign: Campaign, productId: String): Boolean {
        val chosen = campaign.media[productId]?.heroAssetId?.let(app.assets::get)
        if (chosen != null && !chosen.provenance.placeholder) return true
        if (app.assets.splitPictures(campaign, productId) != null) return true
        return app.assets.all().any { it.brandId == campaign.brandId && it.provenance.pipelineKey?.startsWith("$productId/generated-") == true && it.status == AssetStatus.ACTIVE }
    }

    private suspend fun produce(jobContext: JobContext, plan: ProductionPlan): JsonObject {
        val runId = newId("run")
        val brand = app.renderContexts.forBrand(plan.campaign.brandId)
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
        val storage = AssetLibraryStorage(app.assets, campaign, jobContext.jobId, plan.generator) { productId, shape -> prompts["$productId|$shape"] }
        val config = PipelineConfig(
            brand = brand.kit, assets = storage, output = DiscardingStorage,
            generator = RecordingGenerator(plan.generator, jobContext, app.secretValues()), heroMode = HeroMode.SINGLE,
            template = plan.template, formats = plan.formats,
            content = { product, locale, message ->
                campaignContent(campaign, product, locale, message, brand.kit.brand.adCopy).withSplit(
                    app.assets.splitPictures(campaign, product.id)
                )
            },
            fonts = brand.fonts, tokens = brand.tokens, images = brand.images,
            heroRef = { productId, shape, _ ->
                heroIds.getValue(productId to shape).also { heroAssets.putIfAbsent(productId, it) }
            },
            events = { e -> onEvent(jobContext, campaign, e, prompts, documents) }
        )
        val early = if (plan.step is DesignStep.Ask) withContext(Dispatchers.Default) { prepareRun(plan.brief, config) } else null
        val photographs = early?.let { withContext(Dispatchers.IO) { generatedPhotographs(it, storage) } }.orEmpty()
        val design = designed(jobContext, plan, photographs)
        val prepared = early ?: withContext(Dispatchers.Default) { prepareRun(plan.brief, config) }
        if (plan.formats.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                prepared.heroes.forEach { (key, hero) ->
                    heroIds[key] = hero.key?.let(storage::assetIdFor)
                        ?: storage.placeholderAssetId(key.first, key.second, hero)
                }
            }
        }
        val report = withContext(Dispatchers.Default) { finishRun(prepared, design.template) }
        if (report.legalFlags.isNotEmpty()) throw ProductionStopped(legalMessage(report))
        if (documents.isEmpty() && report.failures.isNotEmpty()) throw ProductionStopped(report.failures.first())
        val keys = importRun(app, jobContext, campaign.id, documents, heroAssets, report)
        jobContext.ensureActive()
        jobContext.emit("stageStarted", "Reviewing ${keys.size} creative" + (if (keys.size == 1) "" else "s") + ".", "review")
        val reviewed = app.reviewService.reviewKeys(campaign.id, keys)
        val blocking = reviewed.count { it.worst == Status.BLOCKING }
        jobContext.emit(
            "stageFinished", "Reviewed ${reviewed.size} creative" + (if (reviewed.size == 1) "" else "s") + ": $blocking to fix.", "review",
            buildJsonObject { put("reviewed", reviewed.size); put("blocking", blocking) }
        )
        return buildJsonObject {
            put("runId", runId); put("built", documents.size); put("failed", report.failures.size); put(
                "blocked",
                blocking
            )
            design.design?.let { put("design", studioJson.encodeToJsonElement(ProductionDesign.serializer(), it)) }
        }
    }

    /**
     * The design stage of [plan], with the [photographs] the production generated or found (by product id); while the
     * model is being asked, the campaign is marked as designing so that no other job asks for designs at the same time.
     */
    private suspend fun designed(jobContext: JobContext, plan: ProductionPlan, photographs: Map<String, String>): DesignRun {
        val campaign = plan.campaign
        if (plan.step !is DesignStep.Ask) return app.runDesignStage(jobContext, campaign, plan.step, plan.template, plan.writer)
        designing[campaign.id] = jobContext.jobId
        try {
            return app.runDesignStage(
                jobContext,
                campaign,
                plan.step,
                plan.template,
                plan.writer,
                photographs,
                plan.locator,
                plan.looker
            )
        } finally {
            designing.remove(campaign.id, jobContext.jobId)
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
            is HeroStarted -> prompts["${e.productId}|${e.shape}"] = e.prompt
            is CreativeDone -> e.document?.let { documents[DocKey(e.productId, e.formatId, e.locale)] = it }
            else -> {}
        }
        val forwarded = forwardPipelineEvent(
            e,
            campaign,
            heroOrigin = { productId -> campaign.media[productId]?.heroAssetId?.let(app.assets::get)?.provenance?.origin }
        ) { app.formats.find(it)?.name }
        jobContext.emit(forwarded.type, forwarded.message, forwarded.stage, forwarded.data)
        // The layout loop has no suspension point, so this is where a cancellation stops it.
        if (e is CreativeDone || e is CreativeFailed) jobContext.ensureActive()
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
        .filter { (key, hero) -> key.second == AspectRatio.SQUARE && (hero.source == HeroSource.GENERATED_NOW || hero.source == HeroSource.GENERATED_EARLIER) }
        .mapNotNull { (key, hero) -> hero.key?.let(storage::assetIdFor)?.let { key.first to it } }
        .toMap()
