package io.github.clacy44.creative.pipeline.template.plan.fill

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.safeAreaOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.evaluateLength
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.BuildOptions
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentWith
import io.github.clacy44.creative.pipeline.template.layout.layoutArtboardOf
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.layout.LOGO_GAP
import io.github.clacy44.creative.pipeline.template.layout.LOGO_WORDS_GAP_FLOOR_PX
import io.github.clacy44.creative.pipeline.template.layout.layoutSetupOf
import io.github.clacy44.creative.pipeline.template.layout.plateEdgeFloor
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroMeasure
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroWindow
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroedBy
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
 * and is not cut). [ceiling] is the largest size in pixels that the headline's style allows at this size, the larger of its minimum
 * and its maximum (the size word of the plan has scaled them), as the layout drawn at this size has it (the story's at the story);
 * 0 when the reading does not say. [size] and [covered] are what the picture rules read of the product as drawn, for a meter made to
 * see the product ([campaignMeter]'s seeProduct): the larger of its width over the artboard's and its height over the artboard's
 * ([HeroMeasure.size]) and the share of the points sampled over it that layers drawn over the picture cover ([HeroMeasure.covered]),
 * for one photograph and for a cut-out over its backdrop alike; 0 when the meter does not see the product. [story] is true for the
 * reading of a size that is drawn with the template's story (the vertical story, PlanStory.kt) in place of the class's own layout.
 */
class WordsReading(
    val key: String,
    val headline: Double,
    val rows: Double,
    val leftOut: Set<String>,
    val subject: Double = 0.0,
    val shortSide: Double = 0.0,
    val cut: Double = 0.0,
    val ceiling: Double = 0.0,
    val size: Double = 0.0,
    val covered: Double = 0.0,
    val story: Boolean = false,
    /**
     * The share of the product's drawn height (the picture rules' box, [HeroMeasure.drawn]) that lies in the bands the platform covers, the
     * head and the foot of a story (the format's safe area); 0 when the meter does not see the product.
     */
    val platform: Double = 0.0,
    /**
     * [covered] as the picture rules count it, with the badge kept and every picture measured in a document of its own: the larger of the shares of each picture's
     * product that the layers drawn over it cover. Filled for a story reading only (a size whose layout is the template's story); [covered] itself, which is read with the
     * badge left out as the fit of the words reads the photograph, for every other reading.
     */
    val coveredAll: Double = covered,
    /** The layers over the picture (the logo's plate, the badge, the riders, the words) at the story, as the first picture's own document draws them; empty for any other reading. */
    val over: List<Layer> = emptyList(),
    /** The layers over the picture at the story, one list for each located picture in the order the campaign gives them: each picture's own document draws its own plate, badge and riders over it; empty for any other reading. */
    val overByPicture: List<List<Layer>> = emptyList(),
    /** True when, at the story, the logo's plate stands nearer a located product than the words keep from the plate ([plateNearProduct]); counted as a cover of that product by the story's law. */
    val plateNear: Boolean = false,
    /**
     * The largest share of a product, over the pictures, that the window's mask hides ([HeroMeasure.masked]), for a meter made to see the product; 0 otherwise. The story's law reads it so that
     * it never tells a story fixed that the picture rules then fault for it.
     */
    val masked: Double = 0.0,
    /**
     * The least margin, over the pictures that are pack shots, of a product to the window's edge as a share of the window ([HeroMeasure.margin], which the picture rules judge for a pack shot
     * and not for a scene); null when there is none to read.
     */
    val margin: Double? = null
)

/** Reads the words of `shape` in `template` at every size of the shape and in every language of the campaign. */
fun interface WordsMeter {
    /** The kind of the campaign's hero picture, for a meter that holds the pictures' facts (lawWordsMeter); null for one that does not. */
    val pictureKind: PictureKind? get() = null

    /** True when the first picture is a scene whose product is located: the stage reads the direction with no tone then (PictureToneLaw.kt). */
    val pictureLocated: Boolean get() = false

    /** The facts of the campaign's pictures (their located subjects), for a meter that holds them (lawWordsMeter); none for one that does not. */
    val pictures: List<LabeledFacts> get() = emptyList()

    fun read(template: Template, shape: AspectClass): List<WordsReading>

    /**
     * The readings of the story of [template] alone, at the story's own sizes (a size with a safe area of its own in the tall class), in every language and at the longest copy: what [read] of the
     * tall class gives for those sizes, without the building of the tall class's other sizes. Empty for a template with no story.
     */
    fun readStory(template: Template): List<WordsReading> = if (template.story == null) emptyList() else read(template, AspectClass.TALL).filter { it.story }
}

/**
 * The meter of a campaign: [formats] are the sizes of the job and [copy] the campaign's words, one content for each
 * language. With the [pictures] of the campaign (their facts, as the picture rules take them) a content that is one
 * photograph is also measured for how much of the pack shot the window cuts off ([WordsReading.cut]), so that a step of
 * the fill that cuts the subject more is refused. With [seeProduct] the product is also read as the picture rules draw it, for a
 * cut-out over its backdrop as well as for one photograph, with the points sampled over it ([WordsReading.size], [WordsReading.covered]).
 */
fun campaignMeter(
    formats: List<Format>,
    copy: Map<String, CreativeContent>,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts> = emptyList(),
    seeProduct: Boolean = false
): WordsMeter = campaignMeterWith(formats, copy, tokens, fonts, pictures, seeProduct, BuildOptions())

/** [campaignMeter] whose builds carry [options], which a test gives a counter of the builds the meter runs ([BuildOptions.counts]). */
internal fun campaignMeterWith(
    formats: List<Format>,
    copy: Map<String, CreativeContent>,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>,
    seeProduct: Boolean,
    options: BuildOptions
): WordsMeter {
    // The meter reads the plan's crop: the words are fitted and the product's size is kept by what the plan draws, not by how much closer the build then draws a located product ([closerCrop]).
    val plan = options.withoutCloser()
    // The readings of the sizes of [shape] that are among [sizes]: every size of the class for a read of the class, and only the story's sizes for a read of the story.
    val readAt = { template: Template, shape: AspectClass, sizes: List<Format> ->
    val measured = pictures.filter { it.facts.subject != null }
    val layout = template.layouts[shape]
    val stack = layout?.stacks?.firstOrNull { stack -> stack.items.any { it.slot == "headline" } }
    val slots = stack?.items?.map { it.slot }?.toSet().orEmpty()
    // The words are fitted to the plan's reading of the template: a loud cut-out's crossing of the seam is decided later, for each build.
    val plain = template.planReading()

    sizes.filter { layoutClassOf(template, it) == shape }.flatMap { format ->
        copy.map { (locale, content) ->
            val key = "${format.id}/$locale"

            // A creative drawn with the first measured photograph is drawn with where its product is, as the proof builds it.
            val drawn = measured.firstOrNull()?.takeIf { content.hero == it.asset }?.let { content.heroedBy(it) } ?: content

            when (val built = buildDocumentWith(plain, format, drawn, tokens, fonts, plan)) {
                is BuildResult.Built -> {
                    val layers = built.document.layers
                    val words = layers.filter { (it is Layer.Text || it is Layer.Cta) && it.slot in slots }
                    val top = words.minOfOrNull { it.y }
                    val bottom = words.maxOfOrNull { it.y + it.height }

                    val rows = if (top == null || bottom == null) {
                        0.0
                    } else {
                        (bottom - top - (built.document.origin?.wordsSpread ?: 0.0)) / (format.height / GRID.toDouble())
                    }

                    val headlineText = layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "headline" }
                    val headline = headlineText?.fontSize ?: 0.0

                    val origin = built.document.origin
                    val dropped = origin?.dropped?.map { "left out ${it.slot}" }.orEmpty()
                    val squeezed = origin?.squeezed?.map { "squeezed ${it.slot}" }.orEmpty()
                    val leftOut = dropped + squeezed

                    val images = layers.filterIsInstance<Layer.Image>()
                    val product = images.filter { it.slot == "product" }
                    val drawn = product.ifEmpty { images.filter { it.slot == "hero" || it.slot == "backdrop" } }
                    val seen = drawn.sumOf { image ->
                        val imageRight = minOf(image.x + image.width, format.width.toDouble())
                        val visibleWidth = (imageRight - maxOf(image.x, 0.0)).coerceAtLeast(0.0)
                        val imageBottom = minOf(image.y + image.height, format.height.toDouble())
                        val visibleHeight = (imageBottom - maxOf(image.y, 0.0)).coerceAtLeast(0.0)
                        visibleWidth * visibleHeight
                    }

                    val taken = if (measured.isEmpty() || (content.product != null && !seeProduct)) {
                        emptyList<StoryMeasure>()
                    } else {
                        val heroAsset = measured.first().asset

                        // A cut-out over its backdrop is placed by the engine whatever its hero reference says, so it is read from this build.
                        val shown = if (content.hero == heroAsset || content.product != null) {
                            built.document
                        } else {
                            val rebuilt = buildDocumentWith(
                                template = plain,
                                format = format,
                                content = content.heroedBy(measured.first()),
                                tokens = tokens,
                                fonts = fonts,
                                options = plan
                            )
                            (rebuilt as? BuildResult.Built)?.document
                        }

                        val artboard = layoutArtboardOf(template, format)
                        val story = template.story != null && format.safeArea != null && shape == AspectClass.TALL
                        // The badge is a decoration the ladder moves or leaves out where it covers the product, so what it covers does
                        // not count against the share of the photograph: a badge box at the window's corner must not cost the words.
                        val window = shown?.let { document -> ownWindowsOf(document, shape, key, artboard) }

                        window?.let { first ->
                            // Every picture of the campaign is measured in a document of its own where the size is the story: the picture rules judge each
                            // located picture so (ownDocuments), and a logo plate or a band may lie over the product of the second and not over the first's.
                            measured.mapIndexed { index, picture ->
                                val own = if (index == 0 || !story) first else builtDocument(plain, format, content.heroedBy(picture), tokens, fonts, plan)?.let { ownWindowsOf(it, shape, key, artboard) } ?: first

                                val bare = measureHero(heroWindow = own.bare, picture = picture, crop = own.bare.crop, alone = measured.size == 1, sampled = seeProduct)

                                StoryMeasure(
                                    bare,
                                    if (story) measureHero(heroWindow = own.all, picture = picture, crop = own.all.crop, alone = measured.size == 1, sampled = seeProduct).covered else null,
                                    own.all.over,
                                    story && seeProduct && plateNearProduct(own.all.over, bare.drawn, format)
                                )
                            }
                        }.orEmpty()
                    }

                    val storySize = template.story != null && format.safeArea != null && shape == AspectClass.TALL
                    val measures = taken.map { it.measure }
                    val cut = if (content.product != null) 0.0 else measures.maxOfOrNull { it.cut } ?: 0.0

                    WordsReading(
                        key = key,
                        headline = headline,
                        rows = rows,
                        leftOut = leftOut.toSet(),
                        subject = seen / (format.width.toDouble() * format.height),
                        shortSide = minOf(format.width, format.height).toDouble(),
                        cut = cut,
                        ceiling = headlineCeiling(template, format, shape),
                        size = if (seeProduct) measures.minOfOrNull { it.size } ?: 0.0 else 0.0,
                        covered = if (seeProduct) measures.maxOfOrNull { it.covered } ?: 0.0 else 0.0,
                        platform = measures.maxOfOrNull { platformShare(it.drawn, format) } ?: 0.0,
                        over = if (storySize) taken.firstOrNull()?.over.orEmpty() else emptyList(),
                        overByPicture = if (storySize) taken.map { it.over } else emptyList(),
                        plateNear = storySize && taken.any { it.plateNear },
                        masked = if (seeProduct) measures.maxOfOrNull { it.masked } ?: 0.0 else 0.0,
                        margin = measures.filter { !it.scene }.mapNotNull { it.margin }.minOrNull(),
                        coveredAll = if (seeProduct) taken.mapNotNull { it.coveredAll }.maxOrNull() ?: (measures.maxOfOrNull { it.covered } ?: 0.0) else 0.0,
                        story = template.story != null && format.safeArea != null && shape == AspectClass.TALL
                    )
                }
                else -> WordsReading(key = key, headline = 0.0, rows = 0.0, leftOut = setOf("does not build"))
            }
        }
    }
    }

    // A reading is a function of the template and the shape alone (the copy, the tokens, the fonts and the pictures are the meter's own), so a template read again in the life of this meter, which is
    // one call of the judging's, is the reading already made.
    val classes = ConcurrentHashMap<Pair<Template, AspectClass>, List<WordsReading>>()
    val stories = ConcurrentHashMap<Template, List<WordsReading>>()

    return object : WordsMeter {
        override fun read(template: Template, shape: AspectClass): List<WordsReading> = classes.getOrPut(template to shape) { readAt(template, shape, formats) }

        override fun readStory(template: Template): List<WordsReading> {
            if (template.story == null)
                return emptyList()

            classes[template to AspectClass.TALL]?.let { read -> return read.filter { it.story } }

            return stories.getOrPut(template) { readAt(template, AspectClass.TALL, formats.filter { it.safeArea != null }).filter { it.story } }
        }
    }
}

private const val BADGE_SLOT = "badge"

/** What one picture's product reads in its own document at the story: the picture rules' measure with no badge, and the share of the product the layers cover with the badge kept. */
private class StoryMeasure(val measure: HeroMeasure, val coveredAll: Double?, val over: List<Layer>, val plateNear: Boolean = false)

/**
 * Whether the logo's plate among the [over] layers of a story stands nearer the product's drawn box [drawn] than the words keep from the plate in the finishing build: the larger of [LOGO_GAP] of the frame's short side
 * and [LOGO_WORDS_GAP_FLOOR_PX], the gap a plate is held to wherever words stand beside it. A plate over the product, or touching it, is nearer than that, so a story whose plate is nearer than its words' gap counts as
 * covering the product, whatever share of it the plate hides.
 */
private fun plateNearProduct(over: List<Layer>, drawn: Box, format: Format): Boolean {
    val plate = over.firstOrNull { it.slot == "logo-plate" } ?: return false
    val box = layerBox(plate)
    val gap = max(LOGO_GAP * min(format.width, format.height), LOGO_WORDS_GAP_FLOOR_PX)
    val dx = max(0.0, max(box.x - (drawn.x + drawn.width), drawn.x - (box.x + box.width)))
    val dy = max(0.0, max(box.y - (drawn.y + drawn.height), drawn.y - (box.y + box.height)))

    return hypot(dx, dy) < gap
}

/** The hero window of a document as it is drawn without the badge ([bare], as the window of the first picture is read) and with it ([all], as the picture rules count the layers over the product). */
private class OwnWindows(val bare: HeroWindow, val all: HeroWindow)

/** [OwnWindows] of [document] in [shape] at [where], or null when the document has no hero window. */
private fun ownWindowsOf(document: CreativeDocument, shape: AspectClass, where: String, artboard: Box): OwnWindows? {
    val bare = heroWindowOf(document = document.copy(layers = document.layers.filter { it.slot != BADGE_SLOT }), shape = shape, where = where, artboard = artboard)
    val all = heroWindowOf(document = document, shape = shape, where = where, artboard = artboard) ?: return null

    return bare?.let { OwnWindows(it, all) }
}

/** The document the template builds with [content] at [format], or null when it does not build. */
private fun builtDocument(template: Template, format: Format, content: CreativeContent, tokens: BrandTokens, fonts: FontRegistry, options: BuildOptions): CreativeDocument? =
    (buildDocumentWith(template, format, content, tokens, fonts, options) as? BuildResult.Built)?.document

/** The share of [drawn]'s height that lies above the safe area's top or under its foot in [format]: what the platform's bands cover of it. */
internal fun platformShare(drawn: Box, format: Format): Double {
    if (drawn.height <= 0.0)
        return 0.0

    val safe = safeAreaOf(format)

    // A story's product keeps the air the logo's plate keeps from each band's line, so each band is read grown by it (a size with no safe area of its own has no such band).
    val air = if (format.safeArea != null) plateEdgeFloor(minOf(format.width, format.height).toDouble()) else 0.0
    val head = (minOf(drawn.y + drawn.height, safe.top + air) - drawn.y).coerceAtLeast(0.0)
    val foot = (drawn.y + drawn.height - maxOf(drawn.y, format.height - safe.bottom - air)).coerceAtLeast(0.0)

    return minOf(1.0, (head + foot) / drawn.height)
}

/**
 * The largest size, in pixels, that the headline of [shape] may be set at in [format]: the larger of the minimum and the maximum of
 * its style in the layout the engine draws there ([layoutSetupOf], so the story's layout at the story), evaluated at the artboard
 * that layout is built for. 0 when the layout has no headline.
 */
private fun headlineCeiling(template: Template, format: Format, shape: AspectClass): Double {
    val setup = layoutSetupOf(template, format)
    val headline = setup.template.layouts[shape]?.stacks?.flatMap { it.items }?.firstOrNull { it.slot == "headline" } ?: return 0.0
    val width = setup.format.width.toDouble()
    val height = setup.format.height.toDouble()

    return maxOf(evaluateLength(headline.style.minSize, width, height), evaluateLength(headline.style.maxSize, width, height))
}

/**
 * The first way that [now] is worse than [before]: a headline smaller at some size, or a line left out or squeezed that
 * was not before. Null when it is worse in none.
 */
internal fun worsened(before: List<WordsReading>, now: List<WordsReading>): String? {
    for (was in before) {
        val reading = now.firstOrNull { it.key == was.key } ?: return "${was.key} is no longer built"

        if (reading.headline < was.headline - HEADLINE_TOLERANCE)
            return "the headline would be smaller at ${was.key}"

        val added = reading.leftOut - was.leftOut

        if (added.isNotEmpty())
            return "${was.key} would have ${added.first()}"

        if (reading.subject < was.subject * (1 - SUBJECT_TOLERANCE))
            return "the picture would be drawn smaller at ${was.key}"

        if (reading.cut > was.cut + CUT_TOLERANCE)
            return "the picture would cut more of the product at ${was.key}"
    }

    return null
}

/** True when the headline is larger at some size in [now] than in [before]. */
internal fun headlineLarger(before: List<WordsReading>, now: List<WordsReading>): Boolean = now.any { reading ->
    val earlier = before.firstOrNull { it.key == reading.key }
    earlier?.let { reading.headline > it.headline + HEADLINE_TOLERANCE } == true
}

/** True when the picture's subject is drawn larger at some size in [now] than in [before]. */
internal fun subjectLarger(before: List<WordsReading>, now: List<WordsReading>): Boolean = now.any { reading ->
    val earlier = before.firstOrNull { it.key == reading.key }
    earlier?.let { reading.subject > it.subject * (1 + SUBJECT_TOLERANCE) } == true
}

/**
 * The share of the product's width or height that the cut may grow by and be called the same: under a pixel or two of
 * the picture, which the picture rules do not tell apart.
 */
private const val CUT_TOLERANCE = 0.005

/** The share of its size that a picture's subject may change by and be called the same. */
private const val SUBJECT_TOLERANCE = 0.02
