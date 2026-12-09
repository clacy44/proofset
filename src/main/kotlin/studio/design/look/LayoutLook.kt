package io.github.clacy44.creative.studio.design.look

import io.github.clacy44.creative.pipeline.document.BadgeLayer
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.ImageLayer
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.LogoLayer
import io.github.clacy44.creative.pipeline.document.ShapeLayer
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.SolidFill
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.Built
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.prompt.MAX_PROMPT_VALUE
import io.github.clacy44.creative.pipeline.template.plan.prompt.PlanBrief
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.design.layout.LayoutContext
import io.github.clacy44.creative.studio.design.picture.DesignPicture
import io.github.clacy44.creative.studio.design.picture.MAX_PROMPT_PICTURE_SIDE
import io.github.clacy44.creative.studio.design.picture.lookImages
import io.github.clacy44.creative.studio.document.normalize
import io.github.clacy44.creative.studio.document.words
import io.github.clacy44.creative.studio.render.encodePng
import java.util.Locale
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The color every stand-in box is drawn in: the gray of a box that says "something is here" and no more. */
internal const val STAND_IN_COLOR = "#9E9E9E"

/**
 * The most badge words a layout request sends: the same three the request's text names (PlanPrompt.kt), which a test
 * pins by the request itself.
 */
private const val SENT_BADGE_WORDS = 3

private val whiteSpaceRun = Regex("\\s+")

/**
 * The ids of the three sizes a look draws, in that order: the half-page, the social portrait and the social square.
 * They are named, not found as the first size of a shape, so that the look does not move when a shape's size list does.
 */
internal val LOOK_FORMAT_IDS = listOf("half-page", "social-portrait", "social-square")

/** The three sizes a look draws, named by [LOOK_FORMAT_IDS]. */
internal fun lookFormats(): List<Format> = LOOK_FORMAT_IDS.map { id -> builtInFormats().first { it.id == id } }

/**
 * One picture a look is shown: the [format] it is drawn at, its [shape], its one-line [size] ("Vertical story
 * 1080x1920") and the PNG.
 */
internal class LookRender(
    val format: Format,
    val shape: AspectClass,
    val size: String,
    val picture: PromptPicture
)

/**
 * The words the layout request that asked for a design sent, as the look may draw them: the message, the button label,
 * the eyebrow, the brand's name and every product's name and description ([words]), and the first badge words the
 * request names ([badges]). A value the request sent cut (more than [MAX_PROMPT_VALUE] characters once trimmed) was not
 * sent as it is, so it is not here. Each is kept as [lookKey] writes it: case and spacing are the only freedom.
 */
internal class SentWords(
    val words: Set<String>,
    val badges: Set<String>
) {
    /**
     * True when [text] is a word of the request (a headline, an eyebrow, a button label, a name or a description),
     * whatever its case and spacing.
     */
    fun sent(text: String): Boolean = lookKey(text) in words

    /** True when [text] is one of the badge words the request names. */
    fun sentBadge(text: String): Boolean = lookKey(text) in badges
}

private fun lookKey(text: String): String = text.trim().replace(whiteSpaceRun, " ").lowercase(Locale.ROOT)

private fun sentValues(values: List<String?>): Set<String> =
    values
        .filterNotNull()
        .filter { it.trim().isNotEmpty() && it.trim().length <= MAX_PROMPT_VALUE }
        .map { lookKey(it) }
        .toSet()

/** The words [brief] sent to the model, which the look may draw. */
internal fun sentWordsOf(brief: PlanBrief): SentWords = SentWords(
    sentValues(listOf(brief.message, brief.cta, brief.eyebrow, brief.brandName) + brief.products.flatMap { listOf(it.name, it.description) }),
    sentValues(brief.badge.map { it.trim() }.filter { it.isNotEmpty() }.take(SENT_BADGE_WORDS))
)

/**
 * [document] with every layer that could show more than the layout request sent drawn as a flat gray box ([STAND_IN_COLOR])
 * of the same id, box, rotation, visibility and group, in the same place in the layer list: every logo, every picture
 * that is not the [heroAsset], a text whose words are not a sent word, a button whose label is not one, and a badge any
 * of whose lines is not a sent badge word. What is left to draw is the plan's shapes, the sent words and the hero
 * photograph.
 */
internal fun standIns(document: CreativeDocument, sent: SentWords, heroAsset: String): CreativeDocument = document.copy(layers = document.layers.map { layer ->
    val hidden = when (layer) {
        is LogoLayer -> true
        is ImageLayer -> layer.asset != heroAsset
        is TextLayer -> !sent.sent(layer.text)
        is CtaLayer -> !sent.sent(layer.text)
        is BadgeLayer -> !layer.lines.all { sent.sentBadge(it) }
        else -> false
    }
    if (hidden) grayBox(layer) else layer
})

private fun grayBox(layer: Layer) = ShapeLayer(
    id = layer.id,
    name = "stand-in",
    groupId = layer.groupId,
    x = layer.x,
    y = layer.y,
    width = layer.width,
    height = layer.height,
    rotation = layer.rotation,
    opacity = 1.0,
    visible = layer.visible,
    shape = ShapeKind.RECT,
    fill = SolidFill(STAND_IN_COLOR)
)

/**
 * The three pictures a look is shown for the design [accepted] was judged as: each size of [lookFormats] built with the
 * campaign's words in the language of its market and the first product's photograph, and drawn with only what the
 * layout request sent ([standIns]) at a scale that makes its longest side [MAX_PROMPT_PICTURE_SIDE] pixels. A build
 * that fails is a failure of the render, and the caller's.
 */
internal suspend fun StudioApp.lookRenders(
    context: LayoutContext,
    accepted: AcceptedPlan,
    hero: DesignPicture,
    sent: SentWords
): List<LookRender> {
    val brand = renderContexts.forBrand(context.brandId)
    // The look still draws the picture it is shown, the backdrop with the cut-out where it stood ([lookImages]), as one
    // photograph.
    val shown = context.marketContent.copy(product = null, backdrop = null)
    return lookRendersOf(
        accepted.template,
        shown,
        context.proof.tokens,
        context.proof.fonts,
        lookImages(context.campaign, hero, brand.images),
        hero.assetId,
        sent
    )
}

/**
 * [lookRenders] with what it reads taken as it is: only the [images] answer for the [heroAsset] and no other picture is
 * ever asked for.
 */
internal suspend fun lookRendersOf(
    template: Template,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    images: ImageSource,
    heroAsset: String,
    sent: SentWords
): List<LookRender> = withContext(Dispatchers.Default) {
    val only = ImageSource { ref -> if (ref == heroAsset) images.image(ref) else null }
    val renderContext = RenderContext(tokens, fonts, only, Locale.forLanguageTag(content.locale))
    lookFormats().mapIndexed { i, format ->
        val built = (buildDocument(template, format, content.copy(hero = heroAsset), tokens, fonts) as? Built)?.document
            ?: throw IllegalStateException("the design could not be built at ${format.id}")
        val drawn = standIns(normalize(built, renderContext), sent, heroAsset)
        val scale = MAX_PROMPT_PICTURE_SIDE.toDouble() / max(format.width, format.height)
        val size = "${format.name} ${format.width}x${format.height}"
        LookRender(
            format,
            layoutClassOf(format),
            size,
            PromptPicture(encodePng(renderDocument(drawn, renderContext, scale).image), "image/png", "look ${i + 1}: $size")
        )
    }
}
