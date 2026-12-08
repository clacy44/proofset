package io.github.clacy44.creative.studio

import io.github.clacy44.creative.pipeline.generate.DesignLooker
import io.github.clacy44.creative.pipeline.generate.GEMINI_KEY_SETTING
import io.github.clacy44.creative.pipeline.generate.GeneratorName
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.LayoutWriter
import io.github.clacy44.creative.pipeline.generate.OPENAI_KEY_SETTING
import io.github.clacy44.creative.pipeline.generate.SubjectLocator
import io.github.clacy44.creative.pipeline.generate.chooseGenerator
import io.github.clacy44.creative.pipeline.generate.gemini.geminiLayoutWriter
import io.github.clacy44.creative.pipeline.model.BrandKit
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.brandTokens
import io.github.clacy44.creative.pipeline.template.plan.systemPlanIds
import io.github.clacy44.creative.pipeline.translate.Translator
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.asset.store.AssetStore
import io.github.clacy44.creative.studio.asset.store.AssetUsage
import io.github.clacy44.creative.studio.brand.model.BrandKitMeta
import io.github.clacy44.creative.studio.brand.store.BrandStore
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.campaign.store.CampaignViews
import io.github.clacy44.creative.studio.catalog.routes.CatalogSources
import io.github.clacy44.creative.studio.catalog.routes.defaultCatalogSources
import io.github.clacy44.creative.studio.catalog.store.FormatStore
import io.github.clacy44.creative.studio.design.layout.LAYOUT_LOOK_SETTING
import io.github.clacy44.creative.studio.design.layout.LookMode
import io.github.clacy44.creative.studio.design.layout.layoutLookMode
import io.github.clacy44.creative.studio.design.layout.layoutModelId
import io.github.clacy44.creative.studio.design.layout.layoutThinkingFor
import io.github.clacy44.creative.studio.design.layout.layoutThinkingNote
import io.github.clacy44.creative.studio.design.layout.layoutUnavailableNote
import io.github.clacy44.creative.studio.design.picture.SubjectStore
import io.github.clacy44.creative.studio.design.store.LayoutStore
import io.github.clacy44.creative.studio.document.DocumentService
import io.github.clacy44.creative.studio.document.Propagation
import io.github.clacy44.creative.studio.document.store.DocumentStore
import io.github.clacy44.creative.studio.export.Exporter
import io.github.clacy44.creative.studio.export.store.ExportStore
import io.github.clacy44.creative.studio.job.store.JobStore
import io.github.clacy44.creative.studio.keys.KeyStore
import io.github.clacy44.creative.studio.keys.ProviderKey
import io.github.clacy44.creative.studio.keys.holdsKey
import io.github.clacy44.creative.studio.keys.keyIn
import io.github.clacy44.creative.studio.keys.keyNow
import io.github.clacy44.creative.studio.keys.providers
import io.github.clacy44.creative.studio.keys.redactConfigured
import io.github.clacy44.creative.studio.picture.HeroGeneration
import io.github.clacy44.creative.studio.production.PipelineRunner
import io.github.clacy44.creative.studio.render.RenderService
import io.github.clacy44.creative.studio.render.StudioRenderContexts
import io.github.clacy44.creative.studio.review.ReviewService
import io.github.clacy44.creative.studio.review.store.ReviewStore
import io.github.clacy44.creative.studio.run.JobRunner
import io.github.clacy44.creative.studio.run.LayoutDesign
import io.github.clacy44.creative.studio.run.LayoutLibrary
import io.github.clacy44.creative.studio.store.Workspace
import io.github.clacy44.creative.studio.workspace.duringStart
import io.github.clacy44.creative.studio.workspace.fillFromBucket
import io.github.clacy44.creative.studio.workspace.openWorkspace
import java.nio.file.Path
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What a studio is started with: the [workspace] folder, the [port], the built front end [web] (null to serve the API
 * only) and the [examples] folder.
 */
data class StudioConfig(
    val workspace: Path,
    val port: Int,
    val web: Path?,
    val examples: Path
)

/**
 * Where the core routes tell the run lane that something changed. Both default to doing nothing; the lane that rebuilds
 * documents (Propagation, B.4) sets them at start. They are called after the change is saved and the campaign lock is
 * released, so a hook may take the lock itself.
 */
class StudioHooks {
    /**
     * A campaign was changed through the API: `before` is null for a new one. Copy, media, template and format changes
     * propagate from here.
     */
    var campaignSaved: suspend (before: Campaign?, after: Campaign) -> Unit = { _, _ -> }

    /** A brand kit was saved; a changed logo propagates from here. */
    var brandSaved: suspend (before: BrandKitMeta?, after: BrandKitMeta) -> Unit = { _, _ -> }

    /**
     * The brand's default button text or legal line (its adCopy) was changed by a save: the creatives of its campaigns
     * that use a default are rebuilt.
     */
    var brandCopyChanged: suspend (brandId: String) -> Unit = { }

    /**
     * The brand's colors or typography were changed by a save: the creatives of its campaigns are laid out again,
     * because the weight and width of what they draw are written into them.
     */
    var brandLookChanged: suspend (brandId: String) -> Unit = { }
}

/**
 * The wiring of the running studio: the workspace and its stores and, as later lanes add them, the job runner and
 * generator factory. [settings] holds the provider keys read at start; it is private so nothing can serialize or log it
 * by accident. [catalog] and [tokensFor] are the two points where the core reads the pipeline's renderer-side code
 * (templates, fonts and brand tokens); tests replace them.
 */
class StudioApp(
    val config: StudioConfig,
    private val settings: Map<String, String>,
    val workspace: Workspace = openWorkspace(config.workspace, settings),
    val catalog: CatalogSources = defaultCatalogSources(),
    val tokensFor: (kit: BrandKit, revision: Long) -> BrandTokens = { kit, revision -> brandTokens(kit, revision = revision) },
    private val generatorFactory: (GeneratorName?, Map<String, String>) -> ImageGenerator = ::chooseGenerator,
    /**
     * Makes the writer of layout plans from the Gemini key, the model's name and the thinking level; tests replace it
     * with one over scripted replies.
     */
    private val layoutWriterFactory: (apiKey: String, model: String, thinking: String) -> LayoutWriter = ::geminiLayoutWriter,
    /**
     * Makes the locator of a product in a photograph from the Gemini key, the model's name (the layout writer's) and
     * the studio's test for a text that looks like a secret key; tests replace it with one over scripted replies. None
     * by default: openStudio passes the real one, so that a studio built with no factory (a test that names none) can
     * never ask a provider where a product is.
     */
    private val subjectLocatorFactory: ((apiKey: String, model: String, holdsKey: (String) -> Boolean) -> SubjectLocator)? = null,
    /**
     * Makes the looker at the finished pictures of a design from the Gemini key and the model's name (the layout
     * writer's); tests replace it with one over scripted replies. None by default: openStudio passes the real one, so
     * that a studio built with no factory (a test that names none) can never send a look.
     */
    private val designLookerFactory: ((apiKey: String, model: String) -> DesignLooker)? = null,
    /**
     * Makes the translator that writes a campaign's words in another language from the Gemini key and the model's name
     * (the layout writer's); tests replace it with one over scripted replies. None by default: openStudio passes the
     * real one, so that a studio built with no factory (a test that names none) can never ask a provider to write.
     */
    private val translatorFactory: ((apiKey: String, model: String) -> Translator)? = null,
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
    val designSystems: List<String> = systemPlanIds
) {
    /** The studio's version: the jar manifest's, or "dev" when run from classes. */
    val version: String = StudioApp::class.java.`package`?.implementationVersion ?: "dev"

    val hooks = StudioHooks()

    /**
     * The one scrub for the folders of this machine (see [MachinePaths]): every answer, job event and kept reason
     * passes through it.
     */
    val machinePaths = MachinePaths.of(config, workingCopy = workspace.root, awsErrors = workspace.mirror != null)

    /**
     * Where the studio keeps what it saves: the S3 location ("s3://bucket/prefix") when the settings name a bucket,
     * else null (a folder on this computer). With a bucket, the folder is first made level with it, before any store
     * reads it; a bucket that cannot be used stops the start
     * ([io.github.clacy44.creative.studio.workspace.StorageStartException]).
     */
    val storageLocation: String? = workspace.mirror?.also { fillFromBucket(workspace) }?.location

    val assets = AssetStore(workspace)
    val brands = BrandStore(workspace)
    val campaigns = CampaignStore(workspace)
    val documents = DocumentStore(workspace)
    val reviews = ReviewStore(workspace)
    val jobs = JobStore(workspace)
    val exports = ExportStore(workspace)
    val formats = FormatStore(workspace)
    val layouts = LayoutStore(workspace)
    val subjects = SubjectStore(workspace)
    val assetUsage = AssetUsage(campaigns, brands, documents, formats)
    val campaignViews = CampaignViews(brands, documents, reviews, assets)

    // The run lane: what draws a brand's creatives, and what builds, saves and pictures them (B.4, D.4). They read the
    // stores above when called, never while the app is being constructed.
    val renderContexts = StudioRenderContexts(brands, assets, tokensFor)
    val documentService = DocumentService(this)
    val renderService = RenderService(this)
    init {
        Propagation(this).install()
    }

    /**
     * Where every job (production, hero generation, export) is submitted; see JobRunner.submit. What a job records
     * passes through the scrub of the folders of this machine and then the removal of the configured keys, so that no
     * event, result or error holds a key whoever emitted it.
     */
    val jobRunner = workspace.duringStart { JobRunner(jobs, scrub = { scrubPaths(redactConfigured(it, secretValues())) }) }

    /** G.4 exports: images, manifest and ZIP, as a job on [jobRunner]. */
    val exporter = Exporter(this)

    init {
        // Opening the workspace brings an older one to today's rules, once; nothing a request does changes a file for
        // that reason. With a bucket these steps write to it, and a refusal stops the start with the reason (a
        // StorageStartException).
        workspace.duringStart {
            assets.open()
            brands.openAll().forEach { serverLog.info("Brought the brand kit {} to today's rules (an instance and a seal revision).", it) }
            // An export cut short by a restart leaves files that no record lists; nothing would ever show or remove
            // them.
            exports.removeIncomplete().forEach { serverLog.info("Removed the unfinished export folder {}", it) }
        }
    }

    /**
     * E.2 and F.4: a production run of a campaign through the pipeline's own prepareRun and finishRun (Pipeline.kt), as
     * a job.
     */
    val pipelineRunner = PipelineRunner(this)

    /** H.1: N hero image candidates from a provider, as a job. */
    val heroGeneration = HeroGeneration(this)

    /** The made layouts: their catalog, and the import, accept, reject and delete of the routes. */
    val layoutLibrary = LayoutLibrary(this)

    /** Layouts written by a model, as a job. */
    val layoutDesign = LayoutDesign(this)

    /** D.5: reviews of the saved revision of a creative, and approvals. */
    val reviewService = ReviewService(this)

    /**
     * The image generator for [name], made by the pipeline's own chooseGenerator (null picks the first available:
     * Gemini, then OpenAI, then the placeholder). A provider whose key is not set is a 409 provider_unavailable, worded
     * as GET /api/providers words it.
     */
    fun generatorFor(name: GeneratorName?): ImageGenerator {
        if (name == GeneratorName.GEMINI || name == GeneratorName.OPENAI) {
            val info = providers(this).first { it.id == name.flag }
            if (!info.available) throw conflict("provider_unavailable", info.note)
        }
        // No provider named: the first one /api/providers says is available (a key that can be sent in a header, not
        // merely a non-blank one),
        // else the placeholder; the same rule for the page that lists the providers and for the run.
        val chosen = name ?: providers(this).firstOrNull { it.available && !it.isPlaceholder }
            ?.let { info -> GeneratorName.entries.first { it.flag == info.id } } ?: GeneratorName.PLACEHOLDER
        // One reading of the settings for the check and for the build: a key removed in between is a 409, never an
        // exception from the build.
        val snapshot = settingsNow()
        ProviderKey.entries.firstOrNull { it.id == chosen.flag }?.let { keyIn(snapshot, it) }
        return generatorFactory(chosen, snapshot)
    }

    /**
     * The writer of layout plans, on the Gemini key and the model that GET /api/providers names. A key that is not set,
     * or one that cannot be sent, or a model name that cannot go into a request, is a 409 provider_unavailable, worded
     * as the providers' own note words it.
     */
    fun layoutWriterFor(): LayoutWriter {
        val model = layoutModelId(this) ?: throw conflict("provider_unavailable", layoutUnavailableNote(this))
        val thinking = layoutThinkingFor(this) ?: throw conflict("provider_unavailable", layoutThinkingNote())
        return layoutWriterFactory(keyNow(ProviderKey.GEMINI), model, thinking)
    }

    /**
     * The locator of a product in a photograph, on the key and the model of the layout writer ([layoutModelId]): it
     * exists only where a layout writer does, so a server without a usable key, or a name for the model that cannot be
     * sent, has none, and neither has a studio built with no factory. The key check it is given is the one a brief is
     * held to ([holdsKey] with the configured keys). The designer asks for one when it makes layouts, and never for a
     * standard design or a kept one.
     */
    fun subjectLocatorFor(): SubjectLocator? {
        val factory = subjectLocatorFactory ?: return null
        val model = layoutModelId(this) ?: return null
        return factory(keyNow(ProviderKey.GEMINI), model) { holdsKey(it, secretValues()) }
    }

    /**
     * The translator, on the key and the model of the layout writer ([layoutModelId]). A key that is not set, or one
     * that cannot be sent, or a model name that cannot go into a request, is a 409 provider_unavailable, worded as the
     * providers' own note words it (as for [layoutWriterFor]); so is a studio built with no factory.
     */
    fun translatorFor(): Translator {
        val model = layoutModelId(this) ?: throw conflict("provider_unavailable", layoutUnavailableNote(this))
        val factory = translatorFactory ?: throw conflict("provider_unavailable", "This studio was not set up to write translations.")
        return factory(keyNow(ProviderKey.GEMINI), model)
    }

    /**
     * The looker at the finished pictures of a design, on the key and the model of the layout writer ([layoutModelId]):
     * it exists only where a layout writer does, so a server without a usable key, or a name for the model that cannot
     * be sent, has none, and neither has a studio built with no factory, nor one whose setting [LAYOUT_LOOK_SETTING]
     * says "off" (or a word that is not a mode). The designer asks for one when it makes layouts, and never for a
     * standard design or a kept one.
     */
    fun designLookerFor(): DesignLooker? {
        val factory = designLookerFactory ?: return null
        if (layoutLookMode(this) == LookMode.OFF) return null
        val model = layoutModelId(this) ?: return null
        return factory(keyNow(ProviderKey.GEMINI), model)
    }

    /**
     * Runs [block] on the shared compute pool once the brand kit of [campaignId] is ready ([warmKit]): the kit is
     * loaded (and the decode gate waited for) before a compute thread is taken, so requests that wait for the gate hold
     * no thread, and a cached picture is answered at once.
     */
    suspend fun <T> computing(campaignId: String, block: suspend CoroutineScope.() -> T): T {
        warmKit(campaignId)
        return withContext(Dispatchers.Default, block)
    }

    /**
     * Makes the brand kit of a campaign ready to draw with, waiting for the decode gate as a suspended coroutine rather
     * than on a thread.
     */
    suspend fun warmKit(campaignId: String) {
        renderContexts.warm(withContext(Dispatchers.IO) { campaigns.read(campaignId)?.brandId })
    }

    /** True when at least one provider that makes real pictures has its key set. */
    fun hasRealProvider(): Boolean = providers(this).any { it.available && !it.isPlaceholder }

    /** [text] without the folders of this machine. */
    fun scrubPaths(text: String): String = machinePaths.hide(text)

    /**
     * The values of every provider key this studio has held since it started (the ones set at start, and every one
     * saved here since, replaced or removed ones included), so that a message can have them removed. Never log or send
     * these.
     */
    fun secretValues(): List<String> =
        (listOf(GEMINI_KEY_SETTING, OPENAI_KEY_SETTING).mapNotNull { settings[it] } + keyStore?.held().orEmpty())
            .filter { it.isNotBlank() }
            .distinct()

    /**
     * The settings as they are now: the key store's current map when the studio has one, else the settings it was built
     * with. One call is one moment.
     */
    internal fun settingsNow(): Map<String, String> = keyStore?.current() ?: settings

    /** One setting by name (an API key, say), or null. Never log the value. */
    fun setting(name: String): String? = settingsNow()[name]
}
