package io.github.clacy44.creative.pipeline.template.plan.fill

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.mend.with
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.rules.Cells
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.logoCells
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import java.util.Locale

/** The font size, in pixels, that two readings of a headline may differ by and be called the same. */
internal const val HEADLINE_TOLERANCE = 0.01


// The small-headline check, the twin of the airy check (airyProblems, PlanFill.kt): the airy check asks what a plan
// leaves empty, this one asks what a plan's way of dividing the frame costs the headline. The fill cannot answer it:
// the words' column is bounded by the picture beside it, not by free cells, so it is the model that is told, by
// measurement.

/**
 * The headline's font size as a share of the artboard's shorter side that a plan may be asked for in a square, a
 * portrait and a landscape: the law.
 */
internal const val HEADLINE_LAW = 0.114

/**
 * The same for the tall shape (the half page), whose words are set a little larger because the frame is small and
 * narrow.
 */
internal const val HEADLINE_LAW_TALL = 0.129

/**
 * The share of the target that the headline may fall short of before the check finds a fault. A system the designer is
 * shown as a target must be able to pass it: calm-round with MigaSol's Spanish headline sits at 0.84 on the tall shape
 * and 0.85 on the portrait, because its round button rides the photograph's edge and takes ground rows, and a floor
 * above that would refuse the model for following the target. 0.80 still refuses every narrow-column case measured
 * (0.56 to 0.78).
 */
internal const val HEADLINE_FLOOR = 0.80

/**
 * The words area of each shape, in columns and rows, that the references give their headlines; it is what the repair
 * sentence asks for and what [referenceCopy] measures. The law is the references' capital heights (0.08 of the short
 * side in a square, a portrait and a landscape, 0.09 in the tall shape) at about 0.70 of a font size to a capital
 * height, which is a font size of 0.114 and 0.129 of the short side. The skyscraper has no law: its target is whatever
 * its reference area reaches. Measured with the example brands in both languages (PlanSmallHeadlineTest writes the
 * table), the fitter reaches the law in the landscape and the tall shape, and in a square and a portrait only at some
 * sizes and for some copy (a script type set); everywhere else it stops short of it, even in a much larger area, so
 * there the target is what the reference area reaches ([HeadlineReach.target] is the lesser of the two), and the check
 * asks for no more than the fitter can give. The portrait's width is the rules' own smallest (10), so a reference of 9
 * would never be wider than any legal area.
 */
internal val referenceWords: Map<AspectClass, Cells> = mapOf(
    AspectClass.SQUARE to Cells(cols = 7, rows = 6),
    AspectClass.PORTRAIT to Cells(cols = 10, rows = 5),
    AspectClass.TALL to Cells(cols = 10, rows = 5),
    AspectClass.LANDSCAPE to Cells(cols = 6, rows = 8),
    AspectClass.SKYSCRAPER to Cells(cols = 12, rows = 5)
)

/** The law of [shape] as a share of the shorter side, or null where there is none (the skyscraper). */
internal fun headlineLawOf(shape: AspectClass): Double? = when (shape) {
    AspectClass.SQUARE, AspectClass.PORTRAIT, AspectClass.LANDSCAPE -> HEADLINE_LAW
    AspectClass.TALL -> HEADLINE_LAW_TALL
    else -> null
}

/**
 * What the headline of [shape] is at one size in one language: [have] is its font size in the plan's words area, [can]
 * the size the same copy, type set and brand reach in the reference area, and [target] is the lesser of [can] and the
 * law's share of the [shortSide] (all in pixels).
 */
internal class HeadlineReach(
    val shape: AspectClass,
    val key: String,
    val have: Double,
    val can: Double,
    val target: Double,
    val shortSide: Double
) {
    val ratio: Double get() = if (target > 0.0) have / target else 1.0
}

/**
 * True when the words area of [shape] in [plan] holds an area of the reference size, as it is drawn: logo or no logo.
 */
internal fun holdsReferenceBySize(plan: LayoutPlan, shape: AspectClass): Boolean {
    val area = plan.layouts[shape]?.text?.area ?: return true
    val reference = referenceWords[shape] ?: return true

    return area.w >= reference.cols && area.h >= reference.rows
}

/**
 * The rows of the top of the words area of [shape] that the logo takes. The engine sets a column that the logo overlaps
 * sideways under the logo's last row (LayoutStacks.kt, belowLogo), so from the area's top to the bottom of the cells
 * the logo can take ([logoCells]) the words have no room; 0 where the logo is clear of the area, or the family has no
 * logo cells there.
 */
internal fun logoRowsTaken(plan: LayoutPlan, shape: AspectClass): Int {
    val layout = plan.layouts[shape] ?: return 0
    val area = layout.text.area
    val logo = logoCells(plan.type, shape, layout.logo) ?: return 0

    val sideways = area.x < logo.x + logo.w && logo.x < area.x + area.w
    val reaches = area.y < logo.y + logo.h && logo.y < area.y + area.h

    return if (sideways && reaches) minOf(area.h, logo.y + logo.h - area.y) else 0
}

/**
 * True when the words area of [shape] in [plan] already holds the reference in the rows the words can use: the rows
 * under the logo, where it overlaps the area.
 */
internal fun holdsReference(plan: LayoutPlan, shape: AspectClass): Boolean {
    val area = plan.layouts[shape]?.text?.area ?: return true
    val reference = referenceWords[shape] ?: return true

    return area.w >= reference.cols && area.h - logoRowsTaken(plan, shape) >= reference.rows
}

/**
 * The columns (rows) at which an area of [size] cells is tried along an axis of the grid: against the edge, one cell in
 * from it (the engine keeps the words off the artboard's own edge), and in the middle.
 */
private fun placementsAlong(size: Int, extra: Set<Int> = emptySet()): List<Int> =
    (setOf(0, 1, (GRID - size) / 2, GRID - size - 1, GRID - size) + extra).filter { it in 0..GRID - size }.sorted()

/**
 * [accepted] with the words of [shape] in an area of [reference] size at [x] and [y], for measuring only: the picture
 * and the panels are left out (they decide what the words may sit on, never how large the headline is), and everything
 * else (the type set, the eyebrow and the size word, the button, the legal line, the badge, the logo) stays as the plan
 * wrote it. Null when the plan will not compile so.
 */
internal fun referenceCopy(
    accepted: AcceptedPlan,
    shape: AspectClass,
    reference: Cells,
    x: Int,
    y: Int
): AcceptedPlan? {
    val layout = accepted.plan.layouts[shape] ?: return null

    val area = Area(
        x = x.coerceIn(0, GRID - reference.cols),
        y = y.coerceIn(0, GRID - reference.rows),
        w = reference.cols,
        h = reference.rows
    )
    val bare = layout.copy(
        picture = null,
        panels = emptyList(),
        text = layout.text.copy(area = area),
        button = layout.button.copy(straddle = false)
    )
    val plan = accepted.plan.copy(layouts = accepted.plan.layouts.with(shape, bare))

    return (compilePlan(plan, accepted.template.id) as? PlanResult.Ok)?.let { AcceptedPlan(plan, it.value) }
}

/**
 * The headline of [shape] at every size and language that the meter reads for it: what it is in [accepted], and what
 * the reference area reaches, which is the largest the fitter sets it in any of the places the reference area is tried
 * in ([referenceCopy], at the grid's edge, one cell in from it and in the middle, along both axes: the place where it
 * fits best, since an area against the artboard's edge loses its safe margin). A size at which either build draws no
 * headline says nothing and is left out; so is a shape whose reference copy will not compile anywhere. Empty for a
 * shape the plan does not write, or one with no reference.
 */
internal fun headlineReaches(accepted: AcceptedPlan, shape: AspectClass, meter: WordsMeter): List<HeadlineReach> {
    val reference = referenceWords[shape] ?: return emptyList()
    if (accepted.plan.layouts[shape] == null) return emptyList()

    val best = mutableMapOf<String, Double>()
    for (x in placementsAlong(reference.cols)) {
        for (y in placementsAlong(reference.rows, setOf(2, 3))) {
            val copy = referenceCopy(accepted, shape, reference, x, y) ?: continue

            for (reading in meter.read(copy.template, shape)) {
                if (reading.headline > (best[reading.key] ?: 0.0)) best[reading.key] = reading.headline
            }
        }
    }

    val law = headlineLawOf(shape)

    return meter.read(accepted.template, shape).mapNotNull { have ->
        val can = best[have.key] ?: return@mapNotNull null
        if (have.headline <= 0.0 || have.shortSide <= 0.0) return@mapNotNull null

        val target = if (law == null) can else minOf(can, law * have.shortSide)

        HeadlineReach(
            shape = shape,
            key = have.key,
            have = have.headline,
            can = can,
            target = target,
            shortSide = have.shortSide
        )
    }
}

/**
 * The size at which the headline of [shape] falls shortest of its target (the lowest ratio), or null where no size is
 * read.
 */
internal fun worstHeadline(accepted: AcceptedPlan, shape: AspectClass, meter: WordsMeter): HeadlineReach? =
    headlineReaches(accepted, shape, meter).minByOrNull { it.ratio }

/**
 * The sentence that tells the model what [reach] came to: the size the headline is set at, the size this copy can be,
 * and the area that lets it be that large.
 */
internal fun smallHeadlineSentence(reach: HeadlineReach): String {
    val reference = checkNotNull(referenceWords[reach.shape])
    return "${reach.shape.word}: ${headlineFigures(reach)}; " +
        "make the words area at least ${reference.cols} columns wide and ${reference.rows} rows high, by putting the " +
        "picture above, below or behind the words (on a panel) instead of beside them in a narrow column."
}

/**
 * The sentence for a words area that is large enough as drawn, whose top [rows] rows the logo takes: the words start
 * below the logo, or the area has those rows more.
 */
internal fun logoHeadlineSentence(reach: HeadlineReach, rows: Int): String {
    val noun = if (rows == 1) "row" else "rows"
    return "${reach.shape.word}: ${headlineFigures(reach)}; the logo takes the top $rows $noun of the words area, " +
        "which leaves the headline no room under it: " +
        "start the words below the logo, or give the area $rows more ${noun}."
}

private fun headlineFigures(reach: HeadlineReach): String {
    fun share(pixels: Double) = "%.1f".format(Locale.ROOT, 100 * pixels / reach.shortSide)

    return "the headline is set at ${share(reach.have)}% of the short side at the ${reach.key.substringBefore('/')} " +
        "size, and this copy can be set at ${share(reach.target)}%"
}

/**
 * Only the designer asks what the picture's place costs the headline (never checkPlan, so a stored plan still passes):
 * for every shape other than a banner, one sentence where the headline of [accepted] is set at less than
 * [HEADLINE_FLOOR] of its target at the size where it falls shortest. A shape whose words area already holds the
 * reference in the rows the logo leaves it ([holdsReference]) passes without a measurement. Where the area holds the
 * reference as drawn but the logo takes rows of it, the sentence is about the logo. Without a meter there is nothing to
 * measure and nothing is said.
 */
internal fun smallHeadlineProblems(accepted: AcceptedPlan, meter: WordsMeter?): List<String> {
    if (meter == null) return emptyList()

    return planShapes.mapNotNull { shape ->
        if (holdsReference(accepted.plan, shape)) return@mapNotNull null

        val taken = logoRowsTaken(accepted.plan, shape)
        val worst = worstHeadline(accepted, shape, meter)?.takeIf { it.ratio < HEADLINE_FLOOR }

        worst?.let { reach ->
            val aboutLogo = taken > 0 && holdsReferenceBySize(accepted.plan, shape)
            if (aboutLogo) logoHeadlineSentence(reach, taken) else smallHeadlineSentence(reach)
        }
    }
}
