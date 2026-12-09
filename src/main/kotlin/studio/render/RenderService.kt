package io.github.clacy44.creative.studio.render

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.documentJson
import io.github.clacy44.creative.pipeline.document.validateDocument
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.LayerMetrics
import io.github.clacy44.creative.pipeline.render.TextMetrics
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.render.renderLayer
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.utils.sha256Hex
import io.github.clacy44.creative.studio.api.invalid
import io.github.clacy44.creative.studio.api.layoutFailure
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.api.tooLarge
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.design.library.LayoutChoice
import io.github.clacy44.creative.studio.document.DocumentBuilder
import io.github.clacy44.creative.studio.document.DocumentService
import io.github.clacy44.creative.studio.document.model.RenderLayerRequest
import io.github.clacy44.creative.studio.document.normalize
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.production.briefIssues
import io.github.clacy44.creative.studio.review.BrandStamp
import io.github.clacy44.creative.studio.studioJson
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** G.3: output of at most 16 megapixels (16 x 2^20 pixels, so a 4096 x 4096 artboard is just allowed at scale 1). */
const val MAX_OUTPUT_PIXELS = 16L * 1024 * 1024

private const val SPRITE_CACHE_BYTES = 200L * 1024 * 1024
private const val PNG_CACHE_BYTES = 96L * 1024 * 1024

/** One sprite as answered: the PNG, the metrics for X-Layer-Metrics (base64url of the JSON) and the time spent. */
class SpriteAnswer(
    val png: ByteArray,
    val metricsHeader: String,
    val renderMs: Long
)

/** A rendered creative; [png] is null when the caller already has this [etag]. */
class DocumentPng(
    val etag: String,
    val png: ByteArray?
)

private class CachedSprite(
    val png: ByteArray,
    val metricsHeader: String
)

/** A creative drawn for export: the [fileName] to give it and its [bytes]. */
data class ExportedFile(
    val fileName: String,
    val bytes: ByteArray
) {

    override fun equals(other: Any?): Boolean {
        if (this === other)
            return true

        if (other !is ExportedFile)
            return false

        return fileName == other.fileName && bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int = 31 * fileName.hashCode() + bytes.contentHashCode()
}

/** Pictures of documents and layers: render.png, the download, the editor's sprites (D.4) and the layout preview. */
class RenderService(
    private val campaigns: CampaignStore,
    private val renderContexts: StudioRenderContexts,
    private val layoutChoice: LayoutChoice,
    private val documentBuilder: DocumentBuilder,
    private val documentService: DocumentService,
    private val computeGate: ComputeGate
) {

    private val sprites = ByteLru<CachedSprite>(SPRITE_CACHE_BYTES) { it.png.size.toLong() }
    private val pages = ByteLru<ByteArray>(PNG_CACHE_BYTES) { it.size.toLong() }

    /** How many sprites were drawn and how many came from the cache, for the tests. */
    val spriteRenders = AtomicInteger()
    val spriteHits = AtomicInteger()

    /** The saved creative at [scale], or 304-style "no body" when [ifNoneMatch] already names this revision. */
    suspend fun documentPng(
        campaignId: String,
        key: DocKey,
        scale: Double,
        ifNoneMatch: String?
    ): DocumentPng = computeGate.computing(campaignId) {
        val campaign = campaigns.require(campaignId)

        // The document and the hash of its bytes come from one read, and the kit is taken once: the picture is drawn
        // from these and the validator says exactly these. A creative deleted and built again with other words is at
        // revision 1 once more, and a kit made again under the same id is at revision 0 once more, so the revision
        // numbers alone would name two different pictures.
        val (document, stamp) = documentService.readStamped(campaignId, key)
            ?: throw notFound("There is no creative $key in campaign $campaignId; build it first.")
        val brand = renderContexts.forBrand(campaign.brandId)
        val etag = pictureEtag(
            revision = document.revision,
            documentHash = stamp.sha256,
            brand = brand.stamp,
            scale = scale
        )

        if (ifNoneMatch != null && matches(ifNoneMatch, etag))
            return@computing DocumentPng(etag = etag, png = null)

        val cacheKey = "$campaignId/$key|$etag"
        pages.get(cacheKey)?.let { return@computing DocumentPng(etag, it) }

        val png = encodePng(drawn(document, key, scale, brand), fast = true)
        pages.put(cacheKey, png)

        DocumentPng(etag, png)
    }

    /** G.4: the creative at export size from the saved revision; the file name and the bytes. */
    suspend fun download(
        campaignId: String,
        key: DocKey,
        jpeg: Boolean
    ): ExportedFile = computeGate.computing(campaignId) {
        val campaign = campaigns.require(campaignId)

        exportCreative(
            campaign = campaign,
            key = key,
            document = documentService.requireDocument(campaignId, key),
            jpeg = jpeg
        )
    }

    /**
     * G.4: [document] (the saved revision the caller holds) at scale 1 with the default PNG compression, or flattened
     * on white as a JPEG at 0.92; the file name and the bytes. A transparent PNG stays transparent only where the
     * document draws no background.
     */
    suspend fun exportCreative(
        campaign: Campaign,
        key: DocKey,
        document: CreativeDocument,
        jpeg: Boolean,
        brand: BrandRender? = null
    ): ExportedFile {
        val image = drawn(
            document = document,
            key = key,
            scale = 1.0,
            brand = brand ?: renderContexts.forBrand(campaign.brandId)
        )
        val bytes = if (jpeg) encodeJpeg(image) else encodePng(image)
        val fileName = exportFileName(
            campaignId = campaign.id,
            key = key,
            width = document.artboard.width,
            height = document.artboard.height,
            jpeg = jpeg
        )

        return ExportedFile(fileName, bytes)
    }

    /**
     * "Compare layouts": what the creative would look like built now (and with [templateId] when given), saved or not.
     */
    suspend fun preview(
        campaignId: String,
        key: DocKey,
        templateId: String?,
        scale: Double
    ): ByteArray = computeGate.computing(campaignId) {
        // The reads run on IO: this block is on Default, where a blocked thread would stall other work.
        val (campaign, current) = withContext(Dispatchers.IO) {
            val campaign = campaigns.require(campaignId)
            val issues = briefIssues(campaign)

            if (issues.isNotEmpty())
                throw invalid("The creative brief is not complete, so nothing can be laid out yet.", issues)

            templateId?.let { layoutChoice.templateChosenFor(campaign = campaign, id = it, allowCandidate = true) }
            campaign to documentService.readDocument(campaignId, key)
        }

        val result = when {
            current?.origin != null -> documentBuilder.rebuiltDocument(
                campaign = campaign,
                key = key,
                current = current,
                templateId = templateId,
                allowCandidate = true
            )
            else -> documentBuilder.freshDocument(
                campaign = campaign,
                key = key,
                templateId = templateId ?: campaign.templateId,
                allowCandidate = true
            ).let { fresh ->
                if (fresh is BuildResult.Built) {
                    val brand = renderContexts.forBrand(campaign.brandId)
                    BuildResult.Built(normalize(fresh.document, brand.context(key.locale)))
                } else
                    fresh
            }
        }

        when (result) {
            is BuildResult.Failed -> throw layoutFailure(result.failure)
            is BuildResult.Built -> {
                val brand = renderContexts.forBrand(campaign.brandId)
                encodePng(drawn(result.document, key, scale, brand), fast = true)
            }
        }
    }

    private fun drawn(
        document: CreativeDocument,
        key: DocKey,
        scale: Double,
        brand: BrandRender
    ) = run {
        val problems = validateDocument(document)

        if (problems.isNotEmpty())
            throw invalid("The creative $key has problems and cannot be drawn.", problems)

        requireSize(document.artboard.width * scale, document.artboard.height * scale)

        renderDocument(document, brand.context(key.locale), scale).image
    }

    /**
     * D.4: one layer, as the client has it, drawn alone on transparent. A group has no picture (null). The layer is
     * checked as it would be inside a document, so a bad color is a 422 and never an exception from the renderer.
     */
    suspend fun sprite(
        campaignId: String,
        request: RenderLayerRequest
    ): SpriteAnswer? = computeGate.computing(campaignId) {
        val started = System.nanoTime()
        val campaign = campaigns.require(campaignId)
        checkLayerAlone(request.layer, request)

        if (request.layer is Layer.Group)
            return@computing null

        val brand = renderContexts.forBrand(campaign.brandId)
        val cacheKey = spriteKey(request, campaign.brandId, brand.stamp)
        sprites.get(cacheKey)?.let {
            spriteHits.incrementAndGet()
            return@computing SpriteAnswer(it.png, it.metricsHeader, elapsedMs(started))
        }

        val renderContext = brand.context(request.locale)
        val box = measureLayer(request.layer, renderContext).sprite
        requireSize(box.width * request.scale, box.height * request.scale)

        val sprite = renderLayer(request.layer, renderContext, request.scale) ?: return@computing null
        spriteRenders.incrementAndGet()

        val entry = CachedSprite(encodePng(sprite.image, fast = true), metricsHeader(sprite.metrics))
        sprites.put(cacheKey, entry)

        SpriteAnswer(entry.png, entry.metricsHeader, elapsedMs(started))
    }

    private fun checkLayerAlone(layer: Layer, request: RenderLayerRequest) {
        // A member of a group is checked beside a stand-in for the group, because a groupId must name a group of the
        // document.
        val stand = layer.groupId?.let { Layer.Group(id = it, name = it, x = 0.0, y = 0.0, width = 1.0, height = 1.0) }
        val alone = CreativeDocument(artboard = request.artboard, layers = listOfNotNull(stand, layer))
        val problems = validateDocument(alone)

        if (problems.isNotEmpty())
            throw invalid("This layer cannot be drawn.", problems)
    }

    private fun requireSize(width: Double, height: Double) {
        if (ceil(width).toLong() * ceil(height).toLong() > MAX_OUTPUT_PIXELS)
            throw tooLarge("That picture would be more than 16 megapixels.")
    }

    private fun spriteKey(request: RenderLayerRequest, brandId: String, brand: BrandStamp): String {
        val text = listOf(
            documentJson.encodeToString(Layer.serializer(), request.layer),
            documentJson.encodeToString(Artboard.serializer(), request.artboard),
            scaleText(request.scale),
            request.locale,
            brandId,
            brand.instance,
            brand.revision.toString()
        ).joinToString("\u0000")

        return sha256Hex(text.toByteArray())
    }
}

private fun elapsedMs(startedNanos: Long) = (System.nanoTime() - startedNanos) / 1_000_000

/**
 * The ETag (and the cache key) of a saved creative's picture: the document's revision and the hash of its saved bytes,
 * the brand kit's instance and revision, and the scale. Each of the first four can come back to a value it had before,
 * and then means other content.
 */
internal fun pictureEtag(revision: Long, documentHash: String, brand: BrandStamp, scale: Double): String =
    "\"$revision-${documentHash.take(12)}-${brand.instance.replace("-", "").take(12)}-${brand.revision}-${scaleText(scale)}\""

/** 1, 0.5, 0.25 and 2, without a trailing ".0". */
fun scaleText(scale: Double): String = if (scale == floor(scale)) scale.toLong().toString() else scale.toString()

/** True when an If-None-Match header (a list, weak or strong validators, or *) names [etag]. */
internal fun matches(header: String, etag: String): Boolean =
    header.trim() == "*" || header
        .split(",")
        .map { it.trim().removePrefix("W/") }
        .any { it == etag }

/** [this] to three decimals. */
private fun Double.rounded(): Double = (this * 1000.0).roundToLong() / 1000.0

/** [this] with every number rounded to three decimals. */
private fun Box.rounded() = Box(x = x.rounded(), y = y.rounded(), width = width.rounded(), height = height.rounded())

/** [this] with the sizes and positions rounded to three decimals; the counts and flags stay as they are. */
private fun TextMetrics.rounded() = copy(
    fontSize = fontSize.rounded(),
    contentHeight = contentHeight.rounded(),
    baselines = baselines.map { it.rounded() },
    lineWidths = lineWidths.map { it.rounded() }
)

/**
 * The metrics for the header: base64url (no padding) of their JSON, numbers to three decimals to keep the header short
 * (a long text has many baselines).
 */
fun metricsHeader(metrics: LayerMetrics): String {
    val rounded = metrics.copy(bounds = metrics.bounds.rounded(), text = metrics.text?.rounded())
    val json = studioJson.encodeToString(LayerMetrics.serializer(), rounded)

    return Base64
        .getUrlEncoder()
        .withoutPadding()
        .encodeToString(json.toByteArray())
}
