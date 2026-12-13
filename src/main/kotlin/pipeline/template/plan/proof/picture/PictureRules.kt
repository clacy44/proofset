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
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.WordsGroundMeasure
import io.github.clacy44.creative.pipeline.template.layout.plateAsDrawn
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.wordsGroundFindings
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.wordsGroundMeasures
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.pipeline.template.plan.proof.sliverFindings
import io.github.clacy44.creative.pipeline.template.plan.proof.sliverMeasures
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import kotlin.coroutines.cancellation.CancellationException

/**
 * Check 11, run by the designer on a candidate and never by [checkPlan], [acceptPlan] or [proveTemplate]: it needs the
 * photograph, which a stored layout does not know. It builds [template] in every size of [formats] that falls into one
 * of the five shapes a plan writes, and of the wide and strip shapes when the plan writes them (writtenShapes; the
 * family's banners are never measured, [measuredShapes]), with [content] and the hero set to the first of [pictures],
 * and measures the hero window with the renderer's own crop (coverSource) and outlines (shapePath). For every picture
 * that is a pack shot it finds that the window cuts the product (more than [PICTURE_MAX_CUT] of its width or height out
 * of view), that the mask hides it (more than [PICTURE_MAX_MASKED] of 24 by 24 points sampled over it), that a shape,
 * badge, logo, text or button drawn after the picture covers it (more than [PICTURE_MAX_COVERED]), that it lies within
 * [PICTURE_MIN_MARGIN] of a window edge inside the artboard, or that it is drawn smaller than [PICTURE_MIN_SIZE]
 * (narrow shapes [PICTURE_MIN_SIZE_NARROW]) of the artboard, the wide and the strip written by a plan included, by the
 * larger of their two shares. For a scene whose product was located only the first three are found (the cut, the mask
 * and the cover), with the same limits and sentences. For every picture kind, and with no picture at all, it finds a
 * band of whole rows or columns of [PICTURE_MAX_EMPTY_BAND] or more that meets no picture window, words, button, logo,
 * badge or shape that is not a rectangle. A line drawn after the picture (an outline, a ring or arcs: a stroke and no
 * fill) that crosses the product's visible box is found, for a pack shot and for a located scene
 * ([PICTURE_LINE_INSET]). For every picture kind, and with no picture at all, a button whose flat color is within
 * [PICTURE_MIN_BUTTON_CONTRAST] of the flat color under its center ([buttonMeasures]) is found too, and so is a line
 * drawn after a panel the words sit on that runs across it ([wordsLineMeasures], [PICTURE_MAX_WORDS_LINE]), and so is a
 * text whose words lack the contrast their size needs against the worst color that can lie under any line of them, or a
 * small text whose ground one shape or line changes by more than [CALM_GROUND_MAX] ([wordsGroundMeasures]; for a plan's
 * template only, as in the proof: a hand-built family template keeps the checks it had). A filled decoration with
 * straight sides with less than [PICTURE_MIN_ON_ARTBOARD] of itself on the artboard is found too, for every picture
 * kind and with no picture ([cutMeasures]). One sentence per shape and kind (and picture), naming the first size that
 * fails and what to change; at most [MAX_PICTURE_PROBLEMS]. When [content] holds the product alone over a backdrop the
 * document has a Product layer, and the product is measured where the engine draws it ([HeroWindow.product]), not where
 * it stood in its photograph; for one photograph the product is where the photograph and the crop put it.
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
    return findingsOf(measurePictureRules(template, formats, content, tokens, fonts, pictures))
}

/** The faults of [measured], one for each shape, kind and picture, in the order of the shapes and then of [Kind]. */
internal fun findingsOf(measured: Measured): List<Finding> {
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
        addAll(wordsGroundFindings(measured.wordsGrounds))
        measured.plates.groupBy { it.shape }.values.mapTo(this) { plateFinding(it.first()) }
        measured.riderWords.groupBy { it.shape }.values.mapTo(this) { riderWordsFinding(it.first()) }
    }
    val seen = mutableSetOf<Triple<AspectClass, Kind, String?>>()

    return found
        .filter { seen.add(Triple(it.shape, it.kind, it.label)) }
        .sortedWith(compareBy({ AspectClass.entries.indexOf(it.shape) }, { it.kind.ordinal }))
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
        { s -> AspectClass.entries.firstOrNull { s.startsWith(it.word + " ") } ?: planShapes.first() },
        max
    )

/**
 * Everything [pictureProblems] measures, size by size in the order of [formats], before any threshold is applied. The
 * document of a size is built with the first of [pictures] as the hero and, for the builder, where its product is
 * ([heroSubject]), so the proof sees the crop the studio will draw; when several pictures have a located subject each
 * is measured on a document of its own ([ownDocuments]), and the other measures read the first's.
 */
internal fun measurePictureRules(
    template: Template,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>
): Measured {
    val shown = content.heroedBy(pictures)
    // A pack shot's measured subject, and a scene's located one, are judged; the findings that apply to a scene are
    // fewer (heroFindings).
    val packShots = pictures.filter { it.facts.subject != null }
    val own = ownDocuments(pictures)
    val heroes = mutableListOf<HeroMeasure>()
    val bands = mutableListOf<BandMeasure>()
    val buttons = mutableListOf<ButtonMeasure>()
    val cuts = mutableListOf<CutMeasure>()
    val slivers = mutableListOf<SliverMeasure>()
    val wordsLines = mutableListOf<WordsLineMeasure>()
    val wordsGrounds = mutableListOf<WordsGroundMeasure>()
    val plates = mutableListOf<PlateMeasure>()
    val riderWords = mutableListOf<RiderWordsMeasure>()

    for (shape in measuredShapes(template)) {
        for (format in formats.filter { layoutClassOf(template, it) == shape }) {
            val document = builtFor(
                template = template,
                format = format,
                content = shown,
                tokens = tokens,
                fonts = fonts
            )?.let { plateAsDrawn(template, it, shown) } ?: continue
            val where = "${format.name} ${format.width}x${format.height}"
            val window = heroWindowOf(
                document = document,
                shape = shape,
                where = where,
                artboard = layoutArtboardOf(template, format),
                fullStory = isFullStory(template, format)
            )

            heroes += if (own.isEmpty()) {
                heroMeasures(window, packShots)
            } else {
                own.flatMap { picture ->
                    val ownWindow = if (picture === pictures.first()) {
                        window
                    } else {
                        windowOfPicture(template, format, content, tokens, fonts, picture, shape, where)
                    }

                    heroMeasures(ownWindow, listOf(picture), alone = false)
                }
            }
            val size = sizeMeasured(template, document, window, shape, where, tokens, fonts)
            bands += size.bands
            plates += size.plates
            buttons += size.buttons
            cuts += size.cuts
            slivers += size.slivers
            wordsLines += size.wordsLines
            wordsGrounds += size.wordsGrounds
            riderWords += size.riderWords
        }
    }

    return Measured(heroes, bands, buttons, cuts, slivers, wordsLines, wordsGrounds, plates, riderWords)
}

/**
 * Everything of one size that is measured on its [document] and its hero [window] alone: the measures of [Measured] but the hero's, which depend on the pictures
 * ([heroMeasures]) and are left empty. The same measures for the picture rules of a whole design and for a single document the finish judges.
 */
internal fun sizeMeasured(
    template: Template,
    document: CreativeDocument,
    window: HeroWindow?,
    shape: AspectClass,
    where: String,
    tokens: BrandTokens,
    fonts: FontRegistry
): Measured {
    val plates = mutableListOf<PlateMeasure>()
    val wordsGrounds = mutableListOf<WordsGroundMeasure>()
    val riderWords = mutableListOf<RiderWordsMeasure>()
    plateMeasure(document, window, shape, where)?.let { plates += it }

    if (template.virtualFrame) {
        wordsGrounds += wordsGroundMeasures(document, tokens, fonts, shape, where)
        riderWords += riderWordsMeasures(document, shape, where, tokens, fonts)
    }

    return Measured(
        heroes = emptyList(),
        bands = listOf(bandMeasure(document, shape, where)),
        buttons = buttonMeasures(
            document = document,
            shape = shape,
            where = where,
            tokens = tokens
        ),
        cuts = cutMeasures(document, shape, where),
        slivers = sliverMeasures(
            document = document,
            window = window,
            tokens = tokens,
            shape = shape,
            where = where
        ),
        wordsLines = wordsLineMeasures(
            document = document,
            shape = shape,
            where = where,
            tokens = tokens
        ),
        wordsGrounds = wordsGrounds,
        plates = plates,
        riderWords = riderWords
    )
}

/** The hero window of [shape] at [format] in the document built for [picture] alone, or null when none builds. */
private fun windowOfPicture(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    picture: LabeledFacts,
    shape: AspectClass,
    where: String
): HeroWindow? {
    val document = builtFor(
        template = template,
        format = format,
        content = content.heroedBy(picture),
        tokens = tokens,
        fonts = fonts
    )

    return document?.let { built ->
        heroWindowOf(
            document = plateAsDrawn(template, built, content.heroedBy(picture)),
            shape = shape,
            where = where,
            artboard = layoutArtboardOf(template, format),
            fullStory = isFullStory(template, format)
        )
    }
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
