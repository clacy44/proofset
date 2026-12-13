package io.github.clacy44.creative.pipeline.template.plan.fill

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import kotlin.math.roundToInt

// The fill rail. A plan the model wrote leaves cells of the grid in no area at all, and the engine compiles the
// twelfths as written, so a short text box means a small headline and a small window means a small picture. This mends
// the size of what a plan has, never its composition: the legal line goes to the frame's edge, the words take the free
// rows beside them, the picture takes the free room around it and the two are brought together. Every step is kept only
// when the written rules and the compiler still accept the plan, and a plan that is read from the store is never filled
// (compilePlan is not touched, so every stored plan keeps its digest).

/** The share of the grid, in cells, that the picture grows to: half of the 144. */
internal const val PICTURE_FILL_CELLS = 72

/** The start of the refusal that a picture step draws the picture no larger. */
internal const val NO_LARGER = "the picture is drawn no larger"

/** More cells than this in no area (30% of the 144) make a shape airy. */
const val AIRY_CELLS = 43

/** The steps of the fill, for the sentences that say which one was refused. */
enum class FillStep { LEGAL, WORDS, PICTURE, MEET, TRIM }

/**
 * A growth the rules refused: the [shape] and [step] it was tried in, and the [reason] (the sentence of the written
 * rules, or that the plan did not compile).
 */
data class FillRefusal(
    val shape: AspectClass,
    val step: FillStep,
    val reason: String
)

/**
 * The plan [accepted] after the fill: [shapes] are the shapes that changed, [mends] say what was done in each (one
 * sentence per shape), and [refusals] are the growths the written rules refused. A plan the fill changes nothing in
 * comes back as it was. [kept] are the shapes of a clearing of the full photographs ([clearFullPhotographs]) whose photograph was placed or cropped and whose layout is the one the words' fit chose: what the
 * fit told of such a layout is still true (ThenCleared.kt); empty for every other fill.
 */
class FilledPlan(
    val accepted: AcceptedPlan,
    val shapes: List<AspectClass>,
    val mends: List<Mend>,
    val refusals: List<FillRefusal>,
    val kept: List<AspectClass> = emptyList()
)

/**
 * [accepted] with every shape except the two banners filled. In the skyscraper, tall and portrait shapes the order is
 * the legal line, the picture, the words, the picture again; in the square and landscape shapes it is the legal line,
 * the words, the picture. Afterwards, where free rows or columns still lie between the words and the picture, whichever
 * of the two can take them grows until the two meet. A step that the written rules or the compiler refuse is not taken,
 * and the plan stays as it was before it. With a [meter] (the designer's, which reads the engine's own builds) the
 * words are measured and not guessed: they grow only where the headline comes out larger at some size, they give back
 * the rows or columns they do not use on the side that faces the picture (the picture takes them), and a step is kept
 * only when the headline is no smaller at any size and no line is left out or squeezed that was not before. A shape
 * whose result is worse than the plan as written at any size is left as it was written.
 */
fun fillPlan(accepted: AcceptedPlan, meter: WordsMeter? = null): FilledPlan {
    var current = accepted
    val mends = mutableListOf<Mend>()
    val refusals = mutableListOf<FillRefusal>()

    for (shape in planShapes) {
        val filler = ShapeFiller(current, shape, meter)
        filler.run()
        refusals += filler.refusals

        if (filler.changed) {
            current = filler.accepted
            mends += Mend(shape, MendKind.FILL, filler.sentence())
        }
    }

    return FilledPlan(
        accepted = current,
        shapes = mends.mapNotNull { it.shape },
        mends = mends,
        refusals = refusals.distinct()
    )
}

/** The cells of this area that lie on the artboard. */
internal fun Area.visibleCells(): Int {
    val columns = (minOf(x + w, GRID) - maxOf(x, 0)).coerceAtLeast(0)
    val rows = (minOf(y + h, GRID) - maxOf(y, 0)).coerceAtLeast(0)

    return columns * rows
}

internal val Area.bottom: Int get() = y + h

internal val Area.right: Int get() = x + w

/**
 * The areas of [layout] that hold something of their own: the picture, the words, the legal line, a button with an area
 * and the badge. Panels are the ground and are not counted.
 */
internal fun areasOf(layout: ShapeLayout): List<Area> = listOfNotNull(
    layout.picture?.area,
    layout.text.area,
    layout.legal.area,
    layout.button.area,
    layout.badge?.area
)

/** The cells of the grid that lie in none of [layout]'s occupied areas (see [occupiedAreas]): (column, row) pairs. */
internal fun freeCells(layout: ShapeLayout): List<Pair<Int, Int>> {
    val areas = occupiedAreas(layout)
    val cells = (0 until GRID).flatMap { row -> (0 until GRID).map { col -> col to row } }

    return cells.filter { (col, row) ->
        areas.none { area ->
            val inColumns = col >= area.x && col < area.right
            val inRows = row >= area.y && row < area.bottom
            inColumns && inRows
        }
    }
}

/**
 * The sentences, one for each shape the plan writes, that say the shape is airy: more than [AIRY_CELLS] of its 144
 * cells lie in no area and under no device. Each names the empty rows, or the empty columns where no whole row is
 * empty, and asks for them to be given to the picture or the words. Only the designer asks this; the written rules
 * never do, so a stored plan still passes.
 */
fun airyProblems(plan: LayoutPlan): List<String> = planShapes.mapNotNull { shape ->
    val layout = plan.layouts[shape] ?: return@mapNotNull null
    val free = freeCells(layout)

    if (free.size <= AIRY_CELLS)
        return@mapNotNull null

    val percent = (free.size * 100.0 / (GRID * GRID)).roundToInt()
    val rows = longestRun((0 until GRID).filter { row -> free.count { (_, freeRow) -> freeRow == row } == GRID })
    val columns = longestRun((0 until GRID).filter { col -> free.count { (freeCol, _) -> freeCol == col } == GRID })

    val where = when {
        rows != null -> "; " + runWords("rows", rows) + " empty"
        columns != null -> "; " + runWords("columns", columns) + " empty"
        else -> ""
    }

    "${shape.word}: $percent% of the grid holds nothing$where: give them to the picture or the words."
}

/** The longest run of consecutive numbers in the sorted [values], as its first and last; null when there is none. */
private fun longestRun(values: List<Int>): IntRange? {
    var best: IntRange? = null
    var start: Int? = null

    for ((index, value) in values.withIndex()) {
        if (start == null)
            start = value

        if (index == values.lastIndex || values[index + 1] != value + 1) {
            val run = start..value

            if (best == null || run.count() > best.count())
                best = run

            start = null
        }
    }

    return best
}

private fun runWords(what: String, run: IntRange): String =
    if (run.first == run.last) "${what.removeSuffix("s")} ${run.first} is" else "$what ${run.first} to ${run.last} are"

/** True when this area holds the whole of [other]. */
internal fun Area.holdsAll(other: Area) = x <= other.x && y <= other.y && right >= other.right && bottom >= other.bottom

/** An [area][Area] one cell larger, and the [strip] of cells it takes. */
internal data class AreaStep(
    val larger: Area,
    val strip: Area
)

/**
 * [area] one cell larger on the side that faces [other], and the strip of cells it takes, when the two stand in line
 * (they share columns, or rows) with two cells or more between them; null otherwise, which is when they meet within one
 * cell or do not face each other.
 */
internal fun stepToward(area: Area, other: Area): AreaStep? {
    val sharesColumns = area.x < other.right && other.x < area.right
    val sharesRows = area.y < other.bottom && other.y < area.bottom

    return when {
        sharesColumns && other.y - area.bottom >= 2 -> AreaStep(
            area.copy(h = area.h + 1),
            Area(x = area.x, y = area.bottom, w = area.w, h = 1)
        )

        sharesColumns && area.y - other.bottom >= 2 -> AreaStep(
            area.copy(y = area.y - 1, h = area.h + 1),
            Area(x = area.x, y = area.y - 1, w = area.w, h = 1)
        )

        sharesRows && other.x - area.right >= 2 -> AreaStep(
            area.copy(w = area.w + 1),
            Area(x = area.right, y = area.y, w = 1, h = area.h)
        )

        sharesRows && area.x - other.right >= 2 -> AreaStep(
            area.copy(x = area.x - 1, w = area.w + 1),
            Area(x = area.x - 1, y = area.y, w = 1, h = area.h)
        )
        else -> null
    }
}
