package io.github.clacy44.creative.studio.render.preview

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.documentJson
import io.github.clacy44.creative.pipeline.document.validateDocument
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.utils.sha256Hex
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.invalid
import io.github.clacy44.creative.studio.api.layoutFailure
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.api.tooLarge
import io.github.clacy44.creative.studio.asset.model.AcceptRole
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.asset.plainBackdropImage
import io.github.clacy44.creative.studio.asset.requireFitsRole
import io.github.clacy44.creative.studio.asset.store.AssetStore
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.ProductMedia
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.catalog.store.FormatStore
import io.github.clacy44.creative.studio.design.library.LayoutChoice
import io.github.clacy44.creative.studio.design.store.templateDigest
import io.github.clacy44.creative.studio.document.DocumentBuilder
import io.github.clacy44.creative.studio.document.DocumentService
import io.github.clacy44.creative.studio.document.normalize
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.document.store.StampedDocument
import io.github.clacy44.creative.studio.production.ProductOnBackdrop
import io.github.clacy44.creative.studio.production.briefIssues
import io.github.clacy44.creative.studio.production.productCutOf
import io.github.clacy44.creative.studio.production.splitPictures
import io.github.clacy44.creative.studio.render.BrandRender
import io.github.clacy44.creative.studio.render.ByteLru
import io.github.clacy44.creative.studio.render.ComputeGate
import io.github.clacy44.creative.studio.render.MAX_OUTPUT_PIXELS
import io.github.clacy44.creative.studio.render.StudioRenderContexts
import io.github.clacy44.creative.studio.render.encodePng
import io.github.clacy44.creative.studio.render.scaleText
import java.awt.image.BufferedImage
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.ceil
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val PREVIEW_CACHE_BYTES = 64L * 1024 * 1024
private const val SURFACE_COLOR = "brand:surface"

/**
 * What an every-format preview reads before it draws: the campaign as saved, the candidate, the saved creative, the
 * size of the format and the digest of the layout the creative is built from ([layout] is "none" when no layout builds
 * it).
 */
private class EveryFormatInputs(
    val campaign: Campaign,
    val asset: Asset,
    val media: ProductMedia,
    val stamped: StampedDocument?,
    val needsPlainBackdrop: Boolean,
    val format: Format?,
    val layout: String
)

/**
 * A picture seen in the real layout before it is used. Nothing here saves anything: no campaign, document or asset is
 * written and no hook runs; the campaign with the candidate in place, and the plain backdrop a product without one
 * would get, exist only in memory while the picture is drawn.
 */
class PicturePreviewService(
    private val campaigns: CampaignStore,
    private val assets: AssetStore,
    private val documentService: DocumentService,
    private val documentBuilder: DocumentBuilder,
    private val formats: FormatStore,
    private val layoutChoice: LayoutChoice,
    private val renderContexts: StudioRenderContexts,
    private val computeGate: ComputeGate
) {

    private val pictures = ByteLru<PreviewPng>(PREVIEW_CACHE_BYTES) { it.png.size.toLong() }

    /** How many previews were drawn, for the tests. */
    val renders = AtomicInteger()

    /** How many previews came from the cache, for the tests. */
    val hits = AtomicInteger()

    /**
     * The creative [key] as "use for every format" would show it with the picture [assetId] in the role [role], at
     * [scale]: built from the campaign with the candidate in place, merged with the saved creative when there is one
     * (a fresh build when there is none), and drawn. A saved creative that no template built is drawn as it is. 422 when
     * the brief is incomplete, 400 when the picture cannot be that, 409 not_separate for a backdrop of a product that is
     * one photograph.
     */
    suspend fun everyFormat(
        campaignId: String,
        key: DocKey,
        assetId: String,
        role: AcceptRole,
        scale: Double
    ): PreviewPng = computeGate.computing(campaignId) {
        val started = TimeSource.Monotonic.markNow()
        val inputs = withContext(Dispatchers.IO) { readInputs(campaignId, key, assetId, role) }
        val brand = renderContexts.forBrand(inputs.campaign.brandId)

        val shown = inputs.campaign.copy(media = inputs.campaign.media + (key.productId to inputs.media))

        val split = if (inputs.needsPlainBackdrop)
            productCutOf(inputs.asset)?.let { ProductOnBackdrop(it, PLAIN_BACKDROP_REF) }
        else
            assets.splitPictures(shown, key.productId)

        // Everything the build reads is in the key: the campaign as saved, the creative as saved, the picture and where
        // it is placed, the size, the layout's own digest, the kit and the scale.
        val cacheKey = digest(
            campaignId,
            inputs.campaign.revision.toString(),
            inputs.campaign.updatedAt,
            key.toString(),
            inputs.stamped?.stamp?.revision.toString(),
            inputs.stamped?.stamp?.sha256 ?: "none",
            assetId,
            inputs.asset.file.toString(),
            inputs.asset.cutout.toString(),
            role.name,
            split.toString(),
            inputs.format.toString(),
            inputs.layout,
            brand.stamp.instance,
            brand.stamp.revision.toString(),
            brand.revision.toString(),
            scaleText(scale)
        )

        cached(cacheKey, started)?.let { return@computing it }

        val document = built(shown, key, inputs.stamped, split, brand)

        val context = if (inputs.needsPlainBackdrop)
            brand.context(key.locale).showingPlain(plainBackdropImage(resolveColor(SURFACE_COLOR, brand.tokens)))
        else
            brand.context(key.locale)

        val png = draw(document, context, scale, "The creative $key has problems and cannot be drawn.")

        stored(cacheKey, PreviewPng(png, showsOf(document, assetId), started.elapsedMs()))
    }

    /**
     * [request]'s document drawn as sent, at its scale and locale: it is never stored and never compared with the saved
     * creative. 400 when an image layer shows a picture of another brand kit than the campaign's, 422 with the problems when
     * it cannot be drawn and 413 when the picture would be too large.
     */
    suspend fun posted(campaignId: String, request: RenderDocumentRequest): PreviewPng =
        computeGate.computing(campaignId) {
            val started = TimeSource.Monotonic.markNow()
            val campaign = withContext(Dispatchers.IO) {
                campaigns.require(campaignId).also { requireOwnPictures(it, request.document) }
            }
            val brand = renderContexts.forBrand(campaign.brandId)

            val cacheKey = digest(
                documentJson.encodeToString(CreativeDocument.serializer(), request.document),
                request.locale,
                scaleText(request.scale),
                campaign.brandId,
                brand.stamp.instance,
                brand.stamp.revision.toString()
            )

            cached(cacheKey, started)?.let { return@computing it }

            val png = draw(request.document, brand.context(request.locale), request.scale, "This creative cannot be drawn.")

            stored(cacheKey, PreviewPng(png, PreviewShows.CANDIDATE, started.elapsedMs()))
        }

    /** Refuses an image layer of [document] whose picture belongs to another brand kit than the one of [campaign]. */
    private fun requireOwnPictures(campaign: Campaign, document: CreativeDocument) {
        for (layer in document.layers.filterIsInstance<Layer.Image>())
            if (assets.get(layer.asset)?.let { it.brandId != campaign.brandId } == true)
                throw badRequest("The picture belongs to another brand kit than the campaign's.")
    }

    /**
     * The campaign, the candidate and the saved creative of [key], checked: the brief is complete, the product is the
     * campaign's, the picture is of the campaign's brand and fits [role], and a backdrop has a product to stand behind.
     */
    private fun readInputs(campaignId: String, key: DocKey, assetId: String, role: AcceptRole): EveryFormatInputs {
        val campaign = campaigns.require(campaignId)
        val issues = briefIssues(campaign)

        if (issues.isNotEmpty())
            throw invalid("The creative brief is not complete, so nothing can be laid out yet.", issues)

        if (campaign.brief.products.none { it.id == key.productId })
            throw notFound("There is no product \"${key.productId}\" in this campaign.")

        val asset = assets.require(assetId)

        if (asset.brandId != campaign.brandId)
            throw badRequest("The asset belongs to another brand kit than the campaign.")

        requireFitsRole(role, asset)

        val media = mediaWithCandidate(campaign.media[key.productId] ?: ProductMedia(), role, asset.id)
        val withoutBackdrop = media.backdropAssetId?.let(assets::get) == null
        val stamped = documentService.readStamped(campaignId, key)

        return EveryFormatInputs(
            campaign = campaign,
            asset = asset,
            media = media,
            stamped = stamped,
            needsPlainBackdrop = role == AcceptRole.PRODUCT && withoutBackdrop,
            format = formats.find(key.formatId),
            layout = layoutDigest(campaign, stamped)
        )
    }

    /**
     * The digest of the template the creative is built from now, as the library gives it (a made layout edited or
     * replaced gives another), or "none" for a saved creative that no template built and that is drawn as it is. The
     * choice is the one DocumentBuilder.rebuiltDocument makes: the creative's own layout when it was chosen for it, else
     * the campaign's.
     */
    private fun layoutDigest(campaign: Campaign, stamped: StampedDocument?): String {
        val origin = stamped?.document?.origin

        if (stamped != null && origin == null)
            return "none"

        val chosen = origin?.takeIf { it.templateOverridden }?.templateId ?: campaign.templateId

        return templateDigest(layoutChoice.templateFor(chosen, campaign.brandId, allowCandidate = true))
    }

    /**
     * What the creative [key] is with [campaign] as it would be saved: the saved one built again from its template
     * ([stamped] with an origin), the saved one as it is (no template built it), or a fresh build when none is saved.
     */
    private suspend fun built(
        campaign: Campaign,
        key: DocKey,
        stamped: StampedDocument?,
        split: ProductOnBackdrop?,
        brand: BrandRender
    ): CreativeDocument {
        val current = stamped?.document

        val result = when {
            current == null -> freshBuilt(campaign, key, split, brand)
            current.origin == null -> BuildResult.Built(current)
            else -> documentBuilder.rebuiltDocument(
                campaign = campaign,
                key = key,
                current = current,
                allowCandidate = true,
                split = split
            )
        }

        return when (result) {
            is BuildResult.Failed -> throw layoutFailure(result.failure)
            is BuildResult.Built -> result.document
        }
    }

    /** What the template makes of the campaign for [key], normalized as a first build is. */
    private suspend fun freshBuilt(campaign: Campaign, key: DocKey, split: ProductOnBackdrop?, brand: BrandRender): BuildResult {
        val fresh = documentBuilder.freshDocument(
            campaign = campaign,
            key = key,
            templateId = campaign.templateId,
            allowCandidate = true,
            split = split
        )

        if (fresh !is BuildResult.Built)
            return fresh

        return BuildResult.Built(normalize(fresh.document, brand.context(key.locale)))
    }

    /** [document] drawn at [scale] as a PNG; [refusal] is the sentence of the 422 when it cannot be drawn. */
    private fun draw(document: CreativeDocument, context: RenderContext, scale: Double, refusal: String): ByteArray {
        val problems = validateDocument(document)

        if (problems.isNotEmpty())
            throw invalid(refusal, problems)

        requireSize(document.artboard.width * scale, document.artboard.height * scale)

        return encodePng(renderDocument(document, context, scale).image, fast = true)
    }

    private fun requireSize(width: Double, height: Double) {
        if (ceil(width).toLong() * ceil(height).toLong() > MAX_OUTPUT_PIXELS)
            throw tooLarge("That picture would be more than 16 megapixels.")
    }

    /** The preview kept under [cacheKey], with the time this call took, or null when there is none. */
    private fun cached(cacheKey: String, started: TimeMark): PreviewPng? {
        val kept = pictures.get(cacheKey) ?: return null
        hits.incrementAndGet()

        return PreviewPng(kept.png, kept.shows, started.elapsedMs())
    }

    private fun stored(cacheKey: String, preview: PreviewPng): PreviewPng {
        renders.incrementAndGet()
        pictures.put(cacheKey, preview)

        return preview
    }
}

private fun TimeMark.elapsedMs(): Long = elapsedNow().inWholeMilliseconds

/** [this] with [plain] answering for the plain backdrop's reference. */
private fun RenderContext.showingPlain(plain: BufferedImage) = RenderContext(
    tokens = tokens,
    fonts = fonts,
    images = images.withPlain(plain),
    locale = locale
)

/** The candidate when [document] draws the picture [assetId], else its own picture. */
private fun showsOf(document: CreativeDocument, assetId: String): PreviewShows {
    val drawn = document.layers.any { it is Layer.Image && it.asset == assetId }

    return if (drawn) PreviewShows.CANDIDATE else PreviewShows.OWN
}

private fun digest(vararg parts: String): String = sha256Hex(parts.joinToString("\u0000").toByteArray())
