package io.github.clacy44.creative.pipeline.template.plan.mend.ladder

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.shares
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Where each corner of the logo lies on the artboard, as shares of its width and height: how near two corners are. */
private val cornerPlaces: Map<LogoCorner, Pair<Double, Double>> = mapOf(
    LogoCorner.TOP_LEFT to (0.0 to 0.0),
    LogoCorner.TOP to (0.5 to 0.0),
    LogoCorner.TOP_RIGHT to (1.0 to 0.0),
    LogoCorner.BOTTOM_LEFT to (0.0 to 1.0),
    LogoCorner.BOTTOM to (0.5 to 1.0),
    LogoCorner.BOTTOM_RIGHT to (1.0 to 1.0)
)

/** [corners] ordered by how near each lies to [from] on the artboard, the nearest first; corners as near as each other keep the order given. */
internal fun cornersNearest(from: LogoCorner, corners: List<LogoCorner>): List<LogoCorner> {
    val (x, y) = cornerPlaces.getValue(from)

    return corners.sortedBy { corner -> cornerPlaces.getValue(corner).let { (cx, cy) -> hypot(cx - x, cy - y) } }
}

private const val LOGO_COLUMNS = 3

private const val LOGO_ROWS = 2

private fun LogoCorner.words(): String = name.lowercase().replace('_', ' ')

/**
 * The steps that mend a logo (with its plate, where it lies on the photograph) that covers the product in [layout] of
 * [shape], or whose plate lies across the picture's window ([LadderFault.EDGE]): the logo taken to each of the other corners
 * the plan rules allow, the one nearest its own first. The ladder keeps the first corner at which the class, built and measured
 * again, has the fault gone and no new one (so the plate lies wholly on the window or wholly off it and covers no known
 * product). Only a cover and a plate across an edge are the logo's fault; the plate follows the logo, so a logo that leaves the
 * photograph leaves its plate too. Nothing else of the layout changes, and the logo is never taken out.
 */
internal fun logoRungs(shape: AspectClass, layout: ShapeLayout, fault: LadderFault): List<Rung> {
    if (fault != LadderFault.COVER && fault != LadderFault.EDGE)
        return emptyList()

    val corners = cornersNearest(layout.logo.place, LogoCorner.entries.filter { it != layout.logo.place })
        .map { corner ->
            Rung(
                MendKind.LOGO_MOVED,
                layout.copy(logo = layout.logo.copy(place = corner)),
                "${shape.word}: the logo was moved to the ${corner.words()}, so that it ${fault.effect()}."
            )
        }

    return if (fault == LadderFault.EDGE) corners + edgeWindowRungs(shape, layout) else corners
}

/**
 * The steps that mend a badge that covers the product in [layout] of [shape]: the badge, of the size it has, at each of the
 * other corners of the picture's window (kept on the artboard), the one nearest its own place first, and last the badge left
 * out of the class, as the laws leave out a badge that has no room. Only a cover is the badge's fault.
 */
internal fun badgeRungs(shape: AspectClass, layout: ShapeLayout, fault: LadderFault): List<Rung> {
    val badge = layout.badge

    if (badge == null || fault != LadderFault.COVER)
        return emptyList()

    val name = "${shape.word}: the badge"
    val moves = layout.picture?.area?.let { windowCorners(it, badge.area) }.orEmpty()
        .filter { it != badge.area && showsWhole(it, layout) }
        .sortedBy { hypot(it.centerX() - badge.area.centerX(), it.centerY() - badge.area.centerY()) }
        .map { area ->
            Rung(
                MendKind.BADGE_MOVED,
                layout.copy(badge = badge.copy(area = area)),
                "$name was moved to another corner of the picture's window, so that it ${fault.effect()}."
            )
        }
    val removal = Rung(MendKind.BADGE_REMOVED, layout.copy(badge = null), "$name was left out because it ${fault.persists(fades = false)}.")

    return moves + removal
}

/**
 * True when a badge in [area] is drawn where it can be seen in [layout]: on the side of the picture's window that faces the
 * artboard's border when a seam, a wedge or a rider lies along the window's inner edge (the ground of the seam is drawn over, or
 * the same color as, the part of the window it takes), and clear of the logo's corner, the words, the button and the legal line. A
 * place that fails is no step: the badge is left out when none is left.
 */
private fun showsWhole(area: Area, layout: ShapeLayout): Boolean {
    val window = layout.picture?.area ?: return true
    val seamed = layout.seam != null || layout.riders.isNotEmpty()
    val upright = window.w == GRID

    val onBorder = when {
        !seamed -> true
        upright && window.y == 0 -> area.y == window.y
        upright -> area.y + area.h == window.y + window.h
        window.x == 0 -> area.x == window.x
        else -> area.x + area.w == window.x + window.w
    }

    val taken = listOfNotNull(layout.text.area, layout.button.area, layout.legal.area, logoZone(layout.logo.place))

    return onBorder && taken.none { it.shares(area) }
}

/** The cells the logo and its plate take at the corner [place], as far as the cells can say: three columns by two rows. */
private fun logoZone(place: LogoCorner): Area {
    val (x, y) = cornerPlaces.getValue(place)

    return Area(((GRID - LOGO_COLUMNS) * x).roundToInt(), ((GRID - LOGO_ROWS) * y).roundToInt(), LOGO_COLUMNS, LOGO_ROWS)
}

/** The four places a badge of the size of [badge] takes at the corners of [window], each kept on the artboard. */
private fun windowCorners(window: Area, badge: Area): List<Area> {
    val lefts = listOf(window.x, window.x + window.w - badge.w)
    val tops = listOf(window.y, window.y + window.h - badge.h)

    return lefts.flatMap { x ->
        tops.map { y -> badge.copy(x = x.coerceIn(0, GRID - badge.w), y = y.coerceIn(0, GRID - badge.h)) }
    }.distinct()
}

private fun Area.centerX(): Double = x + w / 2.0

private fun Area.centerY(): Double = y + h / 2.0
