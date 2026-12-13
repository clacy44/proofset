package io.github.clacy44.creative.pipeline.template.plan.compiler.marks

import io.github.clacy44.creative.pipeline.document.Point
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.LengthTerm
import io.github.clacy44.creative.pipeline.template.LengthUnit
import io.github.clacy44.creative.pipeline.template.parseLength
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.word
import io.github.clacy44.creative.pipeline.template.plan.compiler.number
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * The widest a hairline can be drawn, in cells: 0.012u of an artboard whose short side is the cell's own side is 0.144
 * of a cell, and a pixel more at the smallest sizes. A mark's reach counts it.
 */
internal const val LINE_CELLS = 0.16

/** What rounding forgives, in cells, so that a box that ends on a cell's edge does not take the next cell. */
internal const val EDGE = 1e-6

/** A box in cells of the grid, as fractions of a cell. */
internal data class MarkReach(
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double
)

/**
 * One small shape of a mark before the studio decides to keep it: how it is drawn ([kind], [box], [points], [opacity]
 * as a share of the panel's) and the [reach], the box in cells that it lies in at every size of the shape. A hairline's
 * reach counts the widest it can be drawn.
 */
internal class MarkPart(
    val kind: ShapeKind,
    val box: BoxSpec,
    val reach: MarkReach,
    val points: List<Point> = emptyList(),
    val opacity: Double = 1.0
)

/**
 * The area of a mark panel as the geometry sees it: sizes are in cell heights, so that a square is a square, in the
 * nominal artboard of the shape. [aspect] is the width of a cell over its height there. A part is placed in the frame
 * by [place], so it lies in the panel's area in cells whatever the size of the artboard; [line] is a hairline's width
 * and [angle] the plan's angle in degrees, which a brush leans at.
 */
internal class MarkFrame(
    val area: Area,
    val aspect: Double,
    val line: String,
    val angle: Int
) {

    val width = area.w * aspect
    val height = area.h.toDouble()
    val long = max(width, height)
    val short = min(width, height)
    val wide = width >= height

    /**
     * The reach, in cells, of the box that starts at [x], [y] (cell heights from the area's corner) and is [w] by [h]
     * cell heights.
     */
    fun place(x: Double, y: Double, w: Double, h: Double) = MarkReach(
        x = area.x + x / aspect,
        y = area.y + y,
        w = w / aspect,
        h = h
    )
}

internal fun cellBox(r: MarkReach, aspect: Double? = null) = BoxSpec(
    x = "${number(r.x / GRID)}w",
    y = "${number(r.y / GRID)}h",
    w = "${number(r.w / GRID)}w",
    h = "${number(r.h / GRID)}h",
    aspect = aspect
)

/** A length written as a sum of terms, as the template files write one. */
private fun joinLength(terms: List<LengthTerm>): String = terms.withIndex().joinToString("") { (i, term) ->
    val unit = term.unit.name.lowercase()

    when {
        i == 0 -> "${number(term.value)}$unit"
        term.value < 0 -> " - ${number(-term.value)}$unit"
        else -> " + ${number(term.value)}$unit"
    }
}

/**
 * [cells] twelfths of the artboard's [unit], moved by [times] widths of the line: 0 starts the line there, -0.5 centers
 * it there and -1 ends it there.
 */
internal fun lengthAt(cells: Double, unit: LengthUnit, line: String, times: Double): String {
    val moved = if (times == 0.0) emptyList() else parseLength(line).terms.map { LengthTerm(it.value * times, it.unit) }

    return joinLength(listOf(LengthTerm(cells / GRID, unit)) + moved)
}

internal fun polygon(
    frame: MarkFrame,
    x: Double,
    y: Double,
    w: Double,
    h: Double,
    points: List<Point>,
    opacity: Double = 1.0
): MarkPart {
    val reach = frame.place(x, y, w, h)

    return MarkPart(
        kind = ShapeKind.POLYGON,
        box = cellBox(reach),
        reach = reach,
        points = points,
        opacity = opacity
    )
}

/** The word's small shapes in [frame], all of them, before any is left out. */
internal fun partsOf(word: PanelShape, frame: MarkFrame): List<MarkPart> = when (word) {
    PanelShape.DOTS -> dots(frame)
    PanelShape.HATCH -> hatch(frame)
    PanelShape.PERFORATION -> perforation(frame)
    PanelShape.BARCODE -> barcode(frame)
    PanelShape.RAYS -> rays(frame)
    PanelShape.RULE -> rule(frame)
    PanelShape.CORNER_MARKS -> cornerMarks(frame)
    PanelShape.CHEVRONS -> chevrons(frame)
    PanelShape.BRUSH -> brush(frame)
    else -> error("a ${word.word} is not a texture mark")
}

/** The fewest parts of each word that still read as its motif; a mark left with fewer after keep-out is not drawn. */
internal val minimumParts: Map<PanelShape, Int> = mapOf(
    PanelShape.DOTS to 3,
    PanelShape.HATCH to 3,
    PanelShape.PERFORATION to 4,
    PanelShape.BARCODE to 8,
    PanelShape.RAYS to 4,
    PanelShape.RULE to 1,
    PanelShape.CORNER_MARKS to 4,
    PanelShape.CHEVRONS to 2,
    PanelShape.BRUSH to 2
)

/** The cells of the grid that `reach` touches by more than an edge. */
internal fun MarkReach.cells(): List<Area> {
    val columns = floor(x + EDGE).toInt() until ceil(x + w - EDGE).toInt()
    val rows = floor(y + EDGE).toInt() until ceil(y + h - EDGE).toInt()

    return rows.flatMap { row ->
        columns.map { column ->
            Area(
                x = column,
                y = row,
                w = 1,
                h = 1
            )
        }
    }
}

/** Whether `reach` lies wholly on the artboard. */
internal fun MarkReach.onArtboard(): Boolean = x >= -EDGE && y >= -EDGE && x + w <= GRID + EDGE && y + h <= GRID + EDGE
