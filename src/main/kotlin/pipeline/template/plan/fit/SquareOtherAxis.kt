package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.direct.law.Axis
import io.github.clacy44.creative.pipeline.template.plan.direct.law.Placement
import io.github.clacy44.creative.pipeline.template.plan.direct.law.Resolved
import io.github.clacy44.creative.pipeline.template.plan.direct.law.lawWindowCells
import io.github.clacy44.creative.pipeline.template.plan.direct.law.requestedCells
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LineEnd
import io.github.clacy44.creative.pipeline.template.plan.direct.model.SquareSide
import io.github.clacy44.creative.pipeline.template.plan.direct.model.UprightSide
import io.github.clacy44.creative.pipeline.template.plan.fill.counted
import kotlin.math.abs

/**
 * [this] with the square's photograph on [axis]: across the frame's width at the end the direction's own upright word names, or beside the
 * words at the end its square word names (its landscape word when the square's is top).
 */
internal fun Resolved.withSquareOn(axis: Axis): Resolved {
    val photo = direction.photo
    val atStart = if (photo.square == SquareSide.TOP) photo.end == LineEnd.START else photo.square == SquareSide.START

    val placement = when (axis) {
        Axis.UPRIGHT -> Placement(Axis.UPRIGHT, flipRows = photo.upright == UprightSide.BOTTOM)
        Axis.SIDE -> Placement(Axis.SIDE, flipColumns = atStart)
    }

    return Resolved(direction, placements + (AspectClass.SQUARE to placement), packShot)
}


/**
 * The layouts of a square when no window on the axis of its plan shows every known product whole at any count the law allows:
 * the square's other axis, so a wide product has the photograph across the frame's width (the words in the rest, as the portrait is laid)
 * and a tall one has it beside the words. The counts the law allows nearest the share the direction asks for come first, and the button
 * joins the words' column where a row of its own left the words too few. The seam of a split is laid by the same law at either axis.
 */
internal fun squareOtherAxisAttempts(resolved: Resolved, axis: Axis, noun: String): Sequence<Attempt> {
    val other = if (axis == Axis.SIDE) Axis.UPRIGHT else Axis.SIDE
    val moved = resolved.withSquareOn(other)
    val placement = moved.placementIn(AspectClass.SQUARE)
    val wanted = requestedCells(AspectClass.SQUARE, other, resolved.direction.photo.share, false)
    val ownCounts = lawWindowCells(AspectClass.SQUARE, moved)
    val columnCounts = lawWindowCells(AspectClass.SQUARE, moved.withButtonInColumn()).filter { it !in ownCounts }
    val nearest = compareBy<Int>({ abs(it - wanted) }, { -it })
    val told = { cells: Int ->
        if (other == Axis.UPRIGHT) {
            val end = if (placement.flipRows) "bottom" else "top"

            "The square lays the photograph across the frame's width, ${counted(cells, "row")} deep at the $end, so that the whole $noun shows"
        } else {
            val end = if (placement.flipColumns) "start" else "end"

            "The square sets the photograph beside the words, ${counted(cells, "column")} wide at the $end, so that the whole $noun shows"
        }
    }

    val withOwnButton = ownCounts.sortedWith(nearest).asSequence().map {
        Attempt(laidAt(AspectClass.SQUARE, moved, it, placement), "${told(it)}.")
    }
    val withColumnButton = columnCounts.sortedWith(nearest).asSequence().map {
        val sentence = "${told(it)}, and the button joins the words' column: a row of its own left the words too few."

        Attempt(laidAt(AspectClass.SQUARE, moved.withButtonInColumn(), it, placement), sentence)
    }

    return withOwnButton + withColumnButton
}
