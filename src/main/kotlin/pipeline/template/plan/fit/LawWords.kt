package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.layout.BuildOptions
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.LawCells
import io.github.clacy44.creative.pipeline.template.plan.direct.law.Resolved
import io.github.clacy44.creative.pipeline.template.plan.direct.law.forPicture
import io.github.clacy44.creative.pipeline.template.plan.direct.law.lawCells
import io.github.clacy44.creative.pipeline.template.plan.direct.law.lawLayoutAt
import io.github.clacy44.creative.pipeline.template.plan.direct.law.resolveSystem
import io.github.clacy44.creative.pipeline.template.plan.fill.HEADLINE_TOLERANCE
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsMeter
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsReading
import io.github.clacy44.creative.pipeline.template.plan.fill.campaignMeterWith
import io.github.clacy44.creative.pipeline.template.plan.fill.headlineLawOf
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.with
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.located
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import kotlin.math.abs
import kotlin.math.min

// The fit of the words of a directed plan. The laws write each class with the photograph at a share of the artboard; the share
// decides how large the headline can be set, and a share that leaves the words a large empty ground under them is a plan that
// looks timid. For each class the stage builds the laws' layout at every photograph cell count of a band (LawBand.kt), reads
// every size of the class with the campaign's words and with the interface's limit copy, and keeps the largest photograph at
// which the headline reaches its target at every size that depends on the choice, no line is left out that the plan as it was
// given kept and the product is not cut, covered or drawn smaller than at the given share (LawProduct.kt). It takes the place of the fill
// for a plan that carries a direction.

/** The share of its target that the headline of a size that depends on the photograph must reach (set from the sheets). */
internal const val WORDS_REACH = 0.85

/**
 * Where no count reaches [WORDS_REACH], the stage keeps the largest photograph whose reach is within this much of the best reach any
 * admissible count has, so that the photograph is not given up for a last sliver of headline.
 */
internal const val REACH_SLACK = 0.05

/**
 * How much less than the reach of the plan as given the reach of a photograph share may be before it is refused: the stage never
 * keeps a share whose headline reaches less of its target than the headline of the share the laws wrote, apart from rounding.
 */
internal const val REACH_EPSILON = 1e-9

/** What follows the language in the key of a reading made with the limit copy. */
internal const val LIMIT_SUFFIX = "|limit"

/**
 * The meter of the fit of the words: [campaignMeter] with the campaign's copy and, for each language, the interface's limit copy
 * of it under the language and [LIMIT_SUFFIX], so that a choice that leaves a line out of the limit copy can be told from one
 * that does not. It reads the product as the picture rules draw it ([campaignMeter]'s seeProduct), for the stage's product guard. It
 * holds the kind of the first picture ([WordsMeter.pictureKind]), which the stage reads the direction under.
 */
fun lawWordsMeter(
    formats: List<Format>,
    copy: Map<String, CreativeContent>,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts> = emptyList()
): WordsMeter = lawWordsMeterWith(formats, copy, tokens, fonts, pictures, BuildOptions())

/** [lawWordsMeter] whose builds carry [options], which a test gives a counter of the builds the stage runs ([BuildOptions.counts]). */
internal fun lawWordsMeterWith(
    formats: List<Format>,
    copy: Map<String, CreativeContent>,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>,
    options: BuildOptions
): WordsMeter {
    val limited = copy.entries.associate { (language, content) -> (language + LIMIT_SUFFIX) to limitCopy(content) }

    // The photograph's rows are read with the words of a skyscraper's column as they stood: grouping them moves what the corner marks and the product meet, and no row is given up for it. They are
    // read with no inset frame laid too: a frame is paint over the photograph, so it never changes how many rows the photograph gets.
    val meter = campaignMeterWith(formats, copy + limited, tokens, fonts, pictures, seeProduct = true, options = options.ungrouped().unframed())
    val kind = pictures.firstOrNull()?.facts?.kind
    val located = pictures.firstOrNull()?.facts?.located == true

    val facts = pictures

    return object : WordsMeter by meter {
        override val pictureKind: PictureKind? = kind
        override val pictureLocated: Boolean = located
        override val pictures: List<LabeledFacts> = facts
    }
}

/** One photograph cell count, the plan the laws' layout at that count gives, and what every size of the class reads from it. */
private class Candidate(
    val cells: Int,
    val accepted: AcceptedPlan,
    val readings: List<WordsReading>
)

/** What the stage decided for one class: the [line] to report, and the plan with the class changed, or null when it stays. */
private class Choice(
    val line: LawWordsLine,
    val accepted: AcceptedPlan?
)

internal val WordsReading.isLimit: Boolean get() = key.endsWith(LIMIT_SUFFIX)

/** What the headline of this reading is held to: the ceiling of its style, or the law's share of the short side when that is less. */
internal fun WordsReading.target(shape: AspectClass): Double {
    val law = headlineLawOf(shape)

    return if (law == null || shortSide <= 0.0) ceiling else min(ceiling, law * shortSide)
}

/**
 * The candidate of [cells] in [shape]: the laws' layout at those cells mended as the studio mends a plan and read at every size of
 * the class; null when the plan it makes breaks the written rules or does not compile.
 */
private fun candidateAt(
    current: AcceptedPlan,
    shape: AspectClass,
    resolved: Resolved,
    cells: Int,
    meter: WordsMeter
): Candidate? {
    val plan = mendPlan(current.plan.with(shape, lawLayoutAt(shape, resolved, cells))).plan

    if (checkPlan(plan).isNotEmpty())
        return null

    val template = (compilePlan(plan, current.template.id) as? PlanResult.Ok)?.value ?: return null

    return Candidate(cells, AcceptedPlan(plan, template), meter.read(template, shape))
}

/**
 * The sizes whose campaign headline is the same, within [HEADLINE_TOLERANCE], at every candidate as at [base]: they do not move
 * with the cells (the story is one), so they do not decide.
 */
private fun fixedKeys(base: Candidate, all: List<Candidate>): List<String> = base.readings.filter { !it.isLimit }.filter { was ->
    all.all { candidate ->
        val reading = candidate.readings.firstOrNull { it.key == was.key }

        reading != null && abs(reading.headline - was.headline) <= HEADLINE_TOLERANCE
    }
}.map { it.key }

/** True when [candidate] has a line left out or squeezed, at some size, that [base] does not, or no longer builds a size. */
private fun addsLeftOut(base: Candidate, candidate: Candidate): Boolean = base.readings.any { was ->
    val reading = candidate.readings.firstOrNull { it.key == was.key }

    reading == null || (reading.leftOut - was.leftOut).isNotEmpty()
}

/**
 * The deciding readings of [candidate] with the share of its target each reaches: a campaign reading that is not in [fixed], has
 * a headline and a ceiling.
 */
private fun reaches(shape: AspectClass, candidate: Candidate, fixed: List<String>): List<Pair<String, Double>> =
    candidate.readings.filter { !it.isLimit && it.key !in fixed && it.ceiling > 0.0 && it.headline > 0.0 }
        .map { it.key to it.headline / it.target(shape) }

private fun chooseCells(
    current: AcceptedPlan,
    shape: AspectClass,
    resolved: Resolved,
    cells: LawCells,
    meter: WordsMeter
): Choice {
    val base = Candidate(cells.given, current, meter.read(current.template, shape))
    val others = cells.band.reversed().filter { it != cells.given }.mapNotNull { candidateAt(current, shape, resolved, it, meter) }
    val all = (others + base).sortedByDescending { it.cells }
    val fixed = fixedKeys(base, all)
    val keeping = all.filter { !addsLeftOut(base, it) }
    val refused = keeping.filter { productLost(base.readings, it.readings) }.map { it.cells }
    val worst = all.mapNotNull { candidate ->
        reaches(shape, candidate, fixed).minByOrNull { it.second }?.let { candidate.cells to it }
    }.toMap()
    val reach = { candidate: Candidate -> worst[candidate.cells]?.second ?: Double.MAX_VALUE }
    val given = worst[base.cells]?.second
    val noWorse = { candidate: Candidate -> candidate === base || given == null || reach(candidate) >= given - REACH_EPSILON }
    val admissible = keeping.filter { it.cells !in refused && noWorse(it) }

    val reaching = admissible.firstOrNull { candidate -> (worst[candidate.cells]?.second ?: 0.0) >= WORDS_REACH }
    val best = admissible.maxOfOrNull(reach)
    val fallback = best?.let { top -> admissible.filter { reach(it) >= top - REACH_SLACK }.maxByOrNull { it.cells } }
    val kept = if (worst.isEmpty()) admissible.maxByOrNull { it.cells } ?: base else reaching ?: fallback ?: base
    val line = LawWordsLine(
        shape = shape,
        band = cells.band,
        given = cells.given,
        chosen = kept.cells,
        worst = worst,
        floorStopped = worst.isNotEmpty() && reaching == null && kept.cells == cells.band.first,
        fixed = fixed,
        refused = refused,
        productSize = productSizeShare(base.readings, kept.readings)
    )

    return Choice(line, kept.accepted.takeIf { kept !== base })
}

/**
 * [accepted] with the photograph of each class of the five classes of the plan given the cells at which the headline reaches its
 * target at every size that depends on the choice ([WORDS_REACH]), no line is left out that [accepted] kept at any size, in
 * the campaign's copy or the limit copy ([lawWordsMeter]), and the product is not cut, covered or drawn smaller than at the given
 * cells ([productLost]); a count whose reach is below the reach at the given cells ([REACH_EPSILON]) is never kept. A class where
 * none reaches it keeps the largest photograph whose reach is within [REACH_SLACK] of the best reach of the counts that lose
 * neither a line nor the product; the cells the laws wrote are always one of the choices, so a class never loses a line, the
 * product or reach. A class whose every reading is fixed (the headline does not move with the photograph) keeps the largest
 * photograph that loses neither a line nor the product, since the words cannot use the rows. A plan with no direction
 * comes back as it was, with no mends, and the wide banner and the strip are not decided. A class whose cells change is told by one
 * mend. Then the story is decided (fitStoryRows): its rows, its photograph at the foot or at a crop or an exact anchor of its own, and its logo's
 * scale, each carried by the plan only where it is more than the story derives; the story is told by one sentence of its own (and no rows sentence beside a crop's). The same plan and
 * meter give the same answer.
 */
fun fitLawWords(accepted: AcceptedPlan, meter: WordsMeter): LawWordsFit {
    val direction = accepted.plan.direction ?: return LawWordsFit(accepted, emptyList(), emptyList())
    val resolved = resolveSystem(direction, mutableListOf()).forPicture(meter.pictureKind, meter.pictureLocated)
    var current = accepted
    val mends = mutableListOf<Mend>()
    val lines = mutableListOf<LawWordsLine>()

    for (shape in planShapes) {
        val cells = lawCells(shape, resolved) ?: continue

        if (cells.band.first == cells.band.last || current.plan.layouts[shape] == null)
            continue

        val choice = chooseCells(current, shape, resolved, cells, meter)
        lines += choice.line

        if (choice.accepted != null) {
            current = choice.accepted
            val sentence = "The ${shape.word} gives the photograph ${choice.line.chosen} cells, not ${choice.line.given}, so that the headline reaches its size."
            mends += Mend(shape, MendKind.FILL, sentence)
        }
    }

    val (storied, story) = storyStep(current, meter, mends)

    return LawWordsFit(storied, mends, lines, story)
}

/**
 * The story of [accepted] alone: the fit of the story's rows, its photograph at the foot and its crop (fitStoryRows), on the plan as it is, with the classes' cells
 * as they are. What the studio's judging falls back to when the fill that carries the classes' cells and the story together is refused, so that the story's choice
 * stands or falls on its own. A plan with no direction comes back as it was.
 */
internal fun fitLawStory(accepted: AcceptedPlan, meter: WordsMeter): LawWordsFit {
    if (accepted.plan.direction == null)
        return LawWordsFit(accepted, emptyList(), emptyList())

    val mends = mutableListOf<Mend>()
    val (current, story) = storyStep(accepted, meter, mends)

    return LawWordsFit(current, mends, emptyList(), story)
}

/** The story's rows, photograph at the foot and crop decided for [current], with what is told of it added to [mends]; the plan with its choice, and the line. */
private fun storyStep(current: AcceptedPlan, meter: WordsMeter, mends: MutableList<Mend>): Pair<AcceptedPlan, LawStoryLine?> {
    val story = fitStoryRows(current, meter)
    var result = current

    if (story != null && (story.line.chosen != story.line.given || story.line.atFoot || story.accepted.plan != current.plan)) {
        result = story.accepted
        val moreRows = story.line.chosen != story.line.given && !story.line.atFoot && story.accepted.plan.storyCrop == null

        if (moreRows && story.line.footNote != STORY_PRODUCT_ROWS_NOTE) {
            val sentence = "The story gives the photograph ${story.line.chosen} rows, not ${story.line.given}, so that the window follows the copy."
            mends += Mend(null, MendKind.FILL, sentence)
        }
    }

    story?.line?.footNote?.let { mends += Mend(null, MendKind.FILL, it) }
    story?.line?.meterNote?.let { mends += Mend(null, MendKind.FILL, it) }

    return result to story?.line
}
