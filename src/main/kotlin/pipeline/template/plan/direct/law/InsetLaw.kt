package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import kotlin.math.min

/** The fewest cells each way a picture window may have (the plan rules ask for two by two). */
private const val LEAST_WINDOW = 2

/**
 * The split window shrunk by one cell on the side that faces the ground, so that it stands inside the artboard's border
 * there; a side that is on the border keeps it. A window that would be left with fewer than two cells is kept as it is.
 */
private fun shrunk(axis: Axis, window: Area): Area {
    val smaller = when (axis) {
        Axis.UPRIGHT -> window.copy(h = window.h - 1)
        Axis.SIDE -> window.copy(x = window.x + 1, w = window.w - 1)
    }

    return if (smaller.w >= LEAST_WINDOW && smaller.h >= LEAST_WINDOW) smaller else window
}

/**
 * The layout of [shape] for an inset: the split's cells for the words, the legal line, the button, the
 * logo and the badge, and the split's window shrunk by one cell on the side that is not on the artboard's border, with
 * the direction's mask. There is no seam, so no rider lies on it, but the corner marks (the swaths and the dots) keep their
 * place at the corners of the frame: a masked window's edge is its mask. A button that asks for the seam straddles the
 * mask's edge. With [cells] the photograph takes exactly that many cells before the window is shrunk (the fit of the words
 * chooses them, LawBand.kt) and the notes do not say that the words limited it.
 */
internal fun insetLayout(
    shape: AspectClass,
    direction: ArtDirection,
    placement: Placement,
    notes: MutableList<LawNote>,
    cells: Int? = null
): ShapeLayout {
    val axis = placement.axis
    val treatment = treatmentOf(shape, axis, direction, notes)
    val wanted = requestedCells(shape, axis, direction.photo.share, false)
    val taken = cells ?: min(wanted, textCap(shape, axis, treatment))

    if (cells == null && taken < wanted)
        notes += limitedNote(shape, taken, wanted)

    val window = shrunk(axis, pictureArea(axis, taken))

    return layoutFrom(
        shape = shape,
        direction = direction,
        placement = placement,
        treatment = treatment,
        picture = windowOf(window, direction.photo.mask, direction.photo.tone),
        panels = emptyList(),
        plot = plotOf(shape, axis, taken, treatment, edgeOf(axis, window)),
        seam = null,
        riders = emptyList(),
        notes = notes
    ).withCornerRiders(shape, direction, notes)
}
