package io.github.clacy44.creative.pipeline.template.plan.fill

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.Side
import io.github.clacy44.creative.pipeline.template.plan.fit.acceptedOrNull
import io.github.clacy44.creative.pipeline.template.plan.fit.grownInto
import io.github.clacy44.creative.pipeline.template.plan.mend.with
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.logoCells
import io.github.clacy44.creative.pipeline.template.plan.rules.shares
import io.github.clacy44.creative.pipeline.template.plan.rules.word

/**
 * One shape being filled: the plan as it stands, and the steps, each kept only when the rules still accept the plan.
 */
internal class ShapeFiller(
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
        if (meter != null)
            return runMeasured(meter)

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

    /** The sentence that says what the fill did in this shape. */
    fun sentence(): String {
        val parts = mutableListOf<String>()

        if (layout.legal.area != first.legal.area)
            parts += "the legal line moved from row ${first.legal.area.y} to row ${layout.legal.area.y}"

        val before = first.text.area
        val after = layout.text.area

        if (before != after)
            parts += "the words went from ${before.w} by ${before.h} to ${after.w} by ${after.h} cells"

        val picture = first.picture?.area
        val grown = layout.picture?.area

        if (picture != null && grown != null && picture != grown)
            parts += "the picture grew from ${picture.visibleCells()} to ${grown.visibleCells()} cells"

        return "${shape.word}: the studio filled the free room: " + parts.joinToString("; ") + "."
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

        if (stacked)
            growPictureMeasured()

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
                refusals += FillRefusal(shape, step, "$NO_LARGER at any size: its subject takes the same room in the larger window")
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

                while (refusals.size > keep)
                    refusals.removeAt(refusals.lastIndex)

                return true
            }
        }

        while (refusals.size > mark + 1)
            refusals.removeAt(refusals.lastIndex)

        return false
    }

    /**
     * True when no occupied area of this layout (its areas and its devices) other than the ones in [except] shares a
     * cell with [strip].
     */
    private fun isFree(strip: Area, vararg except: Area?): Boolean = occupiedAreas(layout)
        .filter { area -> except.none { it === area } }
        .none { it.shares(strip) }

    /**
     * The legal line to the frame's edge. Below the words it goes as far down as the rules let it (the lowest row where
     * its cells are in no other area). Between the words and the picture it goes to the edge beyond whichever of the
     * two has free cells there, the bottom edge first, so that it never ends between the headline and the photograph.
     * Where it stops short of the edge, a refusal says what held the rows beyond it.
     */
    private fun legalToEdge() {
        val legal = layout.legal.area
        val text = layout.text.area
        val picture = layout.picture?.area
        val columnsOverlap = { other: Area -> legal.x < other.right && other.x < legal.right }

        val between =
            picture != null &&
            columnsOverlap(text) &&
            columnsOverlap(picture) &&
            ((legal.y >= text.bottom && legal.bottom <= picture.y) || (legal.y >= picture.bottom && legal.bottom <= text.y))

        val below = legal.y >= text.bottom

        if (!between && !below)
            return

        val candidates = if (between) listOf(GRID - legal.h, 0) else (GRID - legal.h downTo legal.y + 1).toList()

        // The logo's corner is no place for the legal line either: the engine would leave the line out.
        val logo = logoCells(accepted.plan.type, shape, layout.logo)
        val free = candidates.filter { y ->
            val there = Area(x = legal.x, y = y, w = legal.w, h = legal.h)
            y != legal.y && isFree(there, layout.legal.area) && logo?.shares(there) != true
        }

        if (free.isEmpty()) {
            refusals += FillRefusal(shape, FillStep.LEGAL, "no row at the frame's edge is free of the picture, the words, the button, the badge and the logo's corner")
            return
        }

        val mark = refusals.size
        takeFirst(
            options = free.map { y -> layout.copy(legal = layout.legal.copy(area = legal.copy(y = y))) },
            step = FillStep.LEGAL,
            ranked = true,
            check = Check.NO_WORSE
        )

        // A row that was left out above is the reason the line stopped short of the edge: say so when no refusal does.
        val stopped = layout.legal.area
        val onEdge = stopped.y == 0 || stopped.bottom == GRID || stopped.x == 0 || stopped.right == GRID

        if (refusals.size == mark && !onEdge)
            refusals += FillRefusal(shape, FillStep.LEGAL, "the legal line stops at row ${stopped.y}: the rows beyond it are not free of the picture, the words, the button, the badge and the logo's corner")
    }

    /**
     * The words one row at a time, below first and then above, into rows whose cells across the words' columns are in
     * no other area, until the rules or another area stop them. There is no count of rows to stop at: a count would let
     * a second fill grow the words again, and the fill is the same plan when it is run on its own answer.
     */
    private fun growWords() {
        repeat(GRID) {
            val text = layout.text.area
            val below = Area(x = text.x, y = text.bottom, w = text.w, h = 1)
            val above = Area(x = text.x, y = text.y - 1, w = text.w, h = 1)
            val options = buildList {
                if (text.bottom < GRID && isFree(below, layout.text.area))
                    add(text.copy(h = text.h + 1))

                if (text.y > 0 && isFree(above, layout.text.area))
                    add(text.copy(y = text.y - 1, h = text.h + 1))
            }
            val candidates = options.map { layout.copy(text = layout.text.copy(area = it)) }

            if (!takeFirst(candidates, FillStep.WORDS))
                return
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
            val below = Area(x = text.x, y = text.bottom, w = text.w, h = 1)
            val above = Area(x = text.x, y = text.y - 1, w = text.w, h = 1)
            val rightOf = Area(x = text.right, y = text.y, w = 1, h = text.h)
            val leftOf = Area(x = text.x - 1, y = text.y, w = 1, h = text.h)
            val options = buildList {
                if (text.bottom < GRID && isFree(below, layout.text.area))
                    add(text.copy(h = text.h + 1))

                if (text.y > 0 && isFree(above, layout.text.area))
                    add(text.copy(y = text.y - 1, h = text.h + 1))

                if (text.right < GRID && isFree(rightOf, layout.text.area))
                    add(text.copy(w = text.w + 1))

                if (text.x > 0 && isFree(leftOf, layout.text.area))
                    add(text.copy(x = text.x - 1, w = text.w + 1))
            }
            val candidates = options.map { layout.copy(text = layout.text.copy(area = it)) }

            if (!takeFirst(candidates, FillStep.WORDS, check = Check.BENEFIT))
                return
        }
    }

    /**
     * What the words cannot use goes back to the picture. A row (or, side by side, a column) is cut from the words'
     * area on the side that faces the picture, so that the words stay against the legal line or the far edge, for as
     * long as the headline is no smaller at any size and no line is left out or squeezed. A panel that is only the
     * ground of the words, with nothing else of the layout on the strip, is cut with them; where another area lies on
     * it the panel stays and the refusal says so.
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
            val others = listOfNotNull(layout.legal.area, layout.button.area, layout.badge?.area)
            var legal = layout.legal

            if (gap != null && others.any { it.shares(gap) }) {
                // The legal line between the two stays against the words, so it follows the cut; the button or the
                // badge between them cannot move.
                val buttonOnGap = layout.button.area?.shares(gap) == true
                val badgeOnGap = layout.badge?.area?.shares(gap) == true
                val followed = cut.followed(layout.legal.area, text).takeIf { !buttonOnGap && !badgeOnGap }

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

            if (!takeFirst(listOf(next), FillStep.TRIM, check = Check.NO_WORSE))
                return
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
            Facing.TOP -> Area(x = 0, y = picture.bottom, w = GRID, h = text.y - picture.bottom)
            Facing.BOTTOM -> Area(x = 0, y = text.bottom, w = GRID, h = picture.y - text.bottom)
            Facing.LEFT -> Area(x = picture.right, y = 0, w = text.x - picture.right, h = GRID)
            Facing.RIGHT -> Area(x = text.right, y = 0, w = picture.x - text.right, h = GRID)
        }

        val others = listOfNotNull(layout.legal.area, layout.button.area, layout.badge?.area)

        if (gap.w > 0 && gap.h > 0 && others.any { it.shares(gap) })
            return

        var room = 0

        while (room < GRID && cut.awayStrip(text, room + 1)?.let { isFree(it, layout.text.area) } == true)
            room++

        if (room == 0)
            return

        val options = (room downTo 1).flatMap { k ->
            val moved = cut.slid(text, k)
            listOf(true, false, null).mapNotNull { mode ->
                val panels = if (mode == null) {
                    layout.panels
                } else {
                    slidPanels(cut = cut, text = text, moved = moved, k = k, trimNear = mode)
                }

                val slid = layout.copy(text = layout.text.copy(area = moved), panels = panels)
                slid.takeIf { mode != null || it.panels == layout.panels }
            }
        }
        takeFirst(options, FillStep.TRIM, check = Check.NO_WORSE)
    }

    /**
     * The panels with the ground of the words kept under [moved]: grown on the far side to hold it, and with [trimNear]
     * cut by [k] from the side of the picture where it hugged the words.
     */
    private fun slidPanels(
        cut: Facing,
        text: Area,
        moved: Area,
        k: Int,
        trimNear: Boolean
    ): List<Panel> = layout.panels.map { panel ->
        val shapedAsGround = panel.shape == PanelShape.RECT || panel.shape == PanelShape.ROUNDED
        val ground = shapedAsGround && panel.opacity == MAX_OPACITY && panel.color != Role.SECONDARY

        if (!ground || !panel.area.holdsAll(text))
            return@map panel

        var area = panel.area

        if (trimNear && cut.hugs(area, text))
            repeat(k) { area = cut.of(area) ?: area }

        if (!area.holdsAll(moved))
            area = cut.grownToHold(area, moved)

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
        val shapedAsGround = panel.shape == PanelShape.RECT || panel.shape == PanelShape.ROUNDED
        val ground = shapedAsGround && panel.opacity == MAX_OPACITY && panel.color != Role.SECONDARY

        if (!ground || !panel.area.holdsAll(text) || !cut.hugs(panel.area, text))
            return@map panel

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
        for (i in refusals.lastIndex downTo mark) {
            val noLarger = refusals[i].step == FillStep.PICTURE && refusals[i].reason.startsWith(NO_LARGER)

            if (noLarger)
                refusals.removeAt(i)
        }

        growPicture(Check.NO_WORSE)
    }

    /**
     * The picture into the room the words, the legal line, the button and the badge leave, until it holds half the
     * grid; every free side at once, or one side at a time where the rules refuse that.
     */
    private fun growPicture(check: Check = Check.RULES) {
        while (true) {
            val picture = layout.picture ?: return

            if (picture.area.visibleCells() >= PICTURE_FILL_CELLS)
                return

            val room = occupiedAreas(layout).filter { it !== picture.area }
            val everySide = picture.area.grownInto(room, Side.entries.toSet())
            val oneSide = Side.entries.mapNotNull { picture.area.grownInto(room, setOf(it)) }
            val steps = listOfNotNull(everySide) + oneSide

            if (steps.isEmpty()) {
                refusals += FillRefusal(shape, FillStep.PICTURE, "no free room beside the picture: the words, the legal line, the button or the badge lie next to it, or it reaches the edges")
                return
            }

            val candidates = steps.map { layout.copy(picture = picture.copy(area = it)) }

            if (!takeFirst(candidates, FillStep.PICTURE, check = check))
                return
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

            val widerPicture = layout.copy(picture = picture.copy(area = byPicture.larger))

            val pictureTaken =
                isFree(byPicture.strip, picture.area) &&
                takeFirst(listOf(widerPicture), FillStep.MEET, check = onlyIfNoWorse)

            if (pictureTaken)
                return@repeat

            // The measured fill gave these rows back to the picture on purpose, so the words do not take them again.
            if (meter != null)
                return

            val byWords = stepToward(text, picture.area)

            val taken =
                byWords != null &&
                isFree(byWords.strip, layout.text.area) &&
                takeFirst(listOf(layout.copy(text = layout.text.copy(area = byWords.larger))), FillStep.MEET)

            if (!taken)
                return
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
        TOP -> Area(x = area.x, y = area.y, w = area.w, h = 1)
        BOTTOM -> Area(x = area.x, y = area.bottom - 1, w = area.w, h = 1)
        LEFT -> Area(x = area.x, y = area.y, w = 1, h = area.h)
        RIGHT -> Area(x = area.right - 1, y = area.y, w = 1, h = area.h)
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
        TOP -> Area(x = area.x, y = area.bottom + n - 1, w = area.w, h = 1)
        BOTTOM -> Area(x = area.x, y = area.y - n, w = area.w, h = 1)
        LEFT -> Area(x = area.right + n - 1, y = area.y, w = 1, h = area.h)
        RIGHT -> Area(x = area.x - n, y = area.y, w = 1, h = area.h)
    }.takeIf { it.x >= 0 && it.y >= 0 && it.right <= GRID && it.bottom <= GRID }

    /** [panel] grown on the side away from the picture until it holds [moved]. */
    fun grownToHold(panel: Area, moved: Area): Area = when (this) {
        TOP -> panel.copy(h = maxOf(panel.h, moved.bottom - panel.y))
        BOTTOM -> {
            val top = minOf(panel.y, moved.y)
            panel.copy(y = top, h = maxOf(panel.bottom, moved.bottom) - top)
        }
        LEFT -> panel.copy(w = maxOf(panel.w, moved.right - panel.x))
        RIGHT -> {
            val left = minOf(panel.x, moved.x)
            panel.copy(x = left, w = maxOf(panel.right, moved.right) - left)
        }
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
        TOP -> Area(x = picture.x, y = picture.bottom, w = picture.w, h = text.y - picture.bottom)
        BOTTOM -> Area(x = picture.x, y = text.bottom, w = picture.w, h = picture.y - text.bottom)
        LEFT -> Area(x = picture.right, y = picture.y, w = text.x - picture.right, h = picture.h)
        RIGHT -> Area(x = text.right, y = picture.y, w = picture.x - text.right, h = picture.h)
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
