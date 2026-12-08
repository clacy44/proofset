package io.github.clacy44.creative.pipeline.template.plan

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.rules.bannerProblems
import io.github.clacy44.creative.pipeline.template.plan.rules.logoProblems

// The limits of the language. The checks below, the schema and the prompt all read these, so that what the model is
// told is what is checked.
const val GRID = 12
const val MIN_NAME_LENGTH = 3
const val MAX_NAME_LENGTH = 32
const val MAX_IDEA_LENGTH = 120
const val MAX_PANELS = 6
const val MIN_OPACITY = 20
const val MAX_OPACITY = 100
const val MIN_ZOOM = 100
const val MAX_ZOOM = 180
const val MAX_TILT = 12

/**
 * The one angle, in degrees to the horizontal in the shape's nominal format, of every slanted edge of a band, a corner
 * or an outline of one (PlanDecor.kt).
 */
const val DIAGONAL_DEGREES = 18

/** A range of whole numbers a field may take. */
class Limits(
    val min: Int,
    val max: Int
) {
    operator fun contains(value: Int) = value in min..max
    override fun toString() = "$min to $max"
}

/** The ranges of an area's four numbers. */
class AreaLimits(
    val x: Limits,
    val y: Limits,
    val w: Limits,
    val h: Limits,
    val visibleCols: Int,
    val visibleRows: Int
)

/** Text, legal, button and badge areas lie wholly on the artboard. */
val placedAreaLimits = AreaLimits(Limits(0, GRID - 1), Limits(0, GRID - 1), Limits(1, GRID), Limits(1, GRID), 1, 1)

/** The picture may run off the artboard, but at least 2 by 2 cells of it must be on it. */
val pictureAreaLimits = AreaLimits(Limits(-3, GRID - 1), Limits(-3, GRID - 1), Limits(2, 18), Limits(2, 18), 2, 2)

/** A panel may run off the artboard, but at least one cell of it must be on it. */
val panelAreaLimits = AreaLimits(
    Limits(-6, GRID - 1),
    Limits(-6, GRID - 1),
    Limits(1, 2 * GRID),
    Limits(1, 2 * GRID),
    1,
    1
)

/** A size in cells: [cols] twelfths of the width by [rows] twelfths of the height. */
class Cells(
    val cols: Int,
    val rows: Int
) {
    override fun toString() = "$cols by $rows"
}

/**
 * The smallest text area of each shape. Measured by PlanMinimumAreaTest: the smallest area at which copy at the limits
 * of the interface still builds in every format of the shape, under every font case, with no text or button label over
 * its box, plus two rows of margin.
 */
val minimumTextArea: Map<AspectClass, Cells> = mapOf(
    AspectClass.SKYSCRAPER to Cells(12, 4),
    AspectClass.TALL to Cells(10, 4),
    AspectClass.PORTRAIT to Cells(10, 4),
    AspectClass.SQUARE to Cells(5, 6),
    AspectClass.LANDSCAPE to Cells(5, 6)
)

/** The smallest legal area of each shape. */
val minimumLegalArea: Map<AspectClass, Cells> = planShapes.associateWith { if (it == AspectClass.SKYSCRAPER) Cells(12, 1) else Cells(4, 1) }

/** The smallest area of a button that has one of its own. */
val minimumButtonArea: Map<AspectClass, Cells> = planShapes.associateWith { if (it == AspectClass.SKYSCRAPER) Cells(8, 1) else Cells(3, 1) }

/** The most of the picture's visible cells that the panels over it may cover, in percent. */
const val MAX_PICTURE_COVER = 50

/**
 * A panel over the picture at this opacity or more is taken to cover it; a see-through one less opaque than this shows
 * it through.
 */
const val MIN_COVER_OPACITY = 80

private val namePattern = Regex("[A-Za-z0-9][A-Za-z0-9 '&-]*")

/** The word a shape goes by in sentences and in the plan's own keys. */
internal val AspectClass.word: String get() = name.lowercase()

/**
 * Checks 3 to 8 of a decoded plan, in this order, each giving sentences of the form "<shape> <field>: <problem>; <what
 * is allowed>": 3 the name and idea, 4 the bounds of every area and number, 5 the minimum text, legal and button areas,
 * 6 that the text, legal, button and badge areas keep apart, that the text and a button's own area keep off the logo's
 * corner and that the legal and a button's own area are not wholly in rows a preset size covers (the vertical story's
 * top and bottom), 7 what sits under the text, the legal line and a separate button, 8 that the picture stays visible.
 * Checks 1 and 2 are [decodePlan]; 9 and 10 are [compilePlan] and the proof. Checks 5 to 8 need areas on the grid, so
 * they run only once check 4 finds nothing. An empty list means the plan passed.
 */
fun checkPlan(plan: LayoutPlan): List<String> = findProblems(plan).take(MAX_PLAN_PROBLEMS)

/** The most sentences [checkPlan] gives; the first ones are the ones to mend. */
const val MAX_PLAN_PROBLEMS = 30

private fun findProblems(plan: LayoutPlan): List<String> {
    val problems = mutableListOf<String>()
    problems += nameProblems(plan)
    for (shape in planShapes) problems += boundsProblems(shape.word, shape, checkNotNull(plan.layouts[shape]))
    problems += bannerProblems(plan)
    if (problems.isNotEmpty()) return problems
    val layouts = planShapes.map { it to checkNotNull(plan.layouts[it]) }
    layouts.forEach { (shape, layout) -> problems += minimumProblems(shape.word, shape, layout) }
    layouts.forEach { (shape, layout) -> problems += separationProblems(shape.word, layout) }
    layouts.forEach { (shape, layout) -> problems += logoProblems(shape.word, plan.type, shape, layout) }
    layouts.forEach { (shape, layout) -> problems += underProblems(shape.word, layout) }
    layouts.forEach { (shape, layout) -> problems += pictureProblems(shape.word, shape, layout) }
    return problems
}

private fun nameProblems(plan: LayoutPlan): List<String> = buildList {
    val allowed = "use $MIN_NAME_LENGTH to $MAX_NAME_LENGTH letters, digits, spaces, apostrophes, ampersands and hyphens, beginning with a letter or a digit"
    if (plan.name.length !in MIN_NAME_LENGTH..MAX_NAME_LENGTH) add("name: has ${plan.name.length} characters; $allowed")
    else if (!namePattern.matches(plan.name)) add("name: has a character that is not allowed; $allowed")
    if (plan.idea.length > MAX_IDEA_LENGTH) add("idea: has ${plan.idea.length} characters; use at most $MAX_IDEA_LENGTH, on one line")
    else if (plan.idea.codePoints().anyMatch { it.breaksLine() }) add("idea: has a line break or another control character; use plain text on one line")
    else if (plan.idea.codePoints().anyMatch { it.isHidden() }) add("idea: has a character that is invisible, sets the direction of the text or has no meaning on its own; use plain text on one line")
}

/** A control character, or the separator of a line or a paragraph. */
private fun Int.breaksLine() = Character.getType(this).let {
    it == Character.CONTROL.toInt() || it == Character.LINE_SEPARATOR.toInt() || it == Character.PARAGRAPH_SEPARATOR.toInt()
}

/**
 * A formatting character (zero-width, direction marks and overrides), a private-use or unassigned code point, or half
 * of a surrogate pair.
 */
private fun Int.isHidden() = Character.getType(this).let {
    it == Character.FORMAT.toInt() || it == Character.PRIVATE_USE.toInt() || it == Character.SURROGATE.toInt() || it == Character.UNASSIGNED.toInt()
}

private fun MutableList<String>.number(
    where: String,
    field: String,
    value: Int,
    limits: Limits,
    noun: String = "a whole number"
) {
    if (value in limits) return
    add("$where $field: $value is too ${if (value < limits.min) "small" else "large"}; use $noun from ${limits.min} to ${limits.max}")
}

/** Area bounds (check 4) for one area; [limits] says how far it may run, [what] names it in the sentence. */
private fun MutableList<String>.areaBounds(where: String, what: String, area: Area, limits: AreaLimits) {
    val at = "$where $what"
    number(at, "x", area.x, limits.x)
    number(at, "y", area.y, limits.y)
    number(at, "w", area.w, limits.w)
    number(at, "h", area.h, limits.h)
    // Only an area whose four numbers are in range has edges worth comparing.
    if (area.x !in limits.x || area.y !in limits.y || area.w !in limits.w || area.h !in limits.h) return
    if (limits === placedAreaLimits) {
        if (area.x + area.w > GRID) add("$at: it runs past the right edge (x ${area.x} + w ${area.w} = ${area.x + area.w}); keep x + w at $GRID or less")
        if (area.y + area.h > GRID) add("$at: it runs past the bottom edge (y ${area.y} + h ${area.h} = ${area.y + area.h}); keep y + h at $GRID or less")
    } else {
        val cols = visibleLength(area.x, area.w)
        val rows = visibleLength(area.y, area.h)
        if (cols < limits.visibleCols || rows < limits.visibleRows) {
            add("$at: only $cols by $rows cells of it are on the artboard; at least ${limits.visibleCols} by ${limits.visibleRows} must be")
        }
    }
}

/** How many of the cells from [start] for [length] lie on the grid. */
private fun visibleLength(start: Int, length: Int) = (minOf(start + length, GRID) - maxOf(start, 0)).coerceAtLeast(0)

private fun boundsProblems(where: String, shape: AspectClass, layout: ShapeLayout): List<String> = buildList {
    if (layout.panels.size > MAX_PANELS) add("$where panels: has ${layout.panels.size}; use at most $MAX_PANELS")
    // A list of thousands is refused above and not walked: its first MAX_PANELS entries say enough.
    layout.panels.take(MAX_PANELS).forEachIndexed { i, panel ->
        areaBounds(where, "panel ${i + 1}", panel.area, panelAreaLimits)
        number("$where panel ${i + 1}", "opacity", panel.opacity, Limits(MIN_OPACITY, MAX_OPACITY))
        bandProblem(shape, i + 1, panel)?.let { add("$where $it") }
    }
    layout.picture?.let {
        areaBounds(where, "picture", it.area, pictureAreaLimits)
        number("$where picture", "zoom", it.zoom, Limits(MIN_ZOOM, MAX_ZOOM))
    }
    areaBounds(where, "text area", layout.text.area, placedAreaLimits)
    layout.button.area?.let { areaBounds(where, "button area", it, placedAreaLimits) }
    areaBounds(where, "legal area", layout.legal.area, placedAreaLimits)
    layout.badge?.let {
        if (shape == AspectClass.SKYSCRAPER) add("$where badge: this shape has none; use null")
        else {
            areaBounds(where, "badge area", it.area, placedAreaLimits)
            number("$where badge", "tilt", it.tilt, Limits(-MAX_TILT, MAX_TILT))
        }
    }
}

private fun minimumProblems(where: String, shape: AspectClass, layout: ShapeLayout): List<String> = buildList {
    fun check(what: String, area: Area, minimum: Cells) {
        if (area.w < minimum.cols || area.h < minimum.rows) {
            add("$where $what: it is ${area.w} wide and ${area.h} high; use at least ${minimum.cols} wide and ${minimum.rows} high")
        }
    }
    check("text area", layout.text.area, checkNotNull(minimumTextArea[shape]))
    check("legal area", layout.legal.area, checkNotNull(minimumLegalArea[shape]))
    layout.button.area?.let { check("button area", it, checkNotNull(minimumButtonArea[shape])) }
}

internal fun Area.shares(other: Area) = x < other.x + other.w && other.x < x + w && y < other.y + other.h && other.y < y + h

private fun separationProblems(where: String, layout: ShapeLayout): List<String> = buildList {
    val named = buildList {
        add("text area" to layout.text.area)
        layout.button.area?.let { add("button area" to it) }
        add("legal area" to layout.legal.area)
    }
    for (i in named.indices) for (j in i + 1 until named.size) {
        if (named[i].second.shares(named[j].second)) add(
            "$where ${named[i].first} and ${named[j].first}: they share cells; move one so that no cell is in both"
        )
    }
    layout.badge?.let { badge ->
        named.filter { badge.area.shares(it.second) }.forEach { add("$where badge area and ${it.first}: they share cells; move the badge so that it covers none of them") }
    }
}

/** What an area sits on: the color of the topmost thing under it, or why that cannot be settled. */
internal sealed interface Under

internal class UnderColor(val role: Role) : Under

internal class UnderProblem(val sentence: String) : Under

/**
 * What is under [area] of [layout]: the elements in drawing order are the background, the panels below the picture, the
 * picture and the panels over it, and the topmost one that touches the area decides. It must contain the whole area, be
 * the background or an opaque plain (rect or rounded) panel, and not be the secondary color, which has no text color
 * of its own. [what] names the area in a sentence.
 */
internal fun underArea(where: String, what: String, layout: ShapeLayout, area: Area): Under {
    val at = "$where $what"
    val over = layout.panels.withIndex().filter { it.value.overPicture }.reversed()
    val below = layout.panels.withIndex().filter { !it.value.overPicture }.reversed()
    for ((index, value) in over) panelUnder(at, index + 1, value, area)?.let { return it }
    layout.picture?.let {
        // A tinted photograph is laid under the layout's background color, so words on it sit on that color, as on
        // the background itself (PlanTint.kt holds them to a contrast that survives any photograph).
        if (it.area.shares(area) && it.tone == PictureTone.TINTED && layout.background != Role.SECONDARY) return UnderColor(layout.background)
        if (it.area.shares(area)) return UnderProblem("$at: it sits on the picture; move it, or put an opaque panel over the picture behind it")
    }
    for ((index, value) in below) panelUnder(at, index + 1, value, area)?.let { return it }
    if (layout.background == Role.SECONDARY) {
        return UnderProblem(
            "$at: the background behind it is secondary, which has no text color; use primary, accent, surface or ink"
        )
    }
    return UnderColor(layout.background)
}

/**
 * The answer when [panel] touches [area]; null when it does not and the next element down decides. A fade is solid
 * enough for words only in its solid half.
 */
private fun panelUnder(at: String, number: Int, panel: Panel, area: Area): Under? {
    // A texture mark is never what the words sit on: the studio draws only the marks that keep off them (PlanMarks.kt).
    if (panel.shape.isMark || !panel.area.shares(area)) return null
    val covers = panel.area.x <= area.x && panel.area.y <= area.y && panel.area.x + panel.area.w >= area.x + area.w && panel.area.y + panel.area.h >= area.y + area.h
    return when {
        !covers -> UnderProblem("$at: panel $number crosses it; the panel must cover all of the area or none of it")
        panel.shape != PanelShape.RECT && panel.shape != PanelShape.ROUNDED && !panel.shape.isFade ->
            UnderProblem("$at: panel $number behind it is not a plain rectangle; use a rect or rounded panel there")
        panel.opacity != MAX_OPACITY -> UnderProblem("$at: panel $number behind it is see-through; use opacity $MAX_OPACITY there")
        panel.color == Role.SECONDARY -> UnderProblem("$at: panel $number behind it is secondary, which has no text color; use primary, accent, surface or ink")
        !panel.holdsInSolidHalf(area) ->
            UnderProblem("$at: it sits on the fading half of panel $number; keep it in the half nearest the fade's solid edge, or make the fade larger")
        else -> UnderColor(panel.color)
    }
}

private fun underProblems(where: String, layout: ShapeLayout): List<String> = buildList {
    val text = underArea(where, "text area", layout, layout.text.area)
    if (text is UnderProblem) add(text.sentence)
    val legal = underArea(where, "legal area", layout, layout.legal.area)
    if (legal is UnderProblem) add(legal.sentence)
    val buttonArea = layout.button.area
    val straddle = layout.button.straddle
    // A straddling button sits half on the picture: what it is measured on is the ground beside the picture, so the
    // picture and the shapes that are only decoration (they lie round the picture) are left out of the layout it is
    // judged in.
    val button = when {
        buttonArea == null -> text
        straddle -> underArea(where, "button area", layout.onGroundSide(), buttonArea)
        else -> underArea(where, "button area", layout, buttonArea)
    }
    if (buttonArea != null && button is UnderProblem) add(button.sentence)
    if (button is UnderColor && button.role.name == layout.button.color.name) {
        add("$where button: its color, ${layout.button.color.name.lowercase()}, is the color it sits on; use the other color")
    }
    if (layout.button.shape == ButtonShape.CIRCLE && buttonArea == null) add(
        "$where button: a circle needs an area of its own; give it one"
    )
    if (straddle) addAll(straddleProblems(where, layout, buttonArea))
}

/**
 * [this] as the ground side of a straddling button sees it: without the picture and without the panels that are not
 * plain color (rings, circles, arcs and the other decoration words), which the button is drawn over.
 */
internal fun ShapeLayout.onGroundSide(): ShapeLayout =
    copy(
        picture = null,
        panels = panels.filter { it.shape == PanelShape.RECT || it.shape == PanelShape.ROUNDED || it.shape.isFade }
    )

/**
 * Why a button that straddles the picture does not: it needs an area of its own, which shares cells with the picture
 * and does not lie wholly inside it.
 */
private fun straddleProblems(where: String, layout: ShapeLayout, area: Area?): List<String> {
    val picture = layout.picture?.area
    return when {
        area == null -> listOf("$where button: a straddling button needs an area of its own; give it one")
        picture == null -> listOf("$where button: it straddles the picture, and this shape has none; write straddle false")
        !area.shares(picture) -> listOf("$where button: it straddles the picture and lies wholly on the ground; move its area so that it shares cells with the picture")
        picture.containsWhole(area) -> listOf("$where button: it straddles the picture and lies wholly inside it; move its area so that part of it lies beyond the picture's edge")
        else -> emptyList()
    }
}

/** Whether [other] lies wholly inside this area. */
private fun Area.containsWhole(other: Area) = x <= other.x && y <= other.y && x + w >= other.x + other.w && y + h >= other.y + other.h

/**
 * The window of a circle picture in cells, as a fraction of cells: the largest square of the shape's usual artboard,
 * centered in the picture's area.
 */
private class Window(
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double
) {
    /** How much of the cell at [column], [row] lies in the window, in cells. */
    fun overlap(column: Int, row: Int): Double =
        (minOf(x + w, column + 1.0) - maxOf(x, column.toDouble())).coerceAtLeast(0.0) * (minOf(y + h, row + 1.0) - maxOf(y, row.toDouble())).coerceAtLeast(0.0)
}

private fun squareWindow(shape: AspectClass, area: Area): Window {
    // A cell is as wide as the artboard's width over twelve and as high as its height over twelve, so a square of side
    // s cell-heights is s / aspect cells wide.
    val aspect = nominalAspect(shape)
    val side = minOf(area.w * aspect, area.h.toDouble())
    return Window(area.x + (area.w - side / aspect) / 2, area.y + (area.h - side) / 2, side / aspect, side)
}

private fun pictureProblems(where: String, shape: AspectClass, layout: ShapeLayout): List<String> = buildList {
    val picture = layout.picture ?: return@buildList
    val cells = (0 until GRID).flatMap { y -> (0 until GRID).map { x -> Area(x, y, 1, 1) } }.filter { picture.area.shares(it) }
    if (cells.isEmpty()) return@buildList
    // A line (a ring) shows the picture through it, a texture mark keeps off the product and is drawn only on what
    // already covers it (PlanMarks.kt), so it adds no cover, and a fade covers only where it is solid enough:
    // Panel.coversCell.
    val covering = layout.panels.filter { it.overPicture && it.opacity >= MIN_COVER_OPACITY && !it.shape.isLine && !it.shape.isMark }
    val percent = if (picture.mask == PictureMask.CIRCLE || picture.mask == PictureMask.CIRCLE_OUTLINED) {
        // A circle window is drawn smaller than its area: what counts is the share of the window under the panels, not
        // of the area.
        val window = squareWindow(shape, picture.area)
        val inWindow = (0 until GRID)
            .flatMap { y -> (0 until GRID).map { x -> Triple(x, y, window.overlap(x, y)) } }
            .filter { it.third > 0.0 }
        if (inWindow.isEmpty()) return@buildList
        val under = inWindow.filter { (x, y, _) -> covering.any { it.coversCell(Area(x, y, 1, 1)) } }.sumOf { it.third }
        (under * 100 / inWindow.sumOf { it.third } + 1e-9).toInt()
    } else {
        cells.count { cell -> covering.any { it.coversCell(cell) } } * 100 / cells.size
    }
    if (percent <= MAX_PICTURE_COVER) return@buildList
    val seeThrough = covering.any { it.opacity != MAX_OPACITY && it.area.shares(picture.area) }
    if (seeThrough) add("$where picture: panels over it at opacity $MIN_COVER_OPACITY or more cover $percent percent of it; keep that to $MAX_PICTURE_COVER or less")
    else add("$where picture: opaque panels over it cover $percent percent of it; keep that to $MAX_PICTURE_COVER or less")
}
