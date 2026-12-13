package io.github.clacy44.creative.studio.design.picture

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import io.github.clacy44.creative.pipeline.generate.SubjectFailed
import io.github.clacy44.creative.pipeline.generate.SubjectFound
import io.github.clacy44.creative.pipeline.generate.SubjectLocation
import io.github.clacy44.creative.pipeline.generate.SubjectLocator
import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.fitSentence
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.prompt.MAX_PROMPT_PICTURES
import io.github.clacy44.creative.pipeline.template.plan.prompt.PlanPictureNote
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.locatedAt
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureFactSentence
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.windowGuides
import io.github.clacy44.creative.pipeline.template.product.ProductCut
import io.github.clacy44.creative.studio.asset.store.AssetStore
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.design.layout.LayoutContext
import io.github.clacy44.creative.studio.design.look.LookRender
import io.github.clacy44.creative.studio.design.look.SentWords
import io.github.clacy44.creative.studio.design.look.lookFormats
import io.github.clacy44.creative.studio.design.look.lookRendersOf
import io.github.clacy44.creative.studio.design.look.standIns
import io.github.clacy44.creative.studio.production.splitPictures
import io.github.clacy44.creative.studio.render.StudioRenderContexts
import io.github.clacy44.creative.studio.render.encodePng
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import kotlin.math.roundToInt
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The longest side, in pixels, of a photograph as the model is sent it; the photograph itself is measured at its own
 * size.
 */
const val MAX_PROMPT_PICTURE_SIDE = 768

/** The only type of picture the provider's page shows for this model, so the only one that is sent. */
private const val PROMPT_PICTURE_TYPE = "image/png"

/**
 * One product's chosen photograph as the designer reads it. [number] is the product's place in the brief, counting from
 * 1; [facts] are what the studio measured in the photograph's pixels (its own size, whether it is a pack shot, where
 * the product is) and, for a scene, where the model located the product when it did; [prompt] is the copy that goes to
 * the model (null when the setting says to send none).
 */
class DesignPicture(
    val number: Int,
    val assetId: String,
    val facts: PictureFacts,
    val prompt: PromptPicture?,
    val formats: List<Format> = builtInFormats()
) {

    val kind: PictureKind get() = facts.kind

    /**
     * What the request says of the measurement: one sentence for the kind (for a scene whose product was located, where
     * it is and what to keep clear of it), and for a pack shot two for each shape in which a window can show the
     * product whole (the window shapes that do, and the smallest window that draws it at the size floor), and one that
     * says the studio fits zoom and focus itself.
     */
    val sentences: List<String> get() = buildList {
        addAll(listOf(pictureFactSentence(this@DesignPicture.facts)))
        addAll(windowGuides(this@DesignPicture.facts, this@DesignPicture.formats))
        addAll(listOfNotNull(fitSentence(this@DesignPicture.facts)))
    }

    /** The facts as the picture rules take them: named for the product, and for the asset that holds the photograph. */
    val labeled: LabeledFacts get() = LabeledFacts("product $number", assetId, facts)
}

/**
 * What the designer knows of the photographs of one campaign, read once for a job: [pictures] in product order, and
 * what the model is told of them. Nothing here holds an asset's path: a picture is its decoded pixels and a label.
 */
class DesignLook(
    val pictures: List<DesignPicture>,
    val notes: List<PlanPictureNote>
) {

    /** The photographs as the picture rules take them. */
    val labeled: List<LabeledFacts> get() = pictures.map { it.labeled }

    /** The pictures that go with each request, in order. */
    val prompt: List<PromptPicture> get() = pictures.mapNotNull { it.prompt }

    /**
     * What a photograph that is a pack shot or a scene says of the campaign: the kind of the first product's
     * photograph, null when there is none.
     */
    val kind: PictureKind? get() = pictures.firstOrNull()?.kind
}

/**
 * What the designer needs to ask where a product is in a scene photograph, for one job: the [locator] that answers,
 * [report], which is told of every request that was sent (not of an answer that was read from the store) so that the
 * job can say so, and [stopped], which is true once the job must send no more requests because the provider is limiting
 * them.
 */
class PictureLocating(
    val locator: SubjectLocator,
    val report: (LocateCall) -> Unit,
    val stopped: () -> Boolean
)

/**
 * One request to the locator as the job reports it: the product's [number], the measured [ms] and the [location] it
 * came to.
 */
class LocateCall(
    val number: Int,
    val ms: Long,
    val location: SubjectLocation
)

/**
 * A value that is made by the first caller that wants it and shared by every later one, as the pictures of a job are.
 */
class LoadedOnce<T : Any> {
    private val mutex = Mutex()
    private var loaded: T? = null

    suspend fun get(load: suspend () -> T): T = mutex.withLock { loaded ?: load().also { loaded = it } }
}

/** Where the cut-out [cut] stands in its canvas, as fractions of it. */
private fun subjectOf(cut: ProductCut) = Frac(
    x = cut.x.toDouble() / cut.canvasWidth,
    y = cut.y.toDouble() / cut.canvasHeight,
    w = cut.width.toDouble() / cut.canvasWidth,
    h = cut.height.toDouble() / cut.canvasHeight
)

/**
 * What a creative of a product shown as a product and a backdrop shows, as one picture: a canvas of the size [cut] was
 * cut from, the backdrop drawn to cover it (centered) and the cut-out drawn where it stood. Null when either picture
 * cannot be read. The color that was keyed out of the cut-out is not used: the ground of this picture is the
 * backdrop's.
 */
internal fun splitCanvas(images: ImageSource, cut: ProductCut, backdropId: String): BufferedImage? {
    val backdrop = images.image(backdropId) ?: return null
    val cutout = images.image(cut.asset) ?: return null

    val canvas = BufferedImage(cut.canvasWidth, cut.canvasHeight, BufferedImage.TYPE_INT_RGB)
    val graphics = canvas.createGraphics()
    graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)

    val scale = maxOf(cut.canvasWidth.toDouble() / backdrop.width, cut.canvasHeight.toDouble() / backdrop.height)
    val width = (backdrop.width * scale).roundToInt()
    val height = (backdrop.height * scale).roundToInt()
    graphics.drawImage(backdrop, (cut.canvasWidth - width) / 2, (cut.canvasHeight - height) / 2, width, height, null)
    graphics.drawImage(cutout, cut.x, cut.y, cut.width, cut.height, null)
    graphics.dispose()

    return canvas
}

/**
 * Looks at the pictures a layout is made for: the photographs the designer is shown, where a scene's product is in
 * them, and the renders a look is shown.
 */
class DesignPictures(
    private val renderContexts: StudioRenderContexts,
    private val assets: AssetStore,
    private val subjects: SubjectStore
) {

    /**
     * The photographs of [context]'s campaign for the designer: for each of the first [MAX_PROMPT_PICTURES] products
     * that has a chosen photograph that is not a stand-in, or else the one the production generated or found for it
     * ([LayoutContext.photographs]), or that is shown as a product and a backdrop (then the picture is the two
     * together, labeled with the cut-out's asset, with the product's place known and never looked up), the decoded
     * picture (the renderer's own cache, so the pixels are the ones a creative is drawn from), its measurement, and a
     * PNG copy of at most [MAX_PROMPT_PICTURE_SIDE] pixels on the longest side; and, for every product, the note the
     * request holds. With [send] false no copy is made and none goes with the request (the setting
     * GEMINI_LAYOUT_PICTURE), but the facts are still stated.
     *
     * A photograph that the pixel measurement calls a scene is looked up in [subjects] under the SHA-256 of the bytes
     * that are sent to the model, whether or not there is a locator: the stored position of a product is the studio's
     * knowledge of the photograph. On a miss, with [locating], the locator is asked once and a well-formed answer
     * (found, or not found) is stored. A found box becomes the scene's subject; every other outcome leaves the
     * photograph a scene with none, with no error. A pack shot is never asked about, a photograph past
     * [MAX_PROMPT_PICTURES] is not sent and so is not located, and with [send] false nothing is sent and nothing is
     * located. Once [PictureLocating.stopped] is true no request is sent.
     */
    suspend fun designLook(context: LayoutContext, send: Boolean, locating: PictureLocating? = null): DesignLook {
        val campaign = context.campaign
        val brand = renderContexts.forBrand(campaign.brandId)
        val pictures = mutableListOf<DesignPicture>()
        val notes = mutableListOf<PlanPictureNote>()
        val located = mutableMapOf<String, Frac?>()
        val formats = (builtInFormats() + context.proof.customFormats).distinctBy { it.id }

        campaign.brief.products.forEachIndexed { i, product ->
            val number = i + 1

            // A product shown as a product and a backdrop is judged as its creatives show it, whatever photograph may
            // also be chosen for it.
            val split = assets.splitPictures(campaign, product.id)
            val chosen = campaign.media[product.id]
                ?.heroAssetId
                ?.let(assets::get)
                ?.takeIf { !it.provenance.placeholder }
            val asset = chosen ?: context.photographs[product.id]
                ?.let(assets::get)
                ?.takeIf { !it.provenance.placeholder }
            val assetId = split?.product?.asset ?: asset?.id

            val image = when {
                assetId == null || pictures.size >= MAX_PROMPT_PICTURES -> null
                split != null -> splitCanvas(brand.images, split.product, split.backdropId)
                else -> brand.images.image(assetId)
            }

            if (assetId == null || image == null) {
                // A photograph past the limit is told apart from a product that has none.
                notes += PlanPictureNote(
                    product = number,
                    attached = null,
                    width = null,
                    height = null,
                    overLimit = assetId != null && pictures.size >= MAX_PROMPT_PICTURES
                )
                return@forEachIndexed
            }

            val attached = if (send) pictures.size + 1 else null

            val prompt = if (send) {
                PromptPicture(
                    encodePng(scaledForPrompt(image)),
                    PROMPT_PICTURE_TYPE,
                    "picture ${pictures.size + 1}: product $number"
                )
            } else {
                null
            }

            val measured = measurePicture(image)

            // The product alone is known, so the model is never asked where it is. Where a scene's product is, is the studio's
            // knowledge of the photograph, not a provider's: a stored answer is read whether or not the job has a locator.
            val box = if (prompt != null && split == null && measured.kind == PictureKind.SCENE) {
                locatedBox(
                    locating = locating,
                    number = number,
                    product = product,
                    bytes = prompt.bytes,
                    asked = located
                )
            } else {
                null
            }

            val facts = when {
                split != null && measured.kind == PictureKind.PACK_SHOT ->
                    measured.copy(subject = subjectOf(split.product))
                split != null -> PictureFacts(
                    width = measured.width,
                    height = measured.height,
                    kind = PictureKind.PRODUCT,
                    subject = subjectOf(split.product),
                    ground = null
                )
                else -> box?.let { measured.locatedAt(it) } ?: measured
            }

            val picture = DesignPicture(number, assetId, facts, prompt, formats)
            pictures += picture
            notes += PlanPictureNote(
                product = number,
                attached = attached,
                width = image.width,
                height = image.height,
                facts = picture.sentences
            )
        }

        return DesignLook(pictures, notes)
    }

    /**
     * What a look at [hero] may draw: for a product shown as a product and a backdrop, [hero]'s asset answers with the
     * picture the designer was shown (the backdrop with the cut-out where it stood), so the look sees what
     * the window will show; any other picture answers as [images] does.
     */
    internal fun lookImages(campaign: Campaign, hero: DesignPicture, images: ImageSource): ImageSource {
        val productId = campaign.brief.products.getOrNull(hero.number - 1)?.id ?: return images
        val split = assets.splitPictures(campaign, productId)
            ?.takeIf { it.product.asset == hero.assetId }
            ?: return images
        val composite = splitCanvas(images, split.product, split.backdropId) ?: return images
        return ImageSource { ref -> if (ref == hero.assetId) composite else images.image(ref) }
    }

    /**
     * The three pictures a look is shown for the design [accepted] was judged as: each size of [lookFormats] built with
     * the campaign's words in the language of its market and the first product's photograph, and drawn with only what
     * the layout request sent ([standIns]) at a scale that makes its longest side [MAX_PROMPT_PICTURE_SIDE] pixels. A
     * build that fails is a failure of the render, and the caller's. A repair request draws other [formats].
     */
    internal suspend fun lookRenders(
        context: LayoutContext,
        accepted: AcceptedPlan,
        hero: DesignPicture,
        sent: SentWords,
        formats: List<Format> = lookFormats()
    ): List<LookRender> {
        val brand = renderContexts.forBrand(context.brandId)

        // The look still draws the picture it is shown, the backdrop with the cut-out where it stood ([lookImages]), as
        // one photograph, and with where its product is, as the proof built it, so that the look draws the crop the studio
        // will draw.
        val shown = context.marketContent.copy(product = null, backdrop = null, heroSubject = hero.facts.heroSubject())

        return lookRendersOf(
            template = accepted.template,
            content = shown,
            tokens = context.proof.tokens,
            fonts = context.proof.fonts,
            images = lookImages(context.campaign, hero, brand.images),
            heroAsset = hero.assetId,
            sent = sent,
            formats = formats
        )
    }

    /**
     * Where the product is in the photograph whose PNG copy is [bytes]: the stored answer for exactly these bytes, else
     * the locator's, which is asked once and stored when it is well formed. Null when there is no box: not found, an
     * unusable or failed answer, a job that may send no more requests, or a miss in the store of a job with no [locating]. A photograph of the same bytes in two
     * products is asked about once per job ([asked]), and by two jobs at once once in all ([SubjectStore.locked]).
     */
    private suspend fun locatedBox(
        locating: PictureLocating?,
        number: Int,
        product: Product,
        bytes: ByteArray,
        asked: MutableMap<String, Frac?>
    ): Frac? {
        val digest = photographDigest(bytes)

        if (digest in asked)
            return asked[digest]

        // Two jobs that hold the same photograph take turns: the second finds the first one's answer in the store
        // instead of asking again.
        val stored = subjects.read(bytes)
        val answered = stored ?: locating?.let { asking ->
            subjects.locked(digest) {
                subjects.read(bytes) ?: if (asking.stopped()) null else askLocator(asking, number, product, bytes)
            }
        }
        val location = answered ?: return null

        val box = (location as? SubjectFound)?.box
        asked[digest] = box

        return box
    }

    /**
     * One request to the locator for the photograph [bytes], reported to [locating] and stored when well formed; the
     * locator's answer, or a failed one when it throws.
     */
    private suspend fun askLocator(
        locating: PictureLocating,
        number: Int,
        product: Product,
        bytes: ByteArray
    ): SubjectLocation {
        val locator = locating.locator
        val started = TimeSource.Monotonic.markNow()

        val answer = try {
            locator.locate(bytes, product.name, product.description)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The locator is meant to answer with a value whatever goes wrong; one that throws is a failed call all the
            // same.
            SubjectFailed("${locator.id.replaceFirstChar { it.uppercase() }} could not be asked where the product is.")
        }

        locating.report(LocateCall(number, started.elapsedNow().inWholeMilliseconds, answer))
        subjects.write(photograph = bytes, location = answer, provider = locator.id, model = locator.model)

        return answer
    }
}

/**
 * [image] with its longest side at most [MAX_PROMPT_PICTURE_SIDE] pixels, in proportion; the picture itself when it is
 * no larger.
 */
internal fun scaledForPrompt(image: BufferedImage): BufferedImage {
    val longest = maxOf(image.width, image.height)

    if (longest <= MAX_PROMPT_PICTURE_SIDE)
        return image

    val factor = MAX_PROMPT_PICTURE_SIDE.toDouble() / longest
    val width = maxOf(1, (image.width * factor).roundToInt())
    val height = maxOf(1, (image.height * factor).roundToInt())
    val type = if (image.colorModel.hasAlpha()) BufferedImage.TYPE_INT_ARGB else BufferedImage.TYPE_INT_RGB
    val scaled = BufferedImage(width, height, type)
    val graphics = scaled.createGraphics()
    graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
    graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
    graphics.drawImage(image, 0, 0, width, height, null)
    graphics.dispose()

    return scaled
}
