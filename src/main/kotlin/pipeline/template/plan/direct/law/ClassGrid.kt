package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.layout.seam.DISC_MAX_SIZE
import io.github.clacy44.creative.pipeline.template.layout.seam.DISC_MIN_SHARE
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoShare
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.rules.Cells
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.minimumTextArea
import kotlin.math.min

/** Where the photograph lies in a class's canonical layout: on top, or at the end (the right). */
internal enum class Axis {
    UPRIGHT,
    SIDE
}

/** What the button takes of the layout: nothing (it ends the text column), an area of its own, or a disc on the seam. */
internal enum class Treatment {
    COLUMN,
    OWN,
    DISC
}

/** The cells of the photograph along the class's long axis for each share, and the most the class gives it. */
private class Shares(
    val compact: Int,
    val regular: Int,
    val generous: Int,
    val max: Int
) {

    fun of(share: PhotoShare): Int = when (share) {
        PhotoShare.COMPACT -> compact
        PhotoShare.REGULAR -> regular
        PhotoShare.GENEROUS -> generous
    }
}

/** The shares of the classes whose photograph lies on top (a square takes it there when the direction says top). */
private val uprightShares = mapOf(
    AspectClass.SKYSCRAPER to Shares(4, 5, 6, 7),
    AspectClass.TALL to Shares(5, 6, 7, 7),
    AspectClass.PORTRAIT to Shares(5, 6, 7, 7),
    AspectClass.SQUARE to Shares(4, 5, 5, 5)
)

/** The shares of the classes whose photograph lies at one end. */
private val sideShares = mapOf(
    AspectClass.SQUARE to Shares(5, 6, 7, 7),
    AspectClass.LANDSCAPE to Shares(5, 6, 7, 7),
    AspectClass.WIDE to Shares(3, 4, 4, 4),
    AspectClass.STRIP to Shares(2, 2, 2, 2)
)

/** The column where the words of a wide banner start: the three before it are the logo's, which the smallest size, 320 by 100, needs. */
internal const val WIDE_TEXT_X = 3

/** The column where the words of a strip start: the two before it are the logo's. */
internal const val STRIP_TEXT_X = 2

/** The columns the button of a strip takes: a label at the smallest strip, 320 by 50, needs four. */
private const val STRIP_BUTTON_COLUMNS = 4

/** The row of an upright class and the column of a side class where the button's area of its own starts. */
private const val OWN_ROW = 10

/** The most columns the own button of a side class takes. */
private const val OWN_COLUMNS = 4

/** The most columns and rows of cells a disc's area is tried at. */
private const val DISC_TRIED = 6

/** The fewest columns the plan rules give a button's own area. */
private const val BUTTON_MIN_COLUMNS = 3

/** The fewest rows a disc's area has in an upright class: it must lie on both sides of the seam, which is a row line. */
private const val UPRIGHT_DISC_ROWS = 2

/** The cells of the photograph that a share asks for, a diagonal seam taking one more, never over the class maximum. */
internal fun requestedCells(shape: AspectClass, axis: Axis, share: PhotoShare, diagonal: Boolean): Int {
    val table = (if (axis == Axis.UPRIGHT) uprightShares else sideShares).getValue(shape)

    return min(table.of(share) + if (diagonal) 1 else 0, table.max)
}

/** The most cells of its axis the class gives the photograph. */
internal fun maxCells(shape: AspectClass, axis: Axis): Int = (if (axis == Axis.UPRIGHT) uprightShares else sideShares).getValue(shape).max

/**
 * The most cells the photograph may take so that the text area keeps the minimum of its class (PlanLimits.kt): the rows
 * under the photograph and the legal row in an upright class, less the row the button takes when it is not in the
 * column; the columns beside it in a side class, less the column a disc takes, and the columns before the words in a
 * wide banner (the logo's) and a strip (the logo's and the button's). A class with no minimum has no cap.
 */
internal fun textCap(shape: AspectClass, axis: Axis, treatment: Treatment): Int {
    val least = minimumTextArea[shape] ?: return Int.MAX_VALUE
    val spare = if (treatment == Treatment.COLUMN) 0 else 1

    return when (axis) {
        Axis.UPRIGHT -> GRID - 1 - spare - least.rows
        Axis.SIDE -> GRID - (if (treatment == Treatment.DISC) 1 else 0) - sideBefore(shape) - least.cols
    }
}

/** The columns of a side class the words and the photograph leave: the logo's in a wide banner, the logo's and button's in a strip. */
private fun sideBefore(shape: AspectClass): Int = when (shape) {
    AspectClass.WIDE -> WIDE_TEXT_X
    AspectClass.STRIP -> STRIP_TEXT_X + STRIP_BUTTON_COLUMNS
    else -> 0
}

/** The photograph's window for [cells] cells of its axis. */
internal fun pictureArea(axis: Axis, cells: Int): Area = when (axis) {
    Axis.UPRIGHT -> Area(0, 0, GRID, cells)
    Axis.SIDE -> Area(GRID - cells, 0, cells, GRID)
}

/** The line of the photograph's window that faces the ground: its bottom row on top, else its left column. */
internal fun edgeOf(axis: Axis, window: Area): Int = if (axis == Axis.UPRIGHT) window.y + window.h else window.x

/**
 * The area, in whole cells, of a disc on the seam in [shape] with the photograph on [axis], or null when no such area
 * holds one. The disc's diameter is the area's shorter side at the class's nominal size (the first of its built-in
 * sizes, which is where the plan rules measure it); it must be between [DISC_MIN_SHARE] and [DISC_MAX_SIZE] of that size's
 * shorter side. The area is at least [BUTTON_MIN_COLUMNS] wide, as a button's own area must be, and, in an upright class,
 * at least two rows so that it lies on both sides of the seam. Of those that qualify the one with the largest disc is taken,
 * and of equals the smallest area.
 */
internal fun discCells(shape: AspectClass, axis: Axis): Cells? {
    val nominal = builtInFormats().first { aspectClassOf(it) == shape }
    val unit = minOf(nominal.width, nominal.height)
    val rows = if (axis == Axis.UPRIGHT) UPRIGHT_DISC_ROWS else 1
    val tried = (BUTTON_MIN_COLUMNS..DISC_TRIED).flatMap { w -> (rows..DISC_TRIED).map { h -> Cells(w, h) } }

    fun diameter(cells: Cells): Double = min(cells.cols * nominal.width, cells.rows * nominal.height) / GRID.toDouble()

    return tried
        .filter { diameter(it) in DISC_MIN_SHARE * unit..DISC_MAX_SIZE * unit }
        .minWithOrNull(compareBy<Cells>({ -diameter(it) }, { it.cols * it.rows }, { it.cols }))
}

/** The cells of a class in its canonical layout: the words, the legal line, the button's own area and the badge. */
internal class Plot(
    val text: Area,
    val legal: Area,
    val button: Area?,
    val badge: Area?
)

/**
 * The badge's size in cells: 3 by 2 in a square and a landscape, 3 by 1 in a portrait (a cell there is 90 by 112 pixels, so 2 by 2
 * was an upright box of 180 by 225 in which the label came out a few pixels high; 3 by 1 is a ribbon of 270 by 112), 2 by 2 in
 * the tall class and the wide banner, and none in a skyscraper or a strip.
 */
private fun badgeSize(shape: AspectClass): Pair<Int, Int>? = when (shape) {
    AspectClass.SKYSCRAPER, AspectClass.STRIP -> null
    AspectClass.SQUARE, AspectClass.LANDSCAPE -> 3 to 2
    AspectClass.PORTRAIT -> 3 to 1
    AspectClass.TALL, AspectClass.WIDE -> 2 to 2
}

/** The badge's cells: the photograph's top corner away from the logo, which is at the top left. */
private fun badgeArea(shape: AspectClass): Area? = badgeSize(shape)?.let { (w, h) -> Area(GRID - w, 0, w, h) }

/**
 * The cells of [shape] with the photograph's [cells] along [axis] and the window's inner edge at [edge] (the row of the
 * window's bottom edge, or the column of its left edge, which a disc is centered on). In an upright class the words are
 * the full width of the column (the whole width in a skyscraper, ten cells in the others) under the photograph, the
 * legal line is the last row, a button of its own takes the row above it and a disc takes the rows round the edge. In a
 * side class the words are the column beside the photograph, a button of its own takes two rows under them and a disc
 * takes two columns round the edge. The wide banner and the strip have their own cells: the button of the wide rides under
 * the words, in the text's own stack, and the strip's takes a column of its own, four cells wide.
 */
internal fun plotOf(shape: AspectClass, axis: Axis, cells: Int, treatment: Treatment, edge: Int): Plot = when {
    shape == AspectClass.WIDE -> Plot(
        text = Area(WIDE_TEXT_X, 0, GRID - WIDE_TEXT_X - cells, 10),
        legal = Area(WIDE_TEXT_X, 10, GRID - WIDE_TEXT_X - cells, 2),
        button = null,
        badge = badgeArea(shape)
    )
    shape == AspectClass.STRIP -> Plot(
        text = Area(STRIP_TEXT_X, 0, GRID - STRIP_BUTTON_COLUMNS - STRIP_TEXT_X - cells, 11),
        legal = Area(STRIP_TEXT_X, 11, GRID - STRIP_BUTTON_COLUMNS - STRIP_TEXT_X - cells, 1),
        button = Area(GRID - STRIP_BUTTON_COLUMNS - cells, 1, STRIP_BUTTON_COLUMNS, 10),
        badge = null
    )
    axis == Axis.UPRIGHT -> uprightPlot(shape, cells, treatment, edge)
    else -> sidePlot(shape, cells, treatment, edge)
}

private fun uprightPlot(shape: AspectClass, cells: Int, treatment: Treatment, edge: Int): Plot {
    val x = if (shape == AspectClass.SKYSCRAPER) 0 else 1
    val w = GRID - 2 * x

    return when (treatment) {
        Treatment.COLUMN -> Plot(Area(x, cells, w, GRID - 1 - cells), Area(x, GRID - 1, w, 1), null, badgeArea(shape))
        Treatment.OWN -> Plot(
            text = Area(x, cells, w, OWN_ROW - cells),
            legal = Area(x, GRID - 1, w, 1),
            button = Area(x, OWN_ROW, w, 1),
            badge = badgeArea(shape)
        )
        Treatment.DISC -> {
            val disc = checkNotNull(discCells(shape, Axis.UPRIGHT)) { "no disc fits the ${shape}" }
            val top = edge + disc.rows / 2

            Plot(
                text = Area(x, top, w, OWN_ROW + 1 - top),
                legal = Area(x, GRID - 1, w, 1),
                button = Area((GRID - disc.cols) / 2, edge - disc.rows / 2, disc.cols, disc.rows),
                badge = badgeArea(shape)
            )
        }
    }
}

private fun sidePlot(shape: AspectClass, cells: Int, treatment: Treatment, edge: Int): Plot {
    val w = GRID - cells

    return when (treatment) {
        Treatment.COLUMN -> Plot(Area(0, 1, w, 9), Area(0, GRID - 1, w, 1), null, badgeArea(shape))
        Treatment.OWN -> Plot(
            text = Area(0, 1, w, 8),
            legal = Area(0, GRID - 1, w, 1),
            button = Area(0, 9, min(OWN_COLUMNS, w), 2),
            badge = badgeArea(shape)
        )
        Treatment.DISC -> {
            val disc = checkNotNull(discCells(shape, Axis.SIDE)) { "no disc fits the ${shape}" }

            Plot(
                text = Area(0, 1, edge - 1, 9),
                legal = Area(0, GRID - 1, w, 1),
                button = Area(edge - 1, (GRID - disc.rows) / 2, disc.cols, disc.rows),
                badge = badgeArea(shape)
            )
        }
    }
}
