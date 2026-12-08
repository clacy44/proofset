package io.github.clacy44.creative.pipeline.template.plan.fill

import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.ImageLayer
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.Built
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.layoutArtboardOf
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroMeasure
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measureHero
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID

// What the measured fill reads from the engine: the shape built at every size it has, with the campaign's words in
// every language, and from each build the headline's size, the height the words' stack reaches and the lines left out
// or squeezed. Only the designer builds a meter (it needs the campaign's words); a plan read from the store is never
// measured.

/**
 * What the words of one shape came to at one size in one language. [key] names the size and the language, [headline] is
 * the headline's font size in pixels (0 when it is not drawn), [rows] is the height from the top of the stack to its
 * bottom in twelfths of the artboard's height, and [leftOut] names the lines the build left out or squeezed, and a
 * build that failed. [subject] is the share of the artboard that the picture's subject takes as drawn: the product
 * picture where the build has one (a wider window leaves it as it was), else the window. [shortSide] is the artboard's
 * shorter side in pixels (0 when the reading does not say), which the small-headline check measures the headline
 * against. [cut] is the largest share of a pack shot's width or height that the picture window cuts off as drawn (the
 * picture rules' measure, [HeroMeasure.cut]), for content that is one photograph and a meter that was given the
 * photograph's facts; 0 otherwise (a cut-out over a backdrop is placed by the engine in the clear part of its window
 * and is not cut).
 */
class WordsReading(
    val key: String,
    val headline: Double,
    val rows: Double,
    val leftOut: Set<String>,
    val subject: Double = 0.0,
    val shortSide: Double = 0.0,
    val cut: Double = 0.0
)

/** Reads the words of `shape` in `template` at every size of the shape and in every language of the campaign. */
fun interface WordsMeter {
    fun read(template: Template, shape: AspectClass): List<WordsReading>
}

/**
 * The meter of a campaign: [formats] are the sizes of the job and [copy] the campaign's words, one content for each
 * language. With the [pictures] of the campaign (their facts, as the picture rules take them) a content that is one
 * photograph is also measured for how much of the pack shot the window cuts off ([WordsReading.cut]), so that a step of
 * the fill that cuts the subject more is refused.
 */
fun campaignMeter(
    formats: List<Format>,
    copy: Map<String, CreativeContent>,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts> = emptyList()
): WordsMeter = WordsMeter { template, shape ->
    val measured = pictures.filter { it.facts.subject != null }
    val layout = template.layouts[shape]
    val stack = layout?.stacks?.firstOrNull { stack -> stack.items.any { it.slot == "headline" } }
    val slots = stack?.items?.map { it.slot }?.toSet().orEmpty()
    formats.filter { layoutClassOf(it) == shape }.flatMap { format ->
        copy.map { (locale, content) ->
            val key = "${format.id}/$locale"
            when (val built = buildDocument(template, format, content, tokens, fonts)) {
                is Built -> {
                    val layers = built.document.layers
                    val words = layers.filter { (it is TextLayer || it is CtaLayer) && it.slot in slots }
                    val top = words.minOfOrNull { it.y }
                    val bottom = words.maxOfOrNull { it.y + it.height }
                    val rows = if (top == null || bottom == null) 0.0 else (bottom - top) / (format.height / GRID.toDouble())
                    val headline = layers.filterIsInstance<TextLayer>().firstOrNull { it.slot == "headline" }?.fontSize ?: 0.0
                    val origin = built.document.origin
                    val leftOut = origin?.dropped?.map { "left out ${it.slot}" }.orEmpty() + origin?.squeezed?.map { "squeezed ${it.slot}" }.orEmpty()
                    val images = layers.filterIsInstance<ImageLayer>()
                    val product = images.filter { it.slot == "product" }
                    val drawn = product.ifEmpty { images.filter { it.slot == "hero" || it.slot == "backdrop" } }
                    val seen = drawn.sumOf { (minOf(it.x + it.width, format.width.toDouble()) - maxOf(it.x, 0.0)).coerceAtLeast(0.0) * (minOf(it.y + it.height, format.height.toDouble()) - maxOf(it.y, 0.0)).coerceAtLeast(0.0) }
                    val cut = if (measured.isEmpty() || content.product != null) 0.0 else {
                        val shown = if (content.hero == measured.first().asset) built.document else (buildDocument(template, format, content.copy(hero = measured.first().asset), tokens, fonts) as? Built)?.document
                        val window = shown?.let { heroWindowOf(it, shape, key, layoutArtboardOf(template, format)) }
                        if (window == null) 0.0 else measured.maxOf { measureHero(window, it, window.crop, measured.size == 1, sampled = false).cut }
                    }
                    WordsReading(
                        key,
                        headline,
                        rows,
                        leftOut.toSet(),
                        seen / (format.width.toDouble() * format.height),
                        minOf(format.width, format.height).toDouble(),
                        cut
                    )
                }
                else -> WordsReading(key, 0.0, 0.0, setOf("does not build"))
            }
        }
    }
}

/**
 * The first way that [now] is worse than [before]: a headline smaller at some size, or a line left out or squeezed that
 * was not before. Null when it is worse in none.
 */
internal fun worsened(before: List<WordsReading>, now: List<WordsReading>): String? {
    for (was in before) {
        val now1 = now.firstOrNull { it.key == was.key } ?: return "${was.key} is no longer built"
        if (now1.headline < was.headline - HEADLINE_TOLERANCE) return "the headline would be smaller at ${was.key}"
        val added = now1.leftOut - was.leftOut
        if (added.isNotEmpty()) return "${was.key} would have ${added.first()}"
        if (now1.subject < was.subject * (1 - SUBJECT_TOLERANCE)) return "the picture would be drawn smaller at ${was.key}"
        if (now1.cut > was.cut + CUT_TOLERANCE) return "the picture would cut more of the product at ${was.key}"
    }
    return null
}

/** True when the headline is larger at some size in [now] than in [before]. */
internal fun headlineLarger(before: List<WordsReading>, now: List<WordsReading>): Boolean =
    now.any { n -> before.firstOrNull { it.key == n.key }?.let { n.headline > it.headline + HEADLINE_TOLERANCE } == true }

/** True when the picture's subject is drawn larger at some size in [now] than in [before]. */
internal fun subjectLarger(before: List<WordsReading>, now: List<WordsReading>): Boolean =
    now.any { n -> before.firstOrNull { it.key == n.key }?.let { n.subject > it.subject * (1 + SUBJECT_TOLERANCE) } == true }

/**
 * The share of the product's width or height that the cut may grow by and be called the same: under a pixel or two of
 * the picture, which the picture rules do not tell apart.
 */
private const val CUT_TOLERANCE = 0.005

/** The share of its size that a picture's subject may change by and be called the same. */
private const val SUBJECT_TOLERANCE = 0.02
