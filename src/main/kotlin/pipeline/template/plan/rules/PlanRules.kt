package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.bandProblem
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.model.writtenShapes

private val namePattern = Regex("[A-Za-z0-9][A-Za-z0-9 '&-]*")

/** The word a shape goes by in sentences and in the plan's own keys. */
internal val AspectClass.word: String get() = name.lowercase()

/** The class as the subject of a sentence: a class word that is an adjective takes its noun ("the tall format"), the others stand as they are. */
internal val AspectClass.subject: String get() = if (this == AspectClass.TALL || this == AspectClass.WIDE) "$word format" else word

/**
 * Checks 3 to 8 of a decoded plan, in this order, each giving sentences of the form "<shape> <field>: <problem>; <what
 * is allowed>": 3 the name, the idea, the angle, the story rows, the story's side, the story's logo scale and the story crop's anchors, 4 the bounds of every area and number, 5 the
 * minimum text, legal and button areas
 * (a wide and a strip a plan writes are held to 4 and 5 only), 6 that the text, legal, button and badge areas keep apart, that the text and a button's own area keep off the logo's
 * corner and that the legal and a button's own area are not wholly in rows a preset size covers (the vertical story's
 * top and bottom), 7 what sits under the text, the legal line and a separate button, 8 that the picture stays visible,
 * and then, last, the seam and the riders of every shape written (SeamRules.kt).
 * Checks 1 and 2 are [decodePlan]; 9 and 10 are [compilePlan] and the proof. Checks 5 to 8 need areas on the grid, so
 * they run only once check 4 finds nothing. An empty list means the plan passed.
 */
fun checkPlan(plan: LayoutPlan): List<String> = findProblems(plan).take(MAX_PLAN_PROBLEMS)

/** The most sentences [checkPlan] gives; the first ones are the ones to mend. */
const val MAX_PLAN_PROBLEMS = 30

private fun findProblems(plan: LayoutPlan): List<String> {
    val problems = mutableListOf<String>()
    problems += nameProblems(plan)
    problems += angleProblems(plan)
    problems += storyRowsProblems(plan)
    problems += storyLogoScaleProblems(plan)
    problems += storySideProblems(plan)
    problems += storyAnchorProblems(plan)
    problems += pictureAnchorProblems(plan)

    for (shape in writtenShapes(plan))
        problems += boundsProblems(shape.word, shape, checkNotNull(plan.layouts[shape]), plan.angle)

    problems += bannerProblems(plan)

    if (problems.isNotEmpty())
        return problems

    val layouts = planShapes.map { it to checkNotNull(plan.layouts[it]) }

    for (rule in shapeRules(plan))
        for ((shape, layout) in layouts)
            problems += rule(shape, layout)

    // The wide and strip a plan writes keep to the minimum areas of their own; the other checks run over the five shapes.
    for (shape in writtenShapes(plan) - planShapes.toSet())
        problems += minimumProblems(shape.word, shape, checkNotNull(plan.layouts[shape]))

    problems += seamProblems(plan)

    return problems
}

/**
 * The checks that need areas on the grid, each run over the five shapes before the next begins: the order of the
 * sentences is the order of these rules, then the order of the shapes.
 */
private fun shapeRules(plan: LayoutPlan): List<(AspectClass, ShapeLayout) -> List<String>> = listOf(
    { shape, layout -> minimumProblems(shape.word, shape, layout) },
    { shape, layout -> separationProblems(shape.word, layout) },
    { shape, layout ->
        logoProblems(
            where = shape.word,
            type = plan.type,
            shape = shape,
            layout = layout
        )
    },
    { shape, layout -> underProblems(shape.word, layout) },
    { shape, layout -> pictureProblems(shape.word, shape, layout) }
)

private fun angleProblems(plan: LayoutPlan): List<String> = buildList {
    if (plan.angle !in ANGLE_CHOICES)
        add("angle: ${plan.angle} is not allowed; use one of ${ANGLE_CHOICES.joinToString(", ")}")
}

private fun storyRowsProblems(plan: LayoutPlan): List<String> = buildList {
    val rows = plan.storyRows ?: return@buildList

    if (rows !in 0..MAX_STORY_ROWS)
        add("storyRows: $rows is not allowed; use 0 to $MAX_STORY_ROWS")
}

private fun storySideProblems(plan: LayoutPlan): List<String> = buildList {
    if (plan.storyAtFoot && plan.storyAtTop)
        add("storyAtFoot and storyAtTop: the story's photograph is at the foot or at the top, not both")
}

private fun storyLogoScaleProblems(plan: LayoutPlan): List<String> = buildList {
    val scale = plan.storyLogoScale ?: return@buildList

    if (scale !in MIN_STORY_LOGO_SCALE..MAX_STORY_LOGO_SCALE)
        add("storyLogoScale: $scale is not allowed; use $MIN_STORY_LOGO_SCALE to $MAX_STORY_LOGO_SCALE")
}

private fun storyAnchorProblems(plan: LayoutPlan): List<String> = buildList {
    val crop = plan.storyCrop ?: return@buildList

    for ((name, anchor) in listOf("anchorX" to crop.anchorX, "anchorY" to crop.anchorY))
        if (anchor != null && anchor !in MIN_STORY_ANCHOR..MAX_STORY_ANCHOR)
            add("storyCrop $name: $anchor is not allowed; use $MIN_STORY_ANCHOR to $MAX_STORY_ANCHOR")

    if ((crop.anchorX == null) != (crop.anchorY == null))
        add("storyCrop: give anchorX and anchorY together, or neither")
}

private fun pictureAnchorProblems(plan: LayoutPlan): List<String> = buildList {
    val anchors = plan.pictureAnchors ?: return@buildList

    for (shape in AspectClass.entries) {
        val anchor = anchors[shape] ?: continue

        for ((name, value) in listOf("x" to anchor.x, "y" to anchor.y))
            if (value !in MIN_PICTURE_ANCHOR..MAX_PICTURE_ANCHOR)
                add("pictureAnchors ${shape.word} $name: $value is not allowed; use $MIN_PICTURE_ANCHOR to $MAX_PICTURE_ANCHOR")
    }
}

private fun nameProblems(plan: LayoutPlan): List<String> = buildList {
    val allowed = "use $MIN_NAME_LENGTH to $MAX_NAME_LENGTH letters, digits, spaces, apostrophes, ampersands and hyphens, beginning with a letter or a digit"

    if (plan.name.length !in MIN_NAME_LENGTH..MAX_NAME_LENGTH)
        add("name: has ${plan.name.length} characters; $allowed")
    else if (!namePattern.matches(plan.name))
        add("name: has a character that is not allowed; $allowed")

    if (plan.idea.length > MAX_IDEA_LENGTH)
        add("idea: has ${plan.idea.length} characters; use at most $MAX_IDEA_LENGTH, on one line")
    else if (plan.idea.codePoints().anyMatch { it.breaksLine() })
        add("idea: has a line break or another control character; use plain text on one line")
    else if (plan.idea.codePoints().anyMatch { it.isHidden() })
        add("idea: has a character that is invisible, sets the direction of the text or has no meaning on its own; use plain text on one line")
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
    it == Character.FORMAT.toInt() ||
        it == Character.PRIVATE_USE.toInt() ||
        it == Character.SURROGATE.toInt() ||
        it == Character.UNASSIGNED.toInt()
}

private fun MutableList<String>.number(
    where: String,
    field: String,
    value: Int,
    limits: Limits,
    noun: String = "a whole number"
) {
    if (value in limits)
        return

    val size = if (value < limits.min) "small" else "large"
    add("$where $field: $value is too $size; use $noun from ${limits.min} to ${limits.max}")
}

/** Area bounds (check 4) for one area; [limits] says how far it may run, [what] names it in the sentence. */
private fun MutableList<String>.areaBounds(where: String, what: String, area: Area, limits: AreaLimits) {
    val at = "$where $what"
    number(
        where = at,
        field = "x",
        value = area.x,
        limits = limits.x
    )
    number(
        where = at,
        field = "y",
        value = area.y,
        limits = limits.y
    )
    number(
        where = at,
        field = "w",
        value = area.w,
        limits = limits.w
    )
    number(
        where = at,
        field = "h",
        value = area.h,
        limits = limits.h
    )

    // Only an area whose four numbers are in range has edges worth comparing.
    if (area.x !in limits.x || area.y !in limits.y || area.w !in limits.w || area.h !in limits.h)
        return

    if (limits === placedAreaLimits) {
        val right = area.x + area.w
        val bottom = area.y + area.h

        if (right > GRID)
            add("$at: it runs past the right edge (x ${area.x} + w ${area.w} = $right); keep x + w at $GRID or less")

        if (bottom > GRID)
            add("$at: it runs past the bottom edge (y ${area.y} + h ${area.h} = $bottom); keep y + h at $GRID or less")
    } else {
        val cols = visibleLength(area.x, area.w)
        val rows = visibleLength(area.y, area.h)

        if (cols < limits.visibleCols || rows < limits.visibleRows)
            add("$at: only $cols by $rows cells of it are on the artboard; at least ${limits.visibleCols} by ${limits.visibleRows} must be")
    }
}

/** How many of the cells from [start] for [length] lie on the grid. */
private fun visibleLength(start: Int, length: Int) = (minOf(start + length, GRID) - maxOf(start, 0)).coerceAtLeast(0)

private fun boundsProblems(where: String, shape: AspectClass, layout: ShapeLayout, angle: Int): List<String> = buildList {
    if (layout.panels.size > MAX_PANELS)
        add("$where panels: has ${layout.panels.size}; use at most $MAX_PANELS")

    // A list of thousands is refused above and not walked: its first MAX_PANELS entries say enough.
    layout.panels.take(MAX_PANELS).forEachIndexed { i, panel ->
        areaBounds(
            where = where,
            what = "panel ${i + 1}",
            area = panel.area,
            limits = panelAreaLimits
        )
        number(
            where = "$where panel ${i + 1}",
            field = "opacity",
            value = panel.opacity,
            limits = Limits(MIN_OPACITY, MAX_OPACITY)
        )
        bandProblem(shape, i + 1, panel, angle)?.let { add("$where $it") }
    }

    layout.picture?.let {
        areaBounds(
            where = where,
            what = "picture",
            area = it.area,
            limits = pictureAreaLimitsOf(shape)
        )
        number(
            where = "$where picture",
            field = "zoom",
            value = it.zoom,
            limits = Limits(MIN_ZOOM, MAX_ZOOM)
        )
    }

    areaBounds(
        where = where,
        what = "text area",
        area = layout.text.area,
        limits = placedAreaLimits
    )
    layout.button.area?.let {
        areaBounds(
            where = where,
            what = "button area",
            area = it,
            limits = placedAreaLimits
        )
    }
    areaBounds(
        where = where,
        what = "legal area",
        area = layout.legal.area,
        limits = placedAreaLimits
    )

    layout.badge?.let {
        if (shape == AspectClass.SKYSCRAPER)
            add("$where badge: this shape has none; use null")
        else {
            areaBounds(
                where = where,
                what = "badge area",
                area = it.area,
                limits = placedAreaLimits
            )
            number(
                where = "$where badge",
                field = "tilt",
                value = it.tilt,
                limits = Limits(-MAX_TILT, MAX_TILT)
            )
        }
    }
}

private fun minimumProblems(where: String, shape: AspectClass, layout: ShapeLayout): List<String> = buildList {
    fun check(what: String, area: Area, minimum: Cells) {
        if (area.w < minimum.cols || area.h < minimum.rows)
            add("$where $what: it is ${area.w} wide and ${area.h} high; use at least ${minimum.cols} wide and ${minimum.rows} high")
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

    for (i in named.indices) {
        for (j in i + 1 until named.size) {
            val (firstName, firstArea) = named[i]
            val (secondName, secondArea) = named[j]

            if (firstArea.shares(secondArea))
                add("$where $firstName and $secondName: they share cells; move one so that no cell is in both")
        }
    }

    layout.badge?.let { badge ->
        val sharing = named.filter { (_, area) -> badge.area.shares(area) }
        sharing.forEach { (name, _) ->
            add("$where badge area and $name: they share cells; move the badge so that it covers none of them")
        }
    }
}
