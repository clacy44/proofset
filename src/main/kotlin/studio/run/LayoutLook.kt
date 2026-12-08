package io.github.clacy44.creative.studio.run

import io.github.clacy44.creative.pipeline.document.BadgeLayer
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.ImageLayer
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.LogoLayer
import io.github.clacy44.creative.pipeline.document.ShapeKind
import io.github.clacy44.creative.pipeline.document.ShapeLayer
import io.github.clacy44.creative.pipeline.document.SolidFill
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.generate.LookFault
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import io.github.clacy44.creative.pipeline.render.FontRegistry
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.Built
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.MAX_PROMPT_VALUE
import io.github.clacy44.creative.pipeline.template.plan.PlanBrief
import io.github.clacy44.creative.pipeline.template.plan.word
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
 * [doc] with every layer that could show more than the layout request sent drawn as a flat gray box ([STAND_IN_COLOR])
 * of the same id, box, rotation, visibility and group, in the same place in the layer list: every logo, every picture
 * that is not the [heroAsset], a text whose words are not a sent word, a button whose label is not one, and a badge any
 * of whose lines is not a sent badge word. What is left to draw is the plan's shapes, the sent words and the hero
 * photograph.
 */
internal fun standIns(doc: CreativeDocument, sent: SentWords, heroAsset: String): CreativeDocument = doc.copy(layers = doc.layers.map { layer ->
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
    val ctx = RenderContext(tokens, fonts, only, Locale.forLanguageTag(content.locale))
    lookFormats().mapIndexed { i, format ->
        val built = (buildDocument(template, format, content.copy(hero = heroAsset), tokens, fonts) as? Built)?.document
            ?: throw IllegalStateException("the design could not be built at ${format.id}")
        val drawn = standIns(normalize(built, ctx), sent, heroAsset)
        val scale = MAX_PROMPT_PICTURE_SIDE.toDouble() / max(format.width, format.height)
        val size = "${format.name} ${format.width}x${format.height}"
        LookRender(
            format,
            layoutClassOf(format),
            size,
            PromptPicture(encodePng(renderDocument(drawn, ctx, scale).image), "image/png", "look ${i + 1}: $size")
        )
    }
}

/** The fault as a person reads it, in the sentence that lists what the look saw. */
internal fun lookFaultPhrase(fault: LookFault): String = when (fault) {
    LookFault.OVER_PRODUCT -> "something is drawn over the product"
    LookFault.PICTURE_NOTCHED -> "a notch is cut into the photograph"
    LookFault.SLIVER -> "a thin sliver of a shape shows"
    LookFault.EMPTY_END -> "an end holds only the background"
}

/**
 * The studio's own sentence for a fault seen in the picture of [shape] drawn at [where] ("Vertical story 1080x1920"):
 * what a repair is told. The model's own words never go back to it; only these sentences do.
 */
internal fun lookRepairSentence(fault: LookFault, shape: AspectClass, where: String): String = when (fault) {
    LookFault.OVER_PRODUCT ->
        "${shape.word} picture ($where): seen as drawn, a shape, line, badge or logo lies over the product; move it off the product or move the window, so that nothing is drawn over the product"
    LookFault.PICTURE_NOTCHED ->
        "${shape.word} picture ($where): seen as drawn, a small panel cuts a notch into the edge of the photograph; remove that panel, or let it run along the whole of that edge so that the edge stays one line"
    LookFault.SLIVER ->
        "${shape.word} layout ($where): seen as drawn, a thin sliver of a shape shows between a panel and the photograph or between two panels; remove that shape, or move it so that it shows at least one row or column wide"
    LookFault.EMPTY_END ->
        "${shape.word} layout ($where): seen as drawn, a quarter or more at one end holds only the background and thin lines or small ornaments; put the picture, the words or a large shape there, or let the picture run to that edge"
}

/** One fault the look named, with the picture it was seen in. */
internal class LookSeen(
    val fault: LookFault,
    val render: LookRender
)

/** What came of a look, in the words of the event and of the stored record (outcome and reason). */
internal const val LOOK_CLEAN = "clean"
internal const val LOOK_RECORDED = "recorded"
internal const val LOOK_MENDED = "mended"
internal const val LOOK_KEPT = "kept"
internal const val LOOK_NOT_LOOKED = "notLooked"
internal const val LOOK_STOPPED = "stopped"

private val keptSentences = mapOf(
    "refused" to "It was asked for once more, but the mended layout did not pass the checks, so the layout stays as it passed them.",
    "failed" to "It was asked for once more, but no mended layout came back, so the layout stays as it passed the checks.",
    "limited" to "Gemini is limiting requests, so it was not asked for again; the layout stays as it passed the checks.",
    "same" to "It was asked for once more, but the answer was the same layout, so the layout stays as it passed the checks.",
    "changedOthers" to "It was asked for once more, but the answer also changed sizes that were not named, so the layout stays as it passed the checks.",
    "worse" to "It was asked for once more, but the mended layout leaves out or squeezes more, so the layout stays as it passed the checks."
)

private val notLookedSentences = mapOf(
    "limited" to "Gemini is limiting requests.",
    "render" to "The sizes could not be drawn.",
    "error" to "The look stopped on an unexpected error."
)

/**
 * The sentence of a layoutLooked event, for layout [index] looked at in [sizes] sizes: [outcome] is one of the words
 * above, [faults] what was seen (each with the name of the format it was seen in), [reason] why a layout was kept or
 * could not be looked at, and [sentence] the call's own sentence when its answer could not be used or it failed.
 */
internal fun lookedMessage(
    index: Int,
    outcome: String,
    faults: List<Pair<LookFault, String>>,
    reason: String?,
    sentence: String?,
    sizes: Int
): String {
    if (outcome == LOOK_NOT_LOOKED) {
        val because = notLookedSentences[reason] ?: sentence.orEmpty().trim().let { if (it.endsWith(".")) it else "$it." }
        return "Layout $index could not be looked at, so it stays as it passed the checks. $because"
    }
    if (faults.isEmpty()) return "Layout $index was looked at in $sizes sizes and no fault was seen."
    val seen = faults.joinToString("; ") { (fault, format) -> "${lookFaultPhrase(fault)} ($format)" }
    val head = "Layout $index was looked at in $sizes sizes and these faults were seen: $seen."
    return when (outcome) {
        LOOK_RECORDED -> "$head The studio only records what the look sees, so the layout stays as it passed the checks."
        LOOK_MENDED -> "$head It was asked for once more, and the mended layout passed every check."
        else -> "$head ${keptSentences.getValue(reason.orEmpty())}"
    }
}
