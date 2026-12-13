package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LineEnd
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.SquareSide
import io.github.clacy44.creative.pipeline.template.plan.direct.model.StripSide
import io.github.clacy44.creative.pipeline.template.plan.direct.model.UprightSide

/**
 * Where a direction puts the photograph in one class: the [axis] of its canonical layout, and the flips that turn that
 * layout into the one asked for: [flipRows] puts the photograph at the bottom, [flipColumns] at the start.
 */
internal class Placement(
    val axis: Axis,
    val flipRows: Boolean = false,
    val flipColumns: Boolean = false
)

/** The strip's side that goes with a landscape and wide side word, for a direction that leaves the strip's own out. */
private fun LineEnd.stripSide(): StripSide = when (this) {
    LineEnd.START -> StripSide.START
    LineEnd.END -> StripSide.END
}

/** The placement of the photograph in [shape], from the four side words of [photo]. */
internal fun placementOf(shape: AspectClass, photo: PhotoDirection): Placement = when (shape) {
    AspectClass.SKYSCRAPER, AspectClass.TALL, AspectClass.PORTRAIT -> Placement(Axis.UPRIGHT, photo.upright == UprightSide.BOTTOM)
    AspectClass.SQUARE -> when (photo.square) {
        SquareSide.TOP -> Placement(Axis.UPRIGHT)
        SquareSide.START -> Placement(Axis.SIDE, flipColumns = true)
        SquareSide.END -> Placement(Axis.SIDE)
    }
    AspectClass.LANDSCAPE, AspectClass.WIDE -> Placement(Axis.SIDE, flipColumns = photo.end == LineEnd.START)
    AspectClass.STRIP -> when (photo.strip ?: photo.end.stripSide()) {
        StripSide.START -> Placement(Axis.SIDE, flipColumns = true)
        StripSide.END -> Placement(Axis.SIDE)
        // the photograph lies at an end of the strip, so that the words and the button are neighbors: a middle follows the side word
        StripSide.MIDDLE -> Placement(Axis.SIDE, flipColumns = photo.end == LineEnd.START)
    }
}
