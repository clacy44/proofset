package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes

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
val placedAreaLimits = AreaLimits(
    x = Limits(min = 0, max = GRID - 1),
    y = Limits(min = 0, max = GRID - 1),
    w = Limits(1, GRID),
    h = Limits(1, GRID),
    visibleCols = 1,
    visibleRows = 1
)

/** The picture may run off the artboard, but at least 2 by 2 cells of it must be on it. */
val pictureAreaLimits = AreaLimits(
    x = Limits(-3, GRID - 1),
    y = Limits(-3, GRID - 1),
    w = Limits(2, 18),
    h = Limits(2, 18),
    visibleCols = 2,
    visibleRows = 2
)

/** A panel may run off the artboard, but at least one cell of it must be on it. */
val panelAreaLimits = AreaLimits(
    x = Limits(-6, GRID - 1),
    y = Limits(-6, GRID - 1),
    w = Limits(1, 2 * GRID),
    h = Limits(1, 2 * GRID),
    visibleCols = 1,
    visibleRows = 1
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
val minimumLegalArea: Map<AspectClass, Cells> = planShapes.associateWith {
    if (it == AspectClass.SKYSCRAPER) Cells(12, 1) else Cells(4, 1)
}

/** The smallest area of a button that has one of its own. */
val minimumButtonArea: Map<AspectClass, Cells> = planShapes.associateWith {
    if (it == AspectClass.SKYSCRAPER) Cells(8, 1) else Cells(3, 1)
}

/** The most of the picture's visible cells that the panels over it may cover, in percent. */
const val MAX_PICTURE_COVER = 50

/**
 * A panel over the picture at this opacity or more is taken to cover it; a see-through one less opaque than this shows
 * it through.
 */
const val MIN_COVER_OPACITY = 80
