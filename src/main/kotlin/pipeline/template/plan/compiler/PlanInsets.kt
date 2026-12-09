package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMark
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.Under
import io.github.clacy44.creative.pipeline.template.plan.rules.underArea

/**
 * How far the words are kept from an edge they would otherwise touch: a fifth of a cell, which is one sixtieth of the
 * artboard's width or height. Half a cell and a third of a cell both left the 300 px sizes a column narrower than their
 * longest button label needs at the heaviest weight (PlanGuaranteeTest).
 */
internal const val TEXT_PADDING_CELLS = 0.2

/**
 * How far each side of an area is moved in, in cells: 0 or [TEXT_PADDING_CELLS]. Two sides of a one-cell axis moving in
 * leave 1 - 2 * [TEXT_PADDING_CELLS] of it, which is positive, so an area is never left empty. [left] and [right] are
 * of the artboard's width over twelve, [top] and [bottom] of its height over twelve.
 */
internal data class Insets(
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double
)

/**
 * The insets of the four sides of [area], an area of words (the text column, the legal line or a button's own area) in
 * [layout]. A side lies inside the artboard when it is not on the artboard's own edge (the engine keeps words inside
 * the safe area there, and nothing does elsewhere); it is moved in by [TEXT_PADDING_CELLS] when, being inside, it lies
 * on the same line as
 * (a) the same outer edge of the panel the area sits on, as [underArea] finds it;
 * (b) an edge of the picture's window that faces it: the window ends where the area begins, and the two overlap in the
 * other direction; or (c) an edge of any other panel of opacity [MAX_OPACITY] that faces it in the same way, a texture
 * mark excepted (a mark keeps off the words by construction, so its edge
 *     is no reason to pad them); or
 * (d) an edge of another area of words (the text column, the legal line or a button's own area) that faces it in the
 * same way: the two areas touch, and each moves its own
 *     side in, so that the copy of the one is a fifth of a cell from the edge and of the other another fifth, and the studio's spacing rule never finds them 6 px apart.
 *     The legal line is the exception above and below: it sits on the foot of the artboard and holds the smallest type, and a neighbor above it is padded at its own foot, so the
 *     legal line keeps its own top and bottom (beside a neighbor it still moves its left and right in). Padding both would shrink the color rows the worked plans keep clear (WorkedExamplePlansTest).
 */
internal fun areaInsets(layout: ShapeLayout, area: Area): Insets {
    val under = panelUnder(layout, area)
    val otherPanels = layout.panels.filter { it !== under && it.opacity == MAX_OPACITY && !it.shape.isMark }
    val facing = listOfNotNull(layout.picture?.area) + otherPanels.map { it.area }
    val beside = otherWordAreas(layout, area)
    val stacked = if (area == layout.legal.area) emptyList() else beside

    val underLeft = under?.let { 2 * area.x in it.startLines } == true
    val underRight = under?.let { 2 * area.right in it.endLines } == true
    val underTop = under?.let { 2 * area.y in it.topLines } == true
    val underBottom = under?.let { 2 * area.bottom in it.bottomLines } == true

    val touchesLeft = (facing + beside).any { it.right == area.x && it.sharesRows(area) }
    val touchesRight = (facing + beside).any { it.x == area.right && it.sharesRows(area) }
    val touchesTop = (facing + stacked).any { it.bottom == area.y && it.sharesColumns(area) }
    val touchesBottom = (facing + stacked).any { it.y == area.bottom && it.sharesColumns(area) }

    val left = area.x > 0 && (underLeft || touchesLeft)
    val right = area.right < GRID && (underRight || touchesRight)
    val top = area.y > 0 && (underTop || touchesTop)
    val bottom = area.bottom < GRID && (underBottom || touchesBottom)

    return Insets(
        left = if (left) TEXT_PADDING_CELLS else 0.0,
        top = if (top) TEXT_PADDING_CELLS else 0.0,
        right = if (right) TEXT_PADDING_CELLS else 0.0,
        bottom = if (bottom) TEXT_PADDING_CELLS else 0.0
    )
}

/**
 * The box of [area] with its sides moved in by [insets], written as [box] writes a box: in twelfths of the artboard,
 * and exactly [box]'s text for no inset.
 */
internal fun paddedBox(area: Area, insets: Insets): BoxSpec {
    fun twelfths(count: Double, unit: String) = "${number(count / GRID)}$unit"

    return BoxSpec(
        x = twelfths(area.x + insets.left, "w"),
        y = twelfths(area.y + insets.top, "h"),
        w = twelfths(area.w - insets.left - insets.right, "w"),
        h = twelfths(area.h - insets.top - insets.bottom, "h")
    )
}

/** The areas of words of [layout] other than [area] itself: the text column, a button's own area and the legal line. */
private fun otherWordAreas(layout: ShapeLayout, area: Area): List<Area> = listOfNotNull(
    layout.text.area,
    layout.button.area,
    layout.legal.area
).filter { it != area }

private val Area.right: Int get() = x + w

private val Area.bottom: Int get() = y + h

private fun Area.sharesRows(other: Area) = y < other.bottom && other.y < bottom

private fun Area.sharesColumns(other: Area) = x < other.right && other.x < right

/**
 * The panel [underArea] finds under [area] in [layout], or null when it is the background or nothing settles.
 * [underArea] answers with the color only, so the panel is the one whose color decides the answer: color each panel
 * in turn differently from the answer and see which one the answer follows.
 */
private fun panelUnder(layout: ShapeLayout, area: Area): Panel? {
    val under = underArea(
        where = "",
        what = "",
        layout = layout,
        area = area
    )
    val role = (under as? Under.Color)?.role ?: return null

    val other = if (role == Role.PRIMARY) Role.ACCENT else Role.PRIMARY

    return layout.panels.withIndex().firstOrNull { (i, _) ->
        val panels = layout.panels.mapIndexed { j, panel -> if (j == i) panel.copy(color = other) else panel }
        val recolored = layout.copy(panels = panels)
        val recoloredUnder = underArea(
            where = "",
            what = "",
            layout = recolored,
            area = area
        )

        (recoloredUnder as? Under.Color)?.role == other
    }?.value
}

// The lines of a panel's own edges that a side of an area may lie on, in half cells: the panel's solid edge. A fade's
// solid half ends in the middle of the panel, not on an edge of it, so that is not a line.

private val Panel.startLines: List<Int> get() = listOf(2 * area.x)

private val Panel.endLines: List<Int> get() = listOf(2 * area.right)

private val Panel.topLines: List<Int> get() = listOf(2 * area.y)

private val Panel.bottomLines: List<Int> get() = listOf(2 * area.bottom)
