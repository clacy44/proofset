package io.github.clacy44.creative.studio.picture

import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.ReferenceImage
import io.github.clacy44.creative.pipeline.hero.PromptReference
import io.github.clacy44.creative.pipeline.hero.backdropCreative
import io.github.clacy44.creative.pipeline.hero.backdropPromptFrom
import io.github.clacy44.creative.pipeline.hero.fillPromptTemplate
import io.github.clacy44.creative.pipeline.hero.heroPromptFrom
import io.github.clacy44.creative.pipeline.hero.productAlonePromptFrom
import io.github.clacy44.creative.pipeline.hero.productCreative
import io.github.clacy44.creative.pipeline.model.AspectRatio
import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.cannotCutOut
import io.github.clacy44.creative.studio.api.invalid
import io.github.clacy44.creative.studio.api.missingBrandKit
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.api.requireAssetId
import io.github.clacy44.creative.studio.api.requireSlug
import io.github.clacy44.creative.studio.asset.image.ImageGate
import io.github.clacy44.creative.studio.asset.image.inspectImage
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.model.AssetStatus
import io.github.clacy44.creative.studio.asset.model.CutoutFacts
import io.github.clacy44.creative.studio.asset.model.Provenance
import io.github.clacy44.creative.studio.asset.store.AssetDraft
import io.github.clacy44.creative.studio.asset.store.AssetStore
import io.github.clacy44.creative.studio.brand.store.BrandStore
import io.github.clacy44.creative.studio.brand.store.suggestPalette
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.ProductMedia
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.job.JobContext
import io.github.clacy44.creative.studio.job.JobFailure
import io.github.clacy44.creative.studio.job.JobRunner
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.keys.ProviderService
import io.github.clacy44.creative.studio.keys.holdsKey
import io.github.clacy44.creative.studio.keys.parseProvider
import io.github.clacy44.creative.studio.picture.cutout.CutOutcome
import io.github.clacy44.creative.studio.picture.cutout.cutOutOriginal
import io.github.clacy44.creative.studio.picture.cutout.cutoutPicture
import io.github.clacy44.creative.studio.picture.model.GenerateHeroRequest
import io.github.clacy44.creative.studio.picture.model.PromptSuggestion
import io.github.clacy44.creative.studio.production.briefProblems
import io.github.clacy44.creative.studio.production.toBrief
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.workspace.nowIso
import java.awt.Color
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.imageio.ImageIO
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val MAX_AT_ONCE = 2
private const val MAX_COUNT = 4

/**
 * The frame a generated product picture is saved as having stood in: the cut-out's height is this share of the canvas
 * height...
 */
private const val PRODUCT_FRAME_HEIGHT = 0.66

/** ...unless that would make it wider than this share of the canvas width, when its width is this share; */
private const val PRODUCT_FRAME_WIDTH = 0.80

/** and its base stands at this share of the canvas height. */
private const val PRODUCT_FRAME_BASE = 0.86

/**
 * The standard frame of a generated product picture of [width] x [height] pixels for [shape]: where the product stood
 * in the frame is whatever the model happened to draw and means nothing, so the facts saved with the cut-out describe a
 * frame of the requested shape in which it is centered across, as tall as [PRODUCT_FRAME_HEIGHT] (or as wide as
 * [PRODUCT_FRAME_WIDTH] when it is wide) and standing on [PRODUCT_FRAME_BASE]. The canvas is in the cut-out's own
 * pixels, so the file is not scaled. [ground] is the color that was keyed out.
 */
private fun standardFrame(shape: AspectRatio, width: Int, height: Int, ground: String?): CutoutFacts {
    val aspect = shape.width.toDouble() / shape.height
    var canvasHeight = height / PRODUCT_FRAME_HEIGHT

    if (width > PRODUCT_FRAME_WIDTH * canvasHeight * aspect)
        canvasHeight = width / (PRODUCT_FRAME_WIDTH * aspect)

    val frameHeight = canvasHeight.roundToInt()
    val frameWidth = (canvasHeight * aspect).roundToInt()

    return CutoutFacts(
        canvasWidth = frameWidth,
        canvasHeight = frameHeight,
        x = ((frameWidth - width) / 2.0).roundToInt(),
        y = (PRODUCT_FRAME_BASE * frameHeight).roundToInt() - height,
        ground = ground
    )
}

/**
 * What a generated picture is for: a hero picture of a product, an empty backdrop behind a creative's words, or the
 * product alone on one flat color (which the studio removes, so the picture saved is a cut-out). [noun] is what a
 * picture is called in the job's sentences; [kind] and [label] give the candidate's asset kind and the word in its
 * name.
 */
private enum class Purpose(
    val word: String,
    val noun: String,
    val kind: AssetKind,
    val label: String
) {

    HERO(
        word = "hero",
        noun = "picture",
        kind = AssetKind.HERO,
        label = "hero"
    ),
    BACKGROUND(
        word = "background",
        noun = "backdrop",
        kind = AssetKind.BACKGROUND,
        label = "backdrop"
    ),
    PRODUCT(
        word = "product",
        noun = "product picture",
        kind = AssetKind.CUTOUT,
        label = "alone"
    ),
}

/**
 * A flat color the product alone may be drawn on: the studio removes it afterwards, so it must be one the product does
 * not use.
 */
private class KeyColor(
    val word: String,
    val hex: String
) {

    val rgb: Color = Color.decode(hex)

    /** The distance in RGB to the color [hexOther]. */
    fun distanceTo(hexOther: String): Double {
        val other = Color.decode(hexOther)
        return sqrt(sq(rgb.red - other.red) + sq(rgb.green - other.green) + sq(rgb.blue - other.blue))
    }

    private fun sq(value: Int) = (value * value).toDouble()
}

/** The colors a product is asked for on, in the order of preference when the product's own colors say nothing. */
private val keyColors = listOf(KeyColor("green", "#00B140"), KeyColor("blue", "#0047BB"), KeyColor("magenta", "#E6007E"))

/** The purpose a request names; left out it is a hero picture. */
private fun purposeOf(word: String?): Purpose {
    if (word == null)
        return Purpose.HERO

    val found = Purpose.entries.firstOrNull { it.word == word }

    return found ?: throw badRequest("The \"purpose\" must be hero, background or product.")
}

/** Every call failed, so the job fails with the provider's own message (never a key, never a stack trace). */
class GenerationFailed(message: String) : JobFailure(message)

/** What a generation will do, checked before the job is queued. */
private class GenerationPlan(
    val campaign: Campaign,
    val product: Product,
    val shape: AspectRatio,
    val count: Int,
    val generator: ImageGenerator,
    val creativePrompt: String,
    val prompt: String,
    val reference: Pair<String, ReferenceImage>?,
    logo: ReferenceImage?,
    val purpose: Purpose
) {

    /** The image sent with each call: the chosen photograph, else the brand's logo, else none. */
    val attached: ReferenceImage? = reference?.second ?: logo

    /** What a picture is called in this job's sentences, in lower case and with a capital. */
    val noun = purpose.noun
    val nounCapitalized = noun.replaceFirstChar { it.uppercase() }
}

/**
 * Hero image generation: a GENERATE_HERO job that asks a provider for [GenerateHeroRequest.count] pictures, at
 * most two at once, and saves each as a CANDIDATE asset the moment it arrives, so a cancelled job keeps what had
 * finished. The prompt is the pipeline's (hero/HeroPrompt.kt: [heroPromptFrom] of the creative part, which the person
 * may edit); the generator is the pipeline's (generate/Generators.kt chooseGenerator, through
 * [ProviderService.generatorFor]); the calls are the pipeline's generators' own. Every call is reported with a
 * providerCall event holding its real elapsed time.
 */
class HeroGeneration(
    private val campaigns: CampaignStore,
    private val brands: BrandStore,
    private val assets: AssetStore,
    private val jobRunner: JobRunner,
    private val providerService: ProviderService
) {

    /**
     * GET .../prompt: the creative part (the brand's prompt template filled in for the product) and the full prompt a
     * provider would be sent.
     */
    suspend fun prompt(
        campaignId: String,
        productId: String,
        shape: String,
        withReference: Boolean,
        purpose: String? = null,
        provider: String? = null
    ): PromptSuggestion {
        val kind = purposeOf(purpose)
        val campaign = campaigns.require(campaignId)
        val product = productOf(campaign, productId)
        val creative = defaultCreativePrompt(campaign, product, kind)
        val ratio = shapeOf(shape)

        // Only a provider that is named and takes a reference can be sent the brand's logo, so a request that names
        // none is asked for the prompt without one.
        val name = provider?.let { parseProvider(it) }
        val takesReference = name != null && try {
            providerService.generatorFor(name).usesReference
        } catch (_: ApiException) {
            false
        }

        val logo = if (!withReference && takesReference) kitLogo(campaign.brandId, kind) else null
        val key = if (kind == Purpose.PRODUCT) keyColorFor(campaign.media[productId], logo) else keyColors.first()
        val fullPrompt = promptFor(
            purpose = kind,
            creative = creative,
            shape = ratio,
            reference = referenceOf(withReference, logo),
            key = key
        )

        return PromptSuggestion(creative, fullPrompt)
    }

    /** Checks [request] and queues the job (400, 404, 409 provider_unavailable, 422). */
    suspend fun start(campaignId: String, request: GenerateHeroRequest): Job {
        val plan = plan(campaignId, request)
        val asJson = studioJson.encodeToJsonElement(GenerateHeroRequest.serializer(), request) as JsonObject
        return jobRunner.submit(JobKind.GENERATE_HERO, campaignId, asJson) { jobContext -> generate(jobContext, plan) }
    }

    /**
     * Asks [provider] for one backdrop drawn from the photograph [photoId] of [productId] (the same setting with the
     * product taken away) inside [jobContext]'s job, and answers the id of the candidate it saved. Every check of a
     * generation still applies: a complete brief, the brand, and a provider that takes a photograph.
     */
    internal suspend fun backdropFromPhoto(
        jobContext: JobContext,
        campaignId: String,
        productId: String,
        photoId: String,
        provider: String,
        shape: AspectRatio
    ): String {
        val request = GenerateHeroRequest(
            productId = productId,
            shape = shape.label,
            count = 1,
            provider = provider,
            referenceAssetId = photoId,
            purpose = Purpose.BACKGROUND.word
        )
        val made = generate(jobContext, plan(campaignId, request))

        return ((made["assetIds"] as JsonArray).first() as JsonPrimitive).content
    }

    private suspend fun plan(campaignId: String, request: GenerateHeroRequest): GenerationPlan {
        val campaign = campaigns.require(campaignId)
        val product = productOf(campaign, requireSlug("productId", request.productId))
        val shape = shapeOf(request.shape)

        if (request.count !in 1..MAX_COUNT)
            throw badRequest("The \"count\" must be 1 to $MAX_COUNT, but is ${request.count}.")

        val purpose = purposeOf(request.purpose)
        // The prompt is kept in the picture's provenance and sent to the provider: a typed key is refused here, as
        // every other typed text that goes to a provider is.
        request.creativePrompt?.let { typed ->
            if (holdsKey(typed, providerService.secretValues()))
                throw badRequest("The \"creativePrompt\" holds something that looks like a secret key.")
        }

        val generator = providerService.generatorFor(parseProvider(request.provider))

        if (purpose == Purpose.PRODUCT && generator.isPlaceholder)
            throw badRequest("The placeholder draws a pattern, not a product, so it cannot make the product alone. Choose an image provider.")

        val reference = request.referenceAssetId?.let { id ->
            if (!generator.usesReference)
                throw badRequest("${generator.id} makes the picture from the description alone and cannot use a reference photo. Leave the reference out, or choose a provider that takes one.")

            val assetId = requireAssetId(id, "referenceAssetId")
            val asset = assets.get(assetId) ?: throw notFound("There is no asset $id.")

            if (asset.brandId != campaign.brandId)
                throw badRequest("The reference photo belongs to another brand kit than the campaign.")

            id to ReferenceImage(assets.readOriginal(asset), asset.file.mediaType)
        }
        val typedCreative = request.creativePrompt
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val creative = typedCreative ?: defaultCreativePrompt(campaign, product, purpose)

        // With no photograph chosen, a provider that takes a reference is given the brand's logo to print on the
        // product's packaging.
        val logo = if (reference == null && generator.usesReference) kitLogo(campaign.brandId, purpose) else null
        val key = if (purpose == Purpose.PRODUCT) keyColorFor(campaign.media[product.id], logo) else keyColors.first()
        val prompt = promptFor(
            purpose = purpose,
            creative = creative,
            shape = shape,
            reference = referenceOf(reference != null, logo),
            key = key
        )

        return GenerationPlan(
            campaign = campaign,
            product = product,
            shape = shape,
            count = request.count,
            generator = generator,
            creativePrompt = creative,
            prompt = prompt,
            reference = reference,
            logo = logo,
            purpose = purpose
        )
    }

    private fun referenceOf(photo: Boolean, logo: ReferenceImage?): PromptReference = when {
        photo -> PromptReference.PHOTO
        logo != null -> PromptReference.LOGO
        else -> PromptReference.NONE
    }

    private fun promptFor(
        purpose: Purpose,
        creative: String,
        shape: AspectRatio,
        reference: PromptReference,
        key: KeyColor
    ): String = when (purpose) {
        Purpose.HERO -> heroPromptFrom(creative, shape, reference)
        // A backdrop has no product to print the logo on, so only a photograph changes its prompt.
        Purpose.BACKGROUND -> backdropPromptFrom(creative, shape, reference == PromptReference.PHOTO)
        Purpose.PRODUCT -> productAlonePromptFrom(
            creative = creative,
            colorWord = key.word,
            colorHex = key.hex,
            reference = reference
        )
    }

    /**
     * The brand kit's primary logo as a reference image for a [purpose] that shows a product; null for a backdrop, or
     * when the kit has no readable logo.
     */
    private fun kitLogo(brandId: String, purpose: Purpose): ReferenceImage? {
        if (purpose == Purpose.BACKGROUND)
            return null

        val logoAssetId = brands.readMeta(brandId)
            ?.logoAssets
            ?.get(LogoVariant.PRIMARY)
        val asset = logoAssetId?.let { assets.get(it) } ?: return null

        return try {
            ReferenceImage(assets.readOriginal(asset), asset.file.mediaType)
        } catch (_: IOException) {
            null
        }
    }

    /**
     * The color the product is asked for on: of green, blue and magenta the one furthest from every color of the
     * product's own picture (the reference photograph, else the hero) and of the [logo] when the brand's logo is the
     * reference, which is printed on the product, so that removing the color cannot take part of the product; green
     * when there is no picture.
     */
    private suspend fun keyColorFor(media: ProductMedia?, logo: ReferenceImage? = null): KeyColor {
        val pictureId = media?.referenceAssetId ?: media?.heroAssetId
        val picture = pictureId
            ?.let { assets.get(it) }
            ?.let { asset -> ImageGate.decodingOffThread { ImageIO.read(assets.originalPath(asset).toFile()) } }
        val mark = logo?.let { ImageGate.decodingOffThread { ImageIO.read(ByteArrayInputStream(it.bytes)) } }
        val palette = listOfNotNull(picture, mark).flatMap { suggestPalette(image = it, k = 5) }

        if (palette.isEmpty())
            return keyColors.first()

        return keyColors.maxBy { key -> palette.minOf { key.distanceTo(it) } }
    }

    private fun productOf(campaign: Campaign, productId: String): Product {
        val found = campaign.brief.products.firstOrNull { it.id == productId }

        return found ?: throw notFound("There is no product \"$productId\" in this campaign.")
    }

    private fun shapeOf(label: String): AspectRatio {
        val found = AspectRatio.entries.firstOrNull { it.label == label }

        return found ?: throw badRequest("The \"shape\" must be 1:1, 9:16 or 16:9, but is \"${label.take(20)}\".")
    }

    private fun defaultCreativePrompt(campaign: Campaign, product: Product, purpose: Purpose = Purpose.HERO): String {
        val brand = brands.readBrand(campaign.brandId) ?: throw missingBrandKit(campaign.brandId)
        val problems = briefProblems(campaign)

        if (problems.isNotEmpty())
            throw invalid("The creative brief is not complete, so no prompt can be written yet.", problems)

        return when (purpose) {
            Purpose.BACKGROUND -> backdropCreative(product, toBrief(campaign), brand)
            Purpose.PRODUCT -> productCreative(product)
            Purpose.HERO -> fillPromptTemplate(product, toBrief(campaign), brand)
        }
    }

    private suspend fun generate(jobContext: JobContext, plan: GenerationPlan): JsonObject {
        val generator = RecordingGenerator(plan.generator, jobContext, providerService.secretValues())

        // The placeholder draws the same picture every time, so asking it more than once would only make copies.
        val calls = if (plan.generator.isPlaceholder) 1 else plan.count
        val started = TimeSource.Monotonic.markNow()
        val plural = if (calls == 1) "" else "s"
        val target = "${plan.product.name} (${plan.shape.label})"
        val startedData = buildJsonObject {
            put("count", calls)
            put("provider", plan.generator.id)
            plan.generator.model?.let { put("model", it) }
        }
        jobContext.emit(
            type = "stageStarted",
            message = "Asking ${plan.generator.id} for $calls ${plan.noun}$plural of $target.",
            stage = "generate",
            data = startedData
        )

        if (calls < plan.count)
            jobContext.emit("warning", "The placeholder draws the same picture every time, so one is made instead of ${plan.count}.", "generate")

        val promptData = buildJsonObject {
            put("productId", plan.product.id)
            put("shape", plan.shape.label)
            put("generator", plan.generator.id)
            put("prompt", plan.prompt)
            put("withReference", plan.attached != null)

            if (plan.purpose != Purpose.HERO)
                put("purpose", plan.purpose.word)
        }
        jobContext.emit(
            type = "heroStarted",
            message = "The prompt is ready.",
            stage = "generate",
            data = promptData
        )

        val limit = Semaphore(MAX_AT_ONCE)
        val failures = AtomicInteger()
        val lastFailure = AtomicReference<String>()
        val saved = coroutineScope {
            (1..calls).map { index ->
                async(Dispatchers.IO) {
                    limit.withPermit {
                        jobContext.ensureActive()

                        try {
                            val callStarted = TimeSource.Monotonic.markNow()
                            val bytes = generator.generate(plan.prompt, plan.shape, plan.attached)
                            val callMs = callStarted.elapsedNow().inWholeMilliseconds
                            save(jobContext, plan, bytes, index, calls, callMs)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            val apiMessage = (e as? ApiException)?.message
                            val reason = apiMessage ?: providerFailureMessage(plan.generator, e, providerService.secretValues())
                            failures.incrementAndGet()
                            lastFailure.set(reason)
                            jobContext.emit(
                                type = "warning",
                                message = "${plan.nounCapitalized} $index of $calls was not made: $reason",
                                stage = "generate",
                                data = buildJsonObject { put("index", index) }
                            )

                            null
                        }
                    }
                }
            }.awaitAll().filterNotNull()
        }

        if (saved.isEmpty())
            throw GenerationFailed(lastFailure.get() ?: "No ${plan.noun} was made.")

        val madePlural = if (saved.size == 1) "" else "s"
        val elapsedMs = started.elapsedNow().inWholeMilliseconds
        jobContext.emit("stageFinished", "Made ${saved.size} candidate$madePlural in $elapsedMs ms.", "generate")

        return buildJsonObject { put("assetIds", buildJsonArray { saved.forEach { add(JsonPrimitive(it)) } }) }
    }

    /**
     * Saves one picture as a CANDIDATE asset (a hero picture, a backdrop, or a product's cut-out) with its whole
     * provenance, and announces it. A product alone is saved as the cut-out of what the provider drew, with the facts
     * of a standard frame ([standardFrame]), not of where the model drew it; a picture that cannot be cut out is not
     * saved and the call fails with the sentence that says why. Returns the asset id.
     */
    private suspend fun save(
        jobContext: JobContext,
        plan: GenerationPlan,
        bytes: ByteArray,
        index: Int,
        calls: Int,
        callMs: Long
    ): String {
        val keyed = if (plan.purpose == Purpose.PRODUCT) {
            when (val outcome = withContext(Dispatchers.IO) { cutOutOriginal(bytes) }) {
                is CutOutcome.CutOut -> outcome
                is CutOutcome.NotCut -> throw cannotCutOut(outcome.sentence)
            }
        } else {
            null
        }

        val image = withContext(Dispatchers.IO) { keyed?.cutoutPicture() ?: inspectImage(bytes) }

        val provenance = Provenance(
            origin = AssetOrigin.GENERATED,
            derivedFrom = listOfNotNull(plan.reference?.first),
            provider = plan.generator.id,
            model = plan.generator.model,
            prompt = plan.prompt,
            creativePrompt = plan.creativePrompt,
            shape = plan.shape.label,
            jobId = jobContext.jobId,
            placeholder = plan.generator.isPlaceholder,
            durationMs = callMs,
            createdAt = nowIso()
        )
        val name = "${plan.product.name} ${plan.purpose.label} (${plan.shape.label}) candidate $index"
        val frame = keyed?.let {
            standardFrame(
                shape = plan.shape,
                width = it.cutout.width,
                height = it.cutout.height,
                ground = it.facts.ground
            )
        }
        val draft = AssetDraft(
            name = name,
            kind = plan.purpose.kind,
            brandId = plan.campaign.brandId,
            campaignId = plan.campaign.id,
            productId = plan.product.id,
            status = AssetStatus.CANDIDATE,
            fileName = "candidate-${jobContext.jobId}-$index.${image.extension}",
            cutout = frame
        )
        val asset = withContext(Dispatchers.IO) { assets.create(draft, image, provenance) }

        val savedData = buildJsonObject {
            put("assetId", asset.id)
            put("index", index)
            put("productId", plan.product.id)
            put("shape", plan.shape.label)
            put("placeholder", asset.provenance.placeholder)
        }
        jobContext.emit(
            type = "candidateSaved",
            message = "${plan.nounCapitalized} $index of $calls is saved as a candidate.",
            stage = "generate",
            data = savedData
        )

        return asset.id
    }
}
