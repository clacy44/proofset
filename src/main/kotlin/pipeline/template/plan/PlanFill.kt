package io.github.clacy44.creative.pipeline.template.plan

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.fit.Side
import io.github.clacy44.creative.pipeline.template.plan.fit.acceptedOrNull
import io.github.clacy44.creative.pipeline.template.plan.fit.grownInto
import io.github.clacy44.creative.pipeline.template.plan.rules.logoCells
import kotlin.math.roundToInt

// The fill rail. A plan the model wrote leaves cells of the grid in no area at all, and the engine compiles the
// twelfths as written, so a short text box means a small headline and a small window means a small picture. This mends
// the size of what a plan has, never its composition: the legal line goes to the frame's edge, the words take the free
// rows beside them, the picture takes the free room around it and the two are brought together. Every step is kept only
// when the written rules and the compiler still accept the plan, and a plan that is read from the store is never filled
// (compilePlan is not touched, so every stored plan keeps its digest).

/** The share of the grid, in cells, that the picture grows to: half of the 144. */
private const val PICTURE_FILL_CELLS = 72

/** The start of the refusal that a picture step draws the picture no larger. */
private const val NO_LARGER = "the picture is drawn no larger"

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
 * comes back as it was.
 */
class FilledPlan(
    val accepted: AcceptedPlan,
    val shapes: List<AspectClass>,
    val mends: List<Mend>,
    val refusals: List<FillRefusal>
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
    return FilledPlan(current, mends.mapNotNull { it.shape }, mends, refusals.distinct())
}

/** The cells of this area that lie on the artboard. */
internal fun Area.visibleCells(): Int = (minOf(x + w, GRID) - maxOf(x, 0)).coerceAtLeast(0) * (minOf(y + h, GRID) - maxOf(y, 0)).coerceAtLeast(0)

private val Area.bottom: Int get() = y + h

private val Area.right: Int get() = x + w

/**
 * The areas of [layout] that hold something of their own: the picture, the words, the legal line, a button with an area
 * and the badge. Panels are the ground and are not counted.
 */
private fun areasOf(layout: ShapeLayout): List<Area> = listOfNotNull(
    layout.picture?.area,
    layout.text.area,
    layout.legal.area,
    layout.button.area,
    layout.badge?.area
)

/** The cells of the grid that lie in none of [layout]'s areas: (column, row) pairs. */
internal fun freeCells(layout: ShapeLayout): List<Pair<Int, Int>> {
    val areas = areasOf(layout)
    return (0 until GRID).flatMap { row -> (0 until GRID).map { col -> col to row } }.filter { (col, row) -> areas.none { col >= it.x && col < it.right && row >= it.y && row < it.bottom } }
}

/**
 * The sentences, one for each shape the plan writes, that say the shape is airy: more than [AIRY_CELLS] of its 144
 * cells lie in no area. Each names the empty rows, or the empty columns where no whole row is empty, and asks for them
 * to be given to the picture or the words. Only the designer asks this; the written rules never do, so a stored plan
 * still passes.
 */
fun airyProblems(plan: LayoutPlan): List<String> = planShapes.mapNotNull { shape ->
    val layout = plan.layouts[shape] ?: return@mapNotNull null
    val free = freeCells(layout)
    if (free.size <= AIRY_CELLS) return@mapNotNull null
    val percent = (free.size * 100.0 / (GRID * GRID)).roundToInt()
    val rows = longestRun((0 until GRID).filter { row -> free.count { it.second == row } == GRID })
    val columns = longestRun((0 until GRID).filter { col -> free.count { it.first == col } == GRID })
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
    for ((i, v) in values.withIndex()) {
        if (start == null) start = v
        if (i == values.lastIndex || values[i + 1] != v + 1) {
            val run = start..v
            if (best == null || run.count() > best.count()) best = run
            start = null
        }
    }
    return best
}

private fun runWords(what: String, run: IntRange): String = if (run.first == run.last) "${what.removeSuffix("s")} ${run.first} is" else "$what ${run.first} to ${run.last} are"

/**
 * One shape being filled: the plan as it stands, and the steps, each kept only when the rules still accept the plan.
 */
private class ShapeFiller(
    private val start: AcceptedPlan,
    val shape: AspectClass,
    private val meter: WordsMeter? = null
) {
    var accepted: AcceptedPlan = start
    private var reading: List<WordsReading> = emptyList()
    val refusals = mutableListOf<FillRefusal>()
    private val first: ShapeLayout = checkNotNull(start.plan.layouts[shape])
    private val layout: ShapeLayout get() = checkNotNull(accepted.plan.layouts[shape])

    val changed: Boolean get() = layout != first

    /**
     * How a step is judged: by the written rules alone, or besides by the engine's builds (no worse), or by them with
     * the headline larger at some size (benefit), or with the picture's subject larger (picture).
     */
    private enum class Check { RULES, NO_WORSE, BENEFIT, PICTURE }

    fun run() {
        if (meter != null) return runMeasured(meter)
        legalToEdge()
        if (shape == AspectClass.SQUARE || shape == AspectClass.LANDSCAPE) {
            growWords()
            growPicture()
        } else {
            growPicture()
            growWords()
            growPicture()
        }
        meet()
    }

    /**
     * The fill with the engine's builds: the legal line, the words where the headline gains, what the words cannot use
     * handed to the picture, and a last check against the plan as written.
     */
    private fun runMeasured(meter: WordsMeter) {
        val baseline = meter.read(start.template, shape)
        reading = baseline
        legalToEdge()
        val stacked = shape != AspectClass.SQUARE && shape != AspectClass.LANDSCAPE
        if (stacked) growPictureMeasured()
        growWordsMeasured()
        slideWords()
        trimWords()
        growPictureMeasured()
        meet()
        val reason = worsened(baseline, meter.read(accepted.template, shape))
        if (reason != null) {
            refusals += FillRefusal(shape, FillStep.TRIM, "the fill is not kept in this shape: $reason")
            accepted = start
        }
    }

    /** The sentence that says what the fill did in this shape. */
    fun sentence(): String {
        val parts = mutableListOf<String>()
        if (layout.legal.area != first.legal.area) parts += "the legal line moved from row ${first.legal.area.y} to row ${layout.legal.area.y}"
        val before = first.text.area
        val after = layout.text.area
        if (before != after) parts += "the words went from ${before.w} by ${before.h} to ${after.w} by ${after.h} cells"
        val picture = first.picture?.area
        val grown = layout.picture?.area
        if (picture != null && grown != null && picture != grown) parts += "the picture grew from ${picture.visibleCells()} to ${grown.visibleCells()} cells"
        return "${shape.word}: the studio filled the free room: " + parts.joinToString("; ") + "."
    }

    /**
     * Takes [next] as the layout of this shape when the written rules and the compiler accept the plan with it;
     * otherwise records the refusal.
     */
    private fun take(next: ShapeLayout, step: FillStep, check: Check = Check.RULES): Boolean {
        val plan = accepted.plan.copy(layouts = accepted.plan.layouts.with(shape, next))
        val problems = checkPlan(plan)
        if (problems.isNotEmpty()) {
            refusals += FillRefusal(shape, step, problems.first())
            return false
        }
        val made = acceptedOrNull(plan, accepted)
        if (made == null) {
            refusals += FillRefusal(shape, step, "the plan does not compile")
            return false
        }
        if (meter != null && check != Check.RULES) {
            val now = meter.read(made.template, shape)
            val worse = worsened(reading, now)
            if (worse != null) {
                refusals += FillRefusal(shape, step, worse)
                return false
            }
            if (check == Check.BENEFIT && !headlineLarger(reading, now)) {
                refusals += FillRefusal(shape, step, "the headline comes out no larger at any size")
                return false
            }
            if (check == Check.PICTURE && !subjectLarger(reading, now)) {
                refusals += FillRefusal(
                    shape,
                    step,
                    "$NO_LARGER at any size: its subject takes the same room in the larger window"
                )
                return false
            }
            reading = now
        }
        accepted = made
        return true
    }

    /**
     * The first of [options] that [take] accepts. When none is, only the first refusal is kept, since the others say
     * the same of the same step. With [ranked] the options are in the order of what is wanted (the legal line's rows,
     * the edge first), so the first refusal is kept when a later one is taken: it says why the best was not.
     */
    private fun takeFirst(
        options: List<ShapeLayout>,
        step: FillStep,
        ranked: Boolean = false,
        check: Check = Check.RULES
    ): Boolean {
        val mark = refusals.size
        for ((i, option) in options.withIndex()) {
            if (take(option, step, check)) {
                val keep = if (ranked && i > 0) mark + 1 else mark
                while (refusals.size > keep) refusals.removeAt(refusals.lastIndex)
                return true
            }
        }
        while (refusals.size > mark + 1) refusals.removeAt(refusals.lastIndex)
        return false
    }

    /** True when no area of this layout other than the ones in [except] shares a cell with [strip]. */
    private fun isFree(strip: Area, vararg except: Area?): Boolean = areasOf(layout)
        .filter { area -> except.none { it === area } }
        .none { it.shares(strip) }

    /**
     * The legal line to the frame's edge. Below the words it goes as far down as the rules let it (the lowest row where
     * its cells are in no other area). Between the words and the picture it goes to the edge beyond whichever of the
     * two has free cells there, the bottom edge first, so that it never ends between the headline and the photograph.
     */
    private fun legalToEdge() {
        val legal = layout.legal.area
        val text = layout.text.area
        val picture = layout.picture?.area
        val columnsOverlap = { other: Area -> legal.x < other.right && other.x < legal.right }
        val between = picture != null && columnsOverlap(text) && columnsOverlap(picture) &&
            ((legal.y >= text.bottom && legal.bottom <= picture.y) || (legal.y >= picture.bottom && legal.bottom <= text.y))
        val below = legal.y >= text.bottom
        if (!between && !below) return
        val candidates = if (between) listOf(GRID - legal.h, 0) else (GRID - legal.h downTo legal.y + 1).toList()
        // The logo's corner is no place for the legal line either: the engine would leave the line out.
        val logo = logoCells(accepted.plan.type, shape, layout.logo)
        val free = candidates.filter { y ->
            val there = Area(legal.x, y, legal.w, legal.h)
            y != legal.y && isFree(there, layout.legal.area) && logo?.shares(there) != true
        }
        if (free.isEmpty()) {
            refusals += FillRefusal(shape, FillStep.LEGAL, "no row at the frame's edge is free of the picture, the words, the button, the badge and the logo's corner")
            return
        }
        takeFirst(
            free.map { y -> layout.copy(legal = layout.legal.copy(area = legal.copy(y = y))) },
            FillStep.LEGAL,
            ranked = true,
            check = Check.NO_WORSE
        )
    }

    /**
     * The words one row at a time, below first and then above, into rows whose cells across the words' columns are in
     * no other area, until the rules or another area stop them. There is no count of rows to stop at: a count would let
     * a second fill grow the words again, and the fill is the same plan when it is run on its own answer.
     */
    private fun growWords() {
        repeat(GRID) {
            val text = layout.text.area
            val below = Area(text.x, text.bottom, text.w, 1)
            val above = Area(text.x, text.y - 1, text.w, 1)
            val options = buildList {
                if (text.bottom < GRID && isFree(below, layout.text.area)) add(text.copy(h = text.h + 1))
                if (text.y > 0 && isFree(above, layout.text.area)) add(text.copy(y = text.y - 1, h = text.h + 1))
            }
            if (!takeFirst(options.map { layout.copy(text = layout.text.copy(area = it)) }, FillStep.WORDS)) return
        }
    }

    /**
     * The words one cell at a time into free rows and columns, below, above, to the right and to the left, and only
     * where the headline comes out larger at some size and smaller at none: a headline at its ceiling gains nothing
     * from room, so the words do not take it.
     */
    private fun growWordsMeasured() {
        repeat(2 * GRID) {
            val text = layout.text.area
            val options = buildList {
                if (text.bottom < GRID && isFree(Area(text.x, text.bottom, text.w, 1), layout.text.area)) add(
                    text.copy(h = text.h + 1)
                )
                if (text.y > 0 && isFree(Area(text.x, text.y - 1, text.w, 1), layout.text.area)) add(
                    text.copy(y = text.y - 1, h = text.h + 1)
                )
                if (text.right < GRID && isFree(Area(text.right, text.y, 1, text.h), layout.text.area)) add(
                    text.copy(w = text.w + 1)
                )
                if (text.x > 0 && isFree(Area(text.x - 1, text.y, 1, text.h), layout.text.area)) add(
                    text.copy(x = text.x - 1, w = text.w + 1)
                )
            }
            if (!takeFirst(options.map { layout.copy(text = layout.text.copy(area = it)) }, FillStep.WORDS, check = Check.BENEFIT)) return
        }
    }

    /**
     * What the words cannot use goes back to the picture. A row (or, side by side, a column) is cut from the words'
     * area on the side that faces the picture, so that the words stay against the legal line or the far edge, for as
     * long as the headline is no smaller at any size and no line is left out or squeezed. A panel that is only the
     * ground of the words, with nothing
     * else of the layout on the strip, is cut with them; where another area lies on it the panel stays and the refusal says so.
     */
    private fun trimWords() {
        repeat(GRID) {
            val picture = layout.picture?.area ?: return
            val text = layout.text.area
            val sharesColumns = text.x < picture.right && picture.x < text.right
            val sharesRows = text.y < picture.bottom && picture.y < text.bottom
            val cut = when {
                sharesColumns && !sharesRows -> if (picture.y < text.y) Facing.TOP else Facing.BOTTOM
                sharesRows && !sharesColumns -> if (picture.x < text.x) Facing.LEFT else Facing.RIGHT
                else -> return
            }
            val smaller = cut.of(text) ?: return
            val gap = cut.gapBetween(picture, text)
            var legal = layout.legal
            if (gap != null && listOfNotNull(layout.legal.area, layout.button.area, layout.badge?.area).any { it.shares(gap) }) {
                // The legal line between the two stays against the words, so it follows the cut; the button or the
                // badge between them cannot move.
                val followed = cut.followed(layout.legal.area, text).takeIf { layout.button.area?.shares(gap) != true && layout.badge?.area?.shares(gap) != true }
                if (followed == null) {
                    refusals += FillRefusal(shape, FillStep.TRIM, "the legal line, the button or the badge lies between the words and the picture, so the rows the words do not use cannot go to the picture")
                    return
                }
                legal = legal.copy(area = followed)
            }
            val next = layout.copy(
                text = layout.text.copy(area = smaller),
                legal = legal,
                panels = trimmedPanels(cut, text)
            )
            if (!takeFirst(listOf(next), FillStep.TRIM, check = Check.NO_WORSE)) return
        }
    }

    /**
     * The words slide to the far side of the free room that lies behind them, away from the picture, against the legal
     * line or the edge, so that the rows they leave next to the picture go to the picture (which the next step gives
     * them). The ground of the words moves with them where the rules want it: cut from the picture's side as well, or
     * only grown on the far side, or left; the headline must be no smaller at any size and no line left out or
     * squeezed.
     */
    private fun slideWords() {
        val picture = layout.picture?.area ?: return
        val text = layout.text.area
        val cut = facingOf(picture, text) ?: return
        // The rows the words leave are the picture's only where nothing stands between the two: a legal line, a button
        // or the badge there takes them instead (trimWords hands those on).
        val gap = when (cut) {
            Facing.TOP -> Area(0, picture.bottom, GRID, text.y - picture.bottom)
            Facing.BOTTOM -> Area(0, text.bottom, GRID, picture.y - text.bottom)
            Facing.LEFT -> Area(picture.right, 0, text.x - picture.right, GRID)
            Facing.RIGHT -> Area(text.right, 0, picture.x - text.right, GRID)
        }
        if (gap.w > 0 && gap.h > 0 && listOfNotNull(layout.legal.area, layout.button.area, layout.badge?.area).any { it.shares(gap) }) return
        var room = 0
        while (room < GRID && cut.awayStrip(text, room + 1)?.let { isFree(it, layout.text.area) } == true) room++
        if (room == 0) return
        val options = (room downTo 1).flatMap { k ->
            val moved = cut.slid(text, k)
            listOf(true, false, null).mapNotNull { mode ->
                val panels = if (mode == null) layout.panels else slidPanels(cut, text, moved, k, trimNear = mode)
                layout.copy(text = layout.text.copy(area = moved), panels = panels).takeIf { mode != null || it.panels == layout.panels }
            }
        }
        takeFirst(options, FillStep.TRIM, check = Check.NO_WORSE)
    }

    /**
     * The panels with the ground of the words kept under [moved]: grown on the far side to hold it, and with [trimNear]
     * cut by [k] from the side of the picture where it hugged the words.
     */
    private fun slidPanels(cut: Facing, text: Area, moved: Area, k: Int, trimNear: Boolean): List<Panel> = layout.panels.map { panel ->
        val ground = (panel.shape == PanelShape.RECT || panel.shape == PanelShape.ROUNDED) && panel.opacity == MAX_OPACITY && panel.color != Role.SECONDARY
        if (!ground || !panel.area.holdsAll(text)) return@map panel
        var area = panel.area
        if (trimNear && cut.hugs(area, text)) repeat(k) { area = cut.of(area) ?: area }
        if (!area.holdsAll(moved)) area = cut.grownToHold(area, moved)
        panel.copy(area = area)
    }

    /**
     * The side of the words that faces the picture, when the two stand in line (they share columns, or rows) and do not
     * overlap; null otherwise.
     */
    private fun facingOf(picture: Area, text: Area): Facing? {
        val sharesColumns = text.x < picture.right && picture.x < text.right
        val sharesRows = text.y < picture.bottom && picture.y < text.bottom
        return when {
            sharesColumns && !sharesRows -> if (picture.y < text.y) Facing.TOP else Facing.BOTTOM
            sharesRows && !sharesColumns -> if (picture.x < text.x) Facing.LEFT else Facing.RIGHT
            else -> null
        }
    }

    /**
     * The panels of the layout with the ground of the words cut by the same strip as the words, where the strip is
     * clear of every other area.
     */
    private fun trimmedPanels(cut: Facing, text: Area): List<Panel> = layout.panels.map { panel ->
        val ground = (panel.shape == PanelShape.RECT || panel.shape == PanelShape.ROUNDED) && panel.opacity == MAX_OPACITY && panel.color != Role.SECONDARY
        if (!ground || !panel.area.holdsAll(text) || !cut.hugs(panel.area, text)) return@map panel
        val strip = cut.stripOf(panel.area)
        val others = listOfNotNull(layout.legal.area, layout.button.area, layout.badge?.area)
        if (others.any { it.shares(strip) }) {
            refusals += FillRefusal(shape, FillStep.TRIM, "a panel that is the ground of the words also holds the legal line, the button or the badge, so it is not cut with the words")
            return@map panel
        }
        panel.copy(area = cut.of(panel.area) ?: panel.area)
    }

    /**
     * What a step that meets the picture is judged by: the written rules, and with a meter the engine's builds besides
     * (the words set no worse, the picture's subject drawn no smaller).
     */
    private val onlyIfNoWorse: Check get() = if (meter != null) Check.NO_WORSE else Check.RULES

    /**
     * The picture takes the room first where its subject is drawn larger at some size (and smaller at none), and what
     * room is left where its subject is drawn no smaller: a window that is made wider than its mask or its product can
     * use adds cells and nothing more, which is harmless and fills the grid, but it never goes before a step that makes
     * the picture larger.
     */
    private fun growPictureMeasured() {
        val mark = refusals.size
        growPicture(Check.PICTURE)
        // A refusal that says only that the step drew the picture no larger is not kept: the second pass takes those
        // steps where it can.
        for (i in refusals.lastIndex downTo mark) if (refusals[i].step == FillStep.PICTURE && refusals[i].reason.startsWith(NO_LARGER)) refusals.removeAt(i)
        growPicture(Check.NO_WORSE)
    }

    /**
     * The picture into the room the words, the legal line, the button and the badge leave, until it holds half the
     * grid; every free side at once, or one side at a time where the rules refuse that.
     */
    private fun growPicture(check: Check = Check.RULES) {
        while (true) {
            val picture = layout.picture ?: return
            if (picture.area.visibleCells() >= PICTURE_FILL_CELLS) return
            val room = listOfNotNull(layout.text.area, layout.legal.area, layout.button.area, layout.badge?.area)
            val steps = listOfNotNull(picture.area.grownInto(room, Side.entries.toSet())) + Side.entries.mapNotNull { picture.area.grownInto(room, setOf(it)) }
            if (steps.isEmpty()) {
                refusals += FillRefusal(shape, FillStep.PICTURE, "no free room beside the picture: the words, the legal line, the button or the badge lie next to it, or it reaches the edges")
                return
            }
            if (!takeFirst(steps.map { layout.copy(picture = picture.copy(area = it)) }, FillStep.PICTURE, check = check)) return
        }
    }

    /**
     * Where free rows (or, side by side, free columns) still lie between the words and the picture, whichever can take
     * them grows, the picture first, until at most one cell lies between.
     */
    private fun meet() {
        repeat(GRID) {
            val picture = layout.picture ?: return
            val text = layout.text.area
            val byPicture = stepToward(picture.area, text) ?: return
            if (isFree(byPicture.second, picture.area) && takeFirst(listOf(layout.copy(picture = picture.copy(area = byPicture.first))), FillStep.MEET, check = onlyIfNoWorse)) return@repeat
            // The measured fill gave these rows back to the picture on purpose, so the words do not take them again.
            if (meter != null) return
            val byWords = stepToward(text, picture.area)
            val taken = byWords != null && isFree(byWords.second, layout.text.area) && takeFirst(listOf(layout.copy(text = layout.text.copy(area = byWords.first))), FillStep.MEET)
            if (!taken) return
        }
    }
}

/** The side of the words' area that faces the picture, the one a row or a column is cut from. */
private enum class Facing {
    TOP, BOTTOM, LEFT, RIGHT;

    /** [area] one cell smaller on this side, or null when it has no cell to spare. */
    fun of(area: Area): Area? = when (this) {
        TOP -> area.takeIf { it.h > 1 }?.copy(y = area.y + 1, h = area.h - 1)
        BOTTOM -> area.takeIf { it.h > 1 }?.copy(h = area.h - 1)
        LEFT -> area.takeIf { it.w > 1 }?.copy(x = area.x + 1, w = area.w - 1)
        RIGHT -> area.takeIf { it.w > 1 }?.copy(w = area.w - 1)
    }

    /** The strip of [area] that [of] takes away. */
    fun stripOf(area: Area): Area = when (this) {
        TOP -> Area(area.x, area.y, area.w, 1)
        BOTTOM -> Area(area.x, area.bottom - 1, area.w, 1)
        LEFT -> Area(area.x, area.y, 1, area.h)
        RIGHT -> Area(area.right - 1, area.y, 1, area.h)
    }

    /** [area] moved [k] cells away from the picture that faces this side. */
    fun slid(area: Area, k: Int): Area = when (this) {
        TOP -> area.copy(y = area.y + k)
        BOTTOM -> area.copy(y = area.y - k)
        LEFT -> area.copy(x = area.x + k)
        RIGHT -> area.copy(x = area.x - k)
    }

    /**
     * The strip of one cell that lies [n] cells beyond [area] on the side away from the picture, or null when it is off
     * the grid.
     */
    fun awayStrip(area: Area, n: Int): Area? = when (this) {
        TOP -> Area(area.x, area.bottom + n - 1, area.w, 1)
        BOTTOM -> Area(area.x, area.y - n, area.w, 1)
        LEFT -> Area(area.right + n - 1, area.y, 1, area.h)
        RIGHT -> Area(area.x - n, area.y, 1, area.h)
    }.takeIf { it.x >= 0 && it.y >= 0 && it.right <= GRID && it.bottom <= GRID }

    /** [panel] grown on the side away from the picture until it holds [moved]. */
    fun grownToHold(panel: Area, moved: Area): Area = when (this) {
        TOP -> panel.copy(h = maxOf(panel.h, moved.bottom - panel.y))
        BOTTOM -> maxOf(panel.bottom, moved.bottom).let { bottom -> panel.copy(y = minOf(panel.y, moved.y), h = bottom - minOf(panel.y, moved.y)) }
        LEFT -> panel.copy(w = maxOf(panel.w, moved.right - panel.x))
        RIGHT -> maxOf(panel.right, moved.right).let { right -> panel.copy(x = minOf(panel.x, moved.x), w = right - minOf(panel.x, moved.x)) }
    }

    /**
     * The legal line [legal] one cell further toward the words' [text], when it lies against the words on the side of
     * this cut and is one cell high; null otherwise.
     */
    fun followed(legal: Area, text: Area): Area? = when {
        legal.h != 1 -> null
        this == TOP && legal.bottom == text.y -> legal.copy(y = legal.y + 1)
        this == BOTTOM && legal.y == text.bottom -> legal.copy(y = legal.y - 1)
        else -> null
    }

    /**
     * The cells that lie between the [picture] and the words' [text] on this side, in the picture's rows or columns;
     * null when none do (the two touch or overlap there).
     */
    fun gapBetween(picture: Area, text: Area): Area? = when (this) {
        TOP -> Area(picture.x, picture.bottom, picture.w, text.y - picture.bottom)
        BOTTOM -> Area(picture.x, text.bottom, picture.w, picture.y - text.bottom)
        LEFT -> Area(picture.right, picture.y, text.x - picture.right, picture.h)
        RIGHT -> Area(text.right, picture.y, picture.x - text.right, picture.h)
    }.takeIf { it.w > 0 && it.h > 0 }

    /**
     * True when the edge of [panel] on this side lies on the words' [text] edge or one cell beyond it: the panel hugs
     * the words there.
     */
    fun hugs(panel: Area, text: Area): Boolean = when (this) {
        TOP -> panel.y in (text.y - 1)..text.y
        BOTTOM -> panel.bottom in text.bottom..(text.bottom + 1)
        LEFT -> panel.x in (text.x - 1)..text.x
        RIGHT -> panel.right in text.right..(text.right + 1)
    }
}

/** True when this area holds the whole of [other]. */
private fun Area.holdsAll(other: Area) = x <= other.x && y <= other.y && right >= other.right && bottom >= other.bottom

/**
 * [area] one cell larger on the side that faces [other], and the strip of cells it takes, when the two stand in line
 * (they share columns, or rows) with two cells or more between them; null otherwise, which is when they meet within one
 * cell or do not face each other.
 */
private fun stepToward(area: Area, other: Area): Pair<Area, Area>? {
    val sharesColumns = area.x < other.right && other.x < area.right
    val sharesRows = area.y < other.bottom && other.y < area.bottom
    return when {
        sharesColumns && other.y - area.bottom >= 2 -> area.copy(h = area.h + 1) to Area(area.x, area.bottom, area.w, 1)
        sharesColumns && area.y - other.bottom >= 2 -> area.copy(y = area.y - 1, h = area.h + 1) to Area(area.x, area.y - 1, area.w, 1)
        sharesRows && other.x - area.right >= 2 -> area.copy(w = area.w + 1) to Area(area.right, area.y, 1, area.h)
        sharesRows && area.x - other.right >= 2 -> area.copy(x = area.x - 1, w = area.w + 1) to Area(area.x - 1, area.y, 1, area.h)
        else -> null
    }
}
