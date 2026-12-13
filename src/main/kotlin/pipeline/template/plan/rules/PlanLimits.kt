package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.format.AspectClass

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
 * The default angle, in degrees to the horizontal in the shape's nominal format, of every slanted edge of a band, a
 * corner or an outline of one, and of a brush (PlanDecor.kt); a plan may name another (LayoutPlan.angle).
 */
const val DIAGONAL_DEGREES = 18

/**
 * The most rows of twelve that the photograph of a story may take when the fit of the words sets them (LayoutPlan.storyRows); the
 * words keep at least a row between the photograph and their button of their own (PlanStory.kt). A count of 0 says that the story is
 * not derived and follows the square's layout in its own frame.
 */
const val MAX_STORY_ROWS = 6

/**
 * The smallest scale the story may draw its logo's box at (LayoutPlan.storyLogoScale); the story's law sets 0.8, one size smaller
 * (STORY_LOGO_SCALE).
 */
const val MIN_STORY_LOGO_SCALE = 0.5

/** The largest scale the story may draw its logo's box at: the tall layout's own size, which the story never draws the logo larger than. */
const val MAX_STORY_LOGO_SCALE = 1.0

/**
 * The least an anchor fraction of the story's crop may be (StoryCrop.anchorX and anchorY, as fractions of the photograph's width and
 * height).
 */
const val MIN_STORY_ANCHOR = 0.0

/** The most an anchor fraction of the story's crop may be. */
const val MAX_STORY_ANCHOR = 1.0

/** The least an anchor fraction of a class's picture may be (PictureAnchor.x and y, as fractions of the photograph's width and height). */
const val MIN_PICTURE_ANCHOR = 0.0

/** The most an anchor fraction of a class's picture may be. */
const val MAX_PICTURE_ANCHOR = 1.0

/** The angles, in degrees, that a plan may name for its slanted edges (LayoutPlan.angle); the rules refuse any other. */
val ANGLE_CHOICES: List<Int> = listOf(12, 18, 24, 30, 36)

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

/**
 * The strip's picture window may be one column wide, as narrow as a pack shot's whole pack needs at the largest strip, 970 by 90
 * (a window of two columns is 162 pixels wide there, which no zoom of a pack's picture fits to the 90 pixels of height): the
 * plain path's prompt still asks for at least 2 by 2 cells, which is more than the rules require.
 */
val stripPictureAreaLimits = AreaLimits(
    x = Limits(-3, GRID - 1),
    y = Limits(-3, GRID - 1),
    w = Limits(1, 18),
    h = Limits(2, 18),
    visibleCols = 1,
    visibleRows = 2
)

/** The limits of the picture window of [shape]: the strip's may be one column wide, every other class's is at least 2 by 2. */
fun pictureAreaLimitsOf(shape: AspectClass): AreaLimits = if (shape == AspectClass.STRIP) stripPictureAreaLimits else pictureAreaLimits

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
 * its box, plus two rows of margin. The wide and the strip, which a plan may write (PlanLayouts.wide, strip), are
 * measured with the button of their own that the class laws give them, so that the area holds the words alone. The wide's
 * words fit 8 rows from 2 columns, 5 rows from 4 and 4 rows from 6, and its 3 columns are the narrowest text column the
 * class laws write (a photograph of 5 cells); the strip's fit 9 rows from 4 columns, 6 rows from 6, and no height at all
 * at 3 columns (the headline of the smallest strip, 320 by 50, needs 59 px of a column that allows 42 px). The rules of
 * a plan read the five shapes it always wrote; these two are for the laws that write the banners.
 */
val minimumTextArea: Map<AspectClass, Cells> = mapOf(
    AspectClass.SKYSCRAPER to Cells(12, 4),
    AspectClass.TALL to Cells(10, 4),
    AspectClass.PORTRAIT to Cells(10, 4),
    AspectClass.SQUARE to Cells(5, 6),
    AspectClass.LANDSCAPE to Cells(5, 6),
    AspectClass.WIDE to Cells(5, 10),
    AspectClass.STRIP to Cells(4, 11)
)

/**
 * The smallest legal area of each shape. The wide and strip a plan may write (PlanLayouts.wide, strip) are listed after
 * the five; the prompt lists the five only.
 */
val minimumLegalArea: Map<AspectClass, Cells> = AspectClass.entries.associateWith {
    when (it) {
        AspectClass.SKYSCRAPER -> Cells(12, 1)
        AspectClass.WIDE -> Cells(3, 1)
        else -> Cells(4, 1)
    }
}

/**
 * The smallest area of a button that has one of its own. A strip's own button takes 4 columns: its label needs 100 px at
 * the smallest size and 3 columns of a 320 px banner are 80 px (PlanMinimumAreaTest).
 */
val minimumButtonArea: Map<AspectClass, Cells> = AspectClass.entries.associateWith {
    when (it) {
        AspectClass.SKYSCRAPER -> Cells(8, 1)
        AspectClass.WIDE, AspectClass.STRIP -> Cells(4, 1)
        else -> Cells(3, 1)
    }
}

/** The most of the picture's visible cells that the panels over it may cover, in percent. */
const val MAX_PICTURE_COVER = 50

/**
 * A panel over the picture at this opacity or more is taken to cover it; a see-through one less opaque than this shows
 * it through.
 */
const val MIN_COVER_OPACITY = 80
