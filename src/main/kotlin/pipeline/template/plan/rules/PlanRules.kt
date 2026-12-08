package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.bandProblem
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes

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
