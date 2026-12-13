package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.kindsNeedingSeam
import kotlin.math.min

/**
 * The layout of [shape] for a split: the photograph takes the cells its share gives it, one more beside a
 * diagonal seam and never over the class's maximum nor so many that the words lose the room their class needs; the words,
 * the legal line, the button, the logo and the badge go where the class grid puts them; the seam and the riders are the
 * direction's, a straight seam being written when a rider or a disc needs one. [placement] says which side the photograph
 * takes. The riders are measured on the layout as it stands, with its seam and no rider yet, so that dots and paint keep off the
 * words (RiderClear.kt); they are measured with the photograph on top or at the end, whatever [placement] says, so that a
 * photograph at the bottom or at the start gets the riders of the one on top or at the end, mirrored with it. The notes say
 * what was left out or changed. With [cells] the photograph takes exactly that many cells (the fit of the words chooses
 * them, LawBand.kt) and the notes do not say that the words limited it.
 */
internal fun splitLayout(
    shape: AspectClass,
    direction: ArtDirection,
    placement: Placement,
    notes: MutableList<LawNote>,
    cells: Int? = null
): ShapeLayout {
    val axis = placement.axis
    val treatment = treatmentOf(shape, axis, direction, notes)
    val wanted = requestedCells(shape, axis, direction.photo.share, direction.isDiagonal())
    val taken = cells ?: min(wanted, textCap(shape, axis, treatment))

    if (cells == null && taken < wanted)
        notes += limitedNote(shape, taken, wanted)

    val window = pictureArea(axis, taken)
    val plot = plotOf(shape, axis, taken, treatment, edgeOf(axis, window))
    val bare = layoutFrom(
        shape = shape,
        direction = direction,
        placement = Placement(axis),
        treatment = treatment,
        picture = windowOf(window, PictureMask.NONE, direction.photo.tone),
        panels = emptyList(),
        plot = plot,
        seam = seamOf(direction, needed = true),
        riders = emptyList(),
        notes = mutableListOf()
    )
    val riders = ridersOf(shape, direction.riders, direction.ground, bare, bare.mirrored(placement), notes)
    val seam = seamOf(direction, needed = riders.any { it.kind in kindsNeedingSeam } || treatment == Treatment.DISC)

    return layoutFrom(
        shape = shape,
        direction = direction,
        placement = placement,
        treatment = treatment,
        picture = windowOf(window, PictureMask.NONE, direction.photo.tone),
        panels = emptyList(),
        plot = plot,
        seam = seam,
        riders = riders,
        notes = notes
    )
}
