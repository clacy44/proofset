package io.github.clacy44.creative.studio

import io.github.clacy44.creative.pipeline.generate.DesignLooker
import io.github.clacy44.creative.pipeline.generate.GeneratorName
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.LayoutWriter
import io.github.clacy44.creative.pipeline.generate.SubjectLocator
import io.github.clacy44.creative.pipeline.generate.chooseGenerator
import io.github.clacy44.creative.pipeline.generate.gemini.geminiLayoutWriter
import io.github.clacy44.creative.pipeline.generate.openai.openAiLayoutWriter
import io.github.clacy44.creative.pipeline.generate.photoroom.PhotoroomCall
import io.github.clacy44.creative.pipeline.model.BrandKit
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.brandTokens
import io.github.clacy44.creative.pipeline.template.plan.concept.SystemSpec
import io.github.clacy44.creative.pipeline.template.plan.concept.systemSpecs
import io.github.clacy44.creative.pipeline.template.plan.systemPlanIds
import io.github.clacy44.creative.pipeline.translate.Translator
import io.github.clacy44.creative.studio.activity.Activity
import io.github.clacy44.creative.studio.activity.JobFeed
import io.github.clacy44.creative.studio.activity.store.ActivityMarkStore
import io.github.clacy44.creative.studio.asset.store.AssetStore
import io.github.clacy44.creative.studio.asset.store.AssetUsage
import io.github.clacy44.creative.studio.brand.BrandKits
import io.github.clacy44.creative.studio.brand.store.BrandStore
import io.github.clacy44.creative.studio.campaign.CampaignChecks
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.campaign.store.CampaignViews
import io.github.clacy44.creative.studio.catalog.routes.CatalogSources
import io.github.clacy44.creative.studio.catalog.routes.defaultCatalogSources
import io.github.clacy44.creative.studio.catalog.store.FormatStore
import io.github.clacy44.creative.studio.delivery.Delivery
import io.github.clacy44.creative.studio.delivery.WebhookCall
import io.github.clacy44.creative.studio.delivery.WebhookSettings
import io.github.clacy44.creative.studio.design.DesignDescriptions
import io.github.clacy44.creative.studio.design.DesignRegistry
import io.github.clacy44.creative.studio.design.DesignStage
import io.github.clacy44.creative.studio.design.DesignSteps
import io.github.clacy44.creative.studio.design.layout.LayoutContexts
import io.github.clacy44.creative.studio.design.layout.LayoutDesign
import io.github.clacy44.creative.studio.design.layout.LayoutRoom
import io.github.clacy44.creative.studio.design.library.LayoutChoice
import io.github.clacy44.creative.studio.design.library.LayoutLibrary
import io.github.clacy44.creative.studio.design.picture.DesignPictures
import io.github.clacy44.creative.studio.design.picture.HeroSubjects
import io.github.clacy44.creative.studio.design.picture.SubjectStore
import io.github.clacy44.creative.studio.design.store.LayoutStore
import io.github.clacy44.creative.studio.document.DocKeys
import io.github.clacy44.creative.studio.document.DocumentBuilder
import io.github.clacy44.creative.studio.document.DocumentService
import io.github.clacy44.creative.studio.document.Propagation
import io.github.clacy44.creative.studio.document.store.DocumentStore
import io.github.clacy44.creative.studio.export.Exporter
import io.github.clacy44.creative.studio.export.store.ExportStore
import io.github.clacy44.creative.studio.font.FontInUse
import io.github.clacy44.creative.studio.font.FontLibrary
import io.github.clacy44.creative.studio.font.FontSettle
import io.github.clacy44.creative.studio.font.store.FontStore
import io.github.clacy44.creative.studio.job.JobRunner
import io.github.clacy44.creative.studio.job.store.JobStore
import io.github.clacy44.creative.studio.keys.KeyStore
import io.github.clacy44.creative.studio.keys.ProviderService
import io.github.clacy44.creative.studio.keys.redactConfigured
import io.github.clacy44.creative.studio.picture.HeroGeneration
import io.github.clacy44.creative.studio.picture.photoroom.PhotoroomCutout
import io.github.clacy44.creative.studio.picture.photoroom.PhotoroomSeparation
import io.github.clacy44.creative.studio.production.PipelineRunner
import io.github.clacy44.creative.studio.production.ProductionImport
import io.github.clacy44.creative.studio.render.ComputeGate
import io.github.clacy44.creative.studio.render.RenderService
import io.github.clacy44.creative.studio.render.StudioRenderContexts
import io.github.clacy44.creative.studio.render.preview.PicturePreviewService
import io.github.clacy44.creative.studio.review.ReviewService
import io.github.clacy44.creative.studio.review.store.ReviewStore
import io.github.clacy44.creative.studio.workspace.StorageStartException
import io.github.clacy44.creative.studio.workspace.Workspace
import io.github.clacy44.creative.studio.workspace.duringStart
import io.github.clacy44.creative.studio.workspace.fillFromBucket
import io.github.clacy44.creative.studio.workspace.openWorkspace
import kotlinx.coroutines.runBlocking

/**
 * The wiring of the running studio: the workspace and its stores and, as later parts add them, the job runner and
 * generator factory. [settings] holds the provider keys read at start; it is private so nothing can serialize or log it
 * by accident. [catalog] and [tokensFor] are the two points where the core reads the pipeline's renderer-side code
 * (templates, fonts and brand tokens); tests replace them.
 */
class StudioApp(
    val config: StudioConfig,
    settings: Map<String, String>,
    val workspace: Workspace = openWorkspace(config.workspace, settings),
    val catalog: CatalogSources = defaultCatalogSources(),
    val tokensFor: (kit: BrandKit, revision: Long) -> BrandTokens = { kit, revision -> brandTokens(kit, revision = revision) },
    val generatorFactory: (GeneratorName?, Map<String, String>) -> ImageGenerator = ::chooseGenerator,
    /**
     * Makes the writer of layout plans from the Gemini key, the model's name and the thinking level; tests replace it
     * with one over scripted replies.
     */
    layoutWriterFactory: (apiKey: String, model: String, thinking: String) -> LayoutWriter = ::geminiLayoutWriter,
    /**
     * Makes the locator of a product in a photograph from the Gemini key, the model's name (the layout writer's) and
     * the studio's test for a text that looks like a secret key; tests replace it with one over scripted replies. None
     * by default: openStudio passes the real one, so that a studio built with no factory (a test that names none) can
     * never ask a provider where a product is.
     */
    subjectLocatorFactory: ((apiKey: String, model: String, holdsKey: (String) -> Boolean) -> SubjectLocator)? = null,
    /**
     * Makes the looker at the finished pictures of a design from the Gemini key and the model's name (the layout
     * writer's); tests replace it with one over scripted replies. None by default: openStudio passes the real one, so
     * that a studio built with no factory (a test that names none) can never send a look.
     */
    designLookerFactory: ((apiKey: String, model: String) -> DesignLooker)? = null,
    /**
     * Makes the translator that writes a campaign's words in another language from the Gemini key and the model's name
     * (the layout writer's); tests replace it with one over scripted replies. None by default: openStudio passes the
     * real one, so that a studio built with no factory (a test that names none) can never ask a provider to write.
     */
    translatorFactory: ((apiKey: String, model: String) -> Translator)? = null,
    /**
     * Makes the writer of layout plans from the OpenAI key, the model's name and the reasoning effort, when the setting
     * LAYOUT_PROVIDER says openai; tests replace it with one over scripted replies.
     */
    openAiLayoutWriterFactory: (apiKey: String, model: String, thinking: String) -> LayoutWriter = ::openAiLayoutWriter,
    /**
     * Makes the looker at the finished pictures of a design from the OpenAI key and the model's name (the layout
     * writer's), when the setting LAYOUT_PROVIDER says openai; tests replace it with one over scripted replies. None by
     * default, as [designLookerFactory] is.
     */
    openAiDesignLookerFactory: ((apiKey: String, model: String) -> DesignLooker)? = null,
    /**
     * Where the provider keys can be saved and removed while the studio runs, and the one place that remembers every
     * key it has held; none for a studio whose keys are fixed ([settings] are then all there is, as in the tests).
     * [settings] is what the store read at start when there is one.
     */
    val keyStore: KeyStore? = null,
    /**
     * The ids of the design systems that a candidate of a new layout may carry (PlanSystem.kt); all of them in the
     * running studio. A campaign whose pictures or type rule a system out is offered none whatever this holds, and a
     * studio given an empty list asks for the plain concepts only: the tests that replay recorded answers do so.
     */
    val designSystems: List<String> = systemPlanIds,
    /**
     * The one place the delivery webhook is called from; tests replace it with one whose limits are short and whose waits
     * between tries are recorded.
     */
    val webhookCall: WebhookCall = WebhookCall(),
    /**
     * The one place a photograph is sent to Photoroom from; tests replace it with one that points at a server of this
     * machine.
     */
    val photoroomCall: PhotoroomCall = PhotoroomCall()
) {

    /** The studio's version: the jar manifest's, or "dev" when run from classes. */
    val version: String = StudioApp::class.java.`package`?.implementationVersion ?: "dev"

    /**
     * The design systems of the studio that [designSystems] names, in its order; an id with no system plan is left
     * out.
     */
    internal val designSystemSpecs: List<SystemSpec> by lazy {
        designSystems.mapNotNull { id -> systemSpecs.firstOrNull { it.id == id } }
    }

    val hooks = StudioHooks()

    /** The provider logic: which providers can be used, how each is made, and the keys the studio has held. */
    val providerService = ProviderService(
        settings,
        keyStore,
        generatorFactory,
        layoutWriterFactory,
        subjectLocatorFactory,
        designLookerFactory,
        translatorFactory,
        openAiLayoutWriterFactory,
        openAiDesignLookerFactory
    )

    /**
     * The delivery webhook, read from the settings file of [keyStore] now and changed only by the settings routes; its
     * key and the secret path of its address are held in [keyStore], so that every answer, event and error is cleaned of
     * them.
     */
    val webhookSettings = WebhookSettings(keyStore)

    /**
     * The one scrub for the folders of this machine (see [MachinePaths]): every answer, job event and kept reason
     * passes through it.
     */
    val machinePaths = MachinePaths.of(config, workingCopy = workspace.root, awsErrors = workspace.mirror != null)

    /**
     * Where the studio keeps what it saves: the S3 location ("s3://bucket/prefix") when the settings name a bucket,
     * else null (a folder on this computer). With a bucket, the folder is first made level with it, before any store
     * reads it; a bucket that cannot be used stops the start
     * ([StorageStartException]).
     */
    val storageLocation: String? = workspace.mirror?.also { fillFromBucket(workspace) }?.location

    val assets = AssetStore(workspace)
    val brands = BrandStore(workspace)
    val campaigns = CampaignStore(workspace)
    val documents = DocumentStore(workspace)
    val reviews = ReviewStore(workspace)

    /** The fonts people added, for the studio and for each brand kit. */
    val fontLibrary = FontLibrary(FontStore(workspace), brands)

    /** The jobs of the studio as short summaries, kept up to date by every save of the job store. */
    val jobFeed = JobFeed()
    val jobs = JobStore(workspace, onSaved = jobFeed::saved, onRemoved = jobFeed::removed)
    val exports = ExportStore(workspace)
    val formats = FormatStore(workspace)
    val layouts = LayoutStore(workspace)
    val subjects = SubjectStore(workspace)
    val assetUsage = AssetUsage(campaigns, brands, documents, formats)
    val campaignViews = CampaignViews(brands, documents, reviews, assets, exports)

    // The production part: what draws a brand's creatives, and what builds, saves and pictures them. They read the
    // stores above when called, never while the app is being constructed.
    val renderContexts = StudioRenderContexts(brands, assets, tokensFor, addedFonts = fontLibrary)

    /** The gate in front of the shared compute pool, which has the brand kit ready first. */
    val computeGate = ComputeGate(renderContexts, campaigns)

    /** The template for a layout id, with the refusals a person is owed. */
    val layoutChoice = LayoutChoice(layouts, campaignViews)

    /** Where the product is in a creative's single photograph, for the builds that draw it and the proof that judges them. */
    val heroSubjects = HeroSubjects(assets, subjects)

    /** The context a layout is made for and proved against, of a campaign. */
    val layoutContexts = LayoutContexts(campaigns, formats, campaignViews, renderContexts, assets, heroSubjects)

    /** The photographs the designer is shown, and the pictures a look is shown. */
    val designPictures = DesignPictures(renderContexts, assets, subjects)

    /** The key of a creative as its campaign spells it, and the key a request body names. */
    val docKeys = DocKeys(campaigns, campaignViews)

    /** What the template makes of a creative, built again from the campaign's words. */
    val documentBuilder = DocumentBuilder(formats, renderContexts, assets, layoutChoice, heroSubjects)

    val documentService = DocumentService(
        documents = documents,
        campaigns = campaigns,
        reviews = reviews,
        brands = brands,
        formats = formats,
        campaignViews = campaignViews,
        renderContexts = renderContexts,
        docKeys = docKeys,
        layoutChoice = layoutChoice,
        documentBuilder = documentBuilder,
        computeGate = computeGate,
        locks = workspace
    )

    val renderService = RenderService(
        campaigns,
        renderContexts,
        layoutChoice,
        documentBuilder,
        documentService,
        computeGate
    )

    /** Pictures seen in the real layout before they are used; nothing they do saves anything. */
    val picturePreviews = PicturePreviewService(
        campaigns = campaigns,
        assets = assets,
        documentService = documentService,
        documentBuilder = documentBuilder,
        formats = formats,
        layoutChoice = layoutChoice,
        renderContexts = renderContexts,
        computeGate = computeGate
    )

    /** The documents a production run made, saved under the campaign lock. */
    val productionImport = ProductionImport(
        campaigns = campaigns,
        assets = assets,
        documents = documents,
        renderContexts = renderContexts,
        documentService = documentService,
        documentBuilder = documentBuilder,
        locks = workspace
    )

    init {
        Propagation(
            hooks = hooks,
            campaigns = campaigns,
            campaignViews = campaignViews,
            renderContexts = renderContexts,
            documents = documents,
            documentService = documentService,
            locks = workspace
        ).install()
    }

    /** What taking an added font away, or adding one, does to what the kits and their creatives are drawn with. */
    val fontInUse = FontInUse(brands, campaigns, documents, renderContexts)

    /** What an added font that changes a kit's drawing does to that kit: its seal moves and the production code is told. */
    val fontSettle = FontSettle(brands, workspace, hooks)

    init {
        // A font whose add stopped before it was settled (the studio was closed meanwhile) is settled before any request.
        runBlocking { fontLibrary.settlePending(fontInUse::changedBy, fontSettle::settle) }
    }

    /**
     * Where every job (production, hero generation, export) is submitted; see JobRunner.submit. What a job records
     * passes through the scrub of the folders of this machine and then the removal of the configured keys, so that no
     * event, result or error holds a key whoever emitted it.
     */
    val jobRunner = workspace.duringStart {
        JobRunner(jobs, scrub = { scrubPaths(redactConfigured(it, providerService.secretValues())) })
    }

    /** Where jobs were started from, and which ended jobs the person has seen or cleared: one file, activity/marks.json. */
    val activityMarks = ActivityMarkStore(workspace)

    /** The activity feed: what the studio is working on and what ended lately, for every campaign. */
    val activity = Activity(
        feed = jobFeed,
        jobs = jobs,
        runner = jobRunner,
        campaigns = campaigns,
        marks = activityMarks
    )

    /** Exports: images, manifest and ZIP, as a job on [jobRunner]. */
    val exporter = Exporter(
        campaigns,
        documents,
        reviews,
        brands,
        exports,
        assets,
        renderContexts,
        workspace,
        machinePaths,
        jobRunner,
        computeGate,
        docKeys,
        documentService,
        renderService,
        hooks
    )

    /** The delivery of exports to the webhook: the rule for what may be sent, the ledger beside each export, and its view. */
    val delivery = Delivery(exports, reviews, workspace, jobRunner, webhookSettings, webhookCall, providerService)

    init {
        hooks.exportFinished = delivery::afterExport
    }

    init {
        // Opening the workspace brings an older one to today's rules, once; nothing a request does changes a file for
        // that reason. With a bucket these steps write to it, and a refusal stops the start with the reason (a
        // StorageStartException).
        workspace.duringStart {
            assets.open()
            brands.openAll().forEach {
                serverLog.info("Brought the brand kit {} to today's rules (an instance and a seal revision).", it)
            }

            // An export cut short by a restart leaves files that no record lists; nothing would ever show or remove
            // them.
            exports.removeIncomplete().forEach { serverLog.info("Removed the unfinished export folder {}", it) }
        }
    }

    /** What it takes to store one more made layout: whether there is a place, and which design may be removed. */
    private val layoutRoom = LayoutRoom(
        layouts = layouts,
        campaigns = campaigns,
        documents = documents,
        jobRunner = jobRunner
    )

    /** The made layouts: their catalog, and the import, accept, reject and delete of the routes. */
    val layoutLibrary = LayoutLibrary(
        layouts = layouts,
        campaigns = campaigns,
        brands = brands,
        campaignViews = campaignViews,
        layoutContexts = layoutContexts,
        room = layoutRoom,
        secretSource = providerService,
        machinePaths = machinePaths,
        locks = workspace
    )

    /** What a production does about the design of its campaign, decided before its job is queued. */
    internal val designSteps = DesignSteps(
        brands = brands,
        layouts = layouts,
        layoutLibrary = layoutLibrary,
        layoutChoice = layoutChoice,
        campaignViews = campaignViews,
        providerService = providerService,
        systemSpecs = { designSystemSpecs }
    )

    /** The designs as the API describes them. */
    internal val designDescriptions = DesignDescriptions(
        layouts = layouts,
        jobRunner = jobRunner,
        designSteps = designSteps,
        campaignViews = campaignViews,
        providerService = providerService
    )

    /** The campaigns whose design a production is making now, which no job that writes layouts may be queued beside. */
    val designRegistry = DesignRegistry(jobRunner)

    /** Layouts written by a model, as a job. */
    val layoutDesign = LayoutDesign(
        campaigns = campaigns,
        layouts = layouts,
        jobs = jobs,
        jobRunner = jobRunner,
        layoutLibrary = layoutLibrary,
        designRegistry = designRegistry,
        providerService = providerService,
        layoutContexts = layoutContexts,
        designSteps = designSteps,
        designPictures = designPictures,
        systemSpecs = { designSystemSpecs }
    )

    /** Reviews of the saved revision of a creative, and approvals. */
    val reviewService = ReviewService(
        computeGate = computeGate,
        campaigns = campaigns,
        locks = workspace,
        documents = documents,
        documentService = documentService,
        brands = brands,
        reviews = reviews,
        renderContexts = renderContexts,
        assets = assets
    )

    /** The design stage of a production: what the model is asked, what is adopted, and what stands in when none is. */
    internal val designStage = DesignStage(
        layoutDesign = layoutDesign,
        layoutLibrary = layoutLibrary,
        hooks = hooks,
        campaigns = campaigns,
        locks = workspace,
        secretSource = providerService,
        designDescriptions = designDescriptions,
        designSteps = designSteps,
        layoutContexts = layoutContexts,
        layoutChoice = layoutChoice,
        campaignViews = campaignViews
    )

    /**
     * A production run of a campaign through the pipeline's own prepareRun and finishRun (Pipeline.kt), as
     * a job.
     */
    val pipelineRunner = PipelineRunner(
        campaigns = campaigns,
        formats = formats,
        assets = assets,
        renderContexts = renderContexts,
        jobRunner = jobRunner,
        providerService = providerService,
        layoutChoice = layoutChoice,
        designSteps = designSteps,
        designStage = designStage,
        designRegistry = designRegistry,
        productionImport = productionImport,
        reviewService = reviewService,
        heroSubjects = heroSubjects
    )

    /** N hero image candidates from a provider, as a job. */
    val heroGeneration = HeroGeneration(campaigns, brands, assets, jobRunner, providerService)

    /** Cuts a picture out with Photoroom, only when a person asks. */
    val photoroomCutout = PhotoroomCutout(assets, providerService, photoroomCall)

    /** Separates a product's flat photograph in one job, with Photoroom only when the studio's own cut-out is refused. */
    val photoroomSeparation = PhotoroomSeparation(
        campaigns = campaigns,
        assets = assets,
        jobRunner = jobRunner,
        providerService = providerService,
        heroGeneration = heroGeneration,
        photoroom = photoroomCutout,
        renderContexts = renderContexts,
        hooks = hooks,
        locks = workspace,
        assetUsage = assetUsage
    )

    /** The checks and writes of a brand kit save. */
    val brandKits = BrandKits(
        assets = assets,
        catalog = catalog,
        config = config,
        formats = formats,
        brands = brands,
        workspace = workspace,
        campaigns = campaigns,
        campaignViews = campaignViews,
        addedFonts = fontLibrary,
        hooks = hooks
    )

    /** The checks of a campaign before it is saved. */
    val campaignChecks = CampaignChecks(
        campaignViews = campaignViews,
        brands = brands,
        formats = formats,
        catalog = catalog,
        layoutLibrary = layoutLibrary,
        assets = assets,
        providerService = providerService
    )

    /** [text] without the folders of this machine. */
    fun scrubPaths(text: String): String = machinePaths.hide(text)
}
