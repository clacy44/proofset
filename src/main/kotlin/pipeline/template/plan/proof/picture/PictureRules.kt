package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.layoutArtboardOf
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.enlargeToSizeFloor
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.CutMeasure
import io.github.clacy44.creative.pipeline.template.plan.proof.PICTURE_MIN_ON_ARTBOARD
import io.github.clacy44.creative.pipeline.template.plan.proof.SliverMeasure
import io.github.clacy44.creative.pipeline.template.plan.proof.cutFindings
import io.github.clacy44.creative.pipeline.template.plan.proof.cutMeasures
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.pipeline.template.plan.proof.sliverFindings
import io.github.clacy44.creative.pipeline.template.plan.proof.sliverMeasures
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import kotlin.coroutines.cancellation.CancellationException

/** The most of the product's width or height a window may leave out of view. */
const val PICTURE_MAX_CUT = 0.02

/**
 * The most of the product (as a share of the points sampled over it) that the window's mask may hide, and that layers
 * drawn over the picture may cover.
 */
const val PICTURE_MAX_MASKED = 0.05

const val PICTURE_MAX_COVERED = 0.05

/**
 * The least gap between the product and a window edge that lies inside the artboard, as a share of the window's width
 * or height.
 */
const val PICTURE_MIN_MARGIN = 0.03

/**
 * The least the product may be drawn at: the larger of its width over the artboard's and its height over the
 * artboard's. 80 percent of what the tightest of the studio's four plan families draws on the seeded pack shot (its
 * arch in the portrait shape, 34.6 percent): a floor the studio's own designs do not meet is no floor.
 */
const val PICTURE_MIN_SIZE = 0.28

/**
 * The same for the tall and skyscraper shapes, which have little width to give (80 percent of the built-in orbit's 25.2
 * percent in the tall shape).
 */
const val PICTURE_MIN_SIZE_NARROW = 0.20

/**
 * A line (the stroke of an outline, a ring or arcs, drawn after the picture) crosses the product when it meets the
 * product's visible box less this share of its width and of its height on each side: a line that only grazes the edge
 * of the box is not a crossing.
 */
const val PICTURE_LINE_INSET = 0.02

/**
 * The least share of the artboard the product is drawn at in [shape]: [PICTURE_MIN_SIZE], or [PICTURE_MIN_SIZE_NARROW]
 * in the tall and skyscraper shapes.
 */
internal fun sizeFloor(shape: AspectClass): Double =
    if (shape == AspectClass.TALL || shape == AspectClass.SKYSCRAPER) PICTURE_MIN_SIZE_NARROW else PICTURE_MIN_SIZE

/** The points sampled along each side of the product when counting what hides it. */
const val PICTURE_SAMPLES = 24

/** The most sentences [pictureProblems] gives. */
const val MAX_PICTURE_PROBLEMS = 12

/** The reference every picture of a proof build carries; nothing is drawn, so no picture has to exist. */
internal const val PROOF_HERO = "hero/proof"
internal const val EDGE_TOLERANCE = 0.5
internal const val SIDE_REPORTED = 0.005

/** The kinds of problem [pictureProblems] finds, in the order of its sentences. */
internal enum class Kind { CUT, MASK, COVER, LINE, MARGIN, SIZE, BAND, BUTTON, STUB, SLIVER, WORDS_LINE }

internal class Finding(
    val kind: Kind,
    val shape: AspectClass,
    val label: String?,
    val sentence: String
)

internal class Measured(
    val heroes: List<HeroMeasure>,
    val bands: List<BandMeasure>,
    val buttons: List<ButtonMeasure> = emptyList(),
    val cuts: List<CutMeasure> = emptyList(),
    val slivers: List<SliverMeasure> = emptyList(),
    val wordsLines: List<WordsLineMeasure> = emptyList()
)

/**
 * Check 11, run by the designer on a candidate and never by [checkPlan], [acceptPlan] or [proveTemplate]: it needs the
 * photograph, which a stored layout does not know. It builds [template] in every size of [formats] that falls into one
 * of the five shapes a plan writes (the wide and strip shapes are the family's), with [content] and the hero set to the
 * first of [pictures], and measures the hero window with the renderer's own crop (coverSource) and outlines
 * (shapePath). For every picture that is a pack shot it finds that the window cuts the product (more than
 * [PICTURE_MAX_CUT] of its width or height out of view), that the mask hides it (more than [PICTURE_MAX_MASKED] of 24
 * by 24 points sampled over it), that a shape, badge, logo, text or button drawn after the picture covers it (more than
 * [PICTURE_MAX_COVERED]), that it lies within [PICTURE_MIN_MARGIN] of a window edge inside the artboard, or that it is
 * drawn smaller than [PICTURE_MIN_SIZE] (narrow shapes [PICTURE_MIN_SIZE_NARROW]) of the artboard. For a scene whose
 * product was located only the first three are found (the cut, the mask and the cover), with the same limits and
 * sentences. For every picture kind, and with no picture at all, it finds a band of whole rows or columns of
 * [PICTURE_MAX_EMPTY_BAND] or more that meets no picture window, words, button, logo, badge or shape that is not a
 * rectangle. A line drawn after the picture (an outline, a ring or arcs: a stroke and no fill) that crosses the
 * product's visible box is found, for a pack shot and for a located scene ([PICTURE_LINE_INSET]). For every picture
 * kind, and with no picture at all, a button whose flat color is within [PICTURE_MIN_BUTTON_CONTRAST] of the flat
 * color under its center ([buttonMeasures]) is found too, and so is a line drawn after a panel the words sit on that
 * runs across it ([wordsLineMeasures], [PICTURE_MAX_WORDS_LINE]). A filled decoration with straight sides with less
 * than [PICTURE_MIN_ON_ARTBOARD] of itself on the artboard is found too, for every picture kind and with no picture
 * ([cutMeasures]). One sentence per shape and kind (and picture), naming the first size that fails and what to change;
 * at most [MAX_PICTURE_PROBLEMS]. When [content] holds the product alone over a backdrop the document has a Product
 * layer, and the product is measured where the engine draws it ([HeroWindow.product]), not where it stood in its
 * photograph; for one photograph the product is where the photograph and the crop put it.
 */
fun pictureProblems(
    template: Template,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>
): List<String> = firstOfEachShape(
    pictureFindings(template, formats, content, tokens, fonts, pictures),
    { f -> f.shape },
    MAX_PICTURE_PROBLEMS
).map { it.sentence }

/**
 * Every fault [pictureProblems] finds, before the limit of [MAX_PICTURE_PROBLEMS] is applied: one for each shape, kind
 * and picture, in the order of the shapes and then of [Kind]. The enlargement of a window ([enlargeToSizeFloor]) reads
 * the kinds to know whether the size floor is the only fault.
 */
internal fun pictureFindings(
    template: Template,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>
): List<Finding> {
    val measured = measurePictureRules(template, formats, content, tokens, fonts, pictures)
    val found = buildList {
        measured.heroes.flatMapTo(this) { heroFindings(it) }
        measured.bands.mapNotNullTo(this) { bandFinding(it) }
        measured.buttons.mapNotNullTo(this) { buttonFinding(it) }
        addAll(cutFindings(measured.cuts))
        addAll(sliverFindings(measured.slivers))
        measured.wordsLines
            .groupBy { it.shape }
            .values
            .mapNotNullTo(this) { wordsLineFinding(it.maxBy { m -> m.cells }) }
    }
    val seen = mutableSetOf<Triple<AspectClass, Kind, String?>>()

    return found
        .filter { seen.add(Triple(it.shape, it.kind, it.label)) }
        .sortedWith(compareBy({ planShapes.indexOf(it.shape) }, { it.kind.ordinal }))
}

/**
 * At most [max] of [items], picked in rounds: round k takes the k-th item of each shape ([shapeOf]), the shapes in the
 * order of their first appearance, until [max] items are picked or none is left. The picked items are returned in their
 * original order, so that a list of [max] or fewer is unchanged and no shape is hidden by another.
 */
internal fun <T> firstOfEachShape(items: List<T>, shapeOf: (T) -> AspectClass, max: Int): List<T> {
    val byShape = items.withIndex().groupBy { shapeOf(it.value) }.values
    val picked = mutableSetOf<Int>()
    var round = 0

    while (picked.size < max && byShape.any { it.size > round }) {
        for (group in byShape)
            if (picked.size < max)
                group.getOrNull(round)?.let { picked += it.index }

        round++
    }

    return items.filterIndexed { index, _ -> index in picked }
}

/**
 * At most [max] of the picture rules' [sentences] (each begins with its shape's word), picked one shape at a time
 * ([firstOfEachShape]) and kept in their own order, so that a list cut short still names every shape it can.
 */
fun spreadByShape(sentences: List<String>, max: Int): List<String> =
    firstOfEachShape(
        sentences,
        { s -> planShapes.firstOrNull { s.startsWith(it.word + " ") } ?: planShapes.first() },
        max
    )

/** Everything [pictureProblems] measures, size by size in the order of [formats], before any threshold is applied. */
internal fun measurePictureRules(
    template: Template,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>
): Measured {
    val hero = heroAssetOf(content, pictures)
    // A pack shot's measured subject, and a scene's located one, are judged; the findings that apply to a scene are
    // fewer (heroFindings).
    val packShots = pictures.filter { it.facts.subject != null }
    val heroes = mutableListOf<HeroMeasure>()
    val bands = mutableListOf<BandMeasure>()
    val buttons = mutableListOf<ButtonMeasure>()
    val cuts = mutableListOf<CutMeasure>()
    val slivers = mutableListOf<SliverMeasure>()
    val wordsLines = mutableListOf<WordsLineMeasure>()

    for (shape in planShapes) {
        for (format in formats.filter { layoutClassOf(template, it) == shape }) {
            val document = builtFor(
                template = template,
                format = format,
                content = content.copy(hero = hero),
                tokens = tokens,
                fonts = fonts
            ) ?: continue
            val where = "${format.name} ${format.width}x${format.height}"
            val window = heroWindowOf(
                document = document,
                shape = shape,
                where = where,
                artboard = layoutArtboardOf(template, format)
            )

            heroes += heroMeasures(window, packShots)
            bands += bandMeasure(document, shape, where)
            buttons += buttonMeasures(
                document = document,
                shape = shape,
                where = where,
                tokens = tokens
            )
            cuts += cutMeasures(document, shape, where)
            slivers += sliverMeasures(
                document = document,
                window = window,
                tokens = tokens,
                shape = shape,
                where = where
            )
            wordsLines += wordsLineMeasures(
                document = document,
                shape = shape,
                where = where,
                tokens = tokens
            )
        }
    }

    return Measured(heroes, bands, buttons, cuts, slivers, wordsLines)
}

internal fun builtFor(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry
): CreativeDocument? = try {
    (buildDocument(template, format, content, tokens, fonts) as? BuildResult.Built)?.document
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null // the proof says that the engine stopped; this check has nothing to measure
}

internal fun boxOf(layer: Layer) = Box(
    x = layer.x,
    y = layer.y,
    width = layer.width,
    height = layer.height
)

internal fun artboardOf(document: CreativeDocument) = Box(
    x = 0.0,
    y = 0.0,
    width = document.artboard.width.toDouble(),
    height = document.artboard.height.toDouble()
)
