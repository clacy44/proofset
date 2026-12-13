package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoShare
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import kotlin.math.min

/**
 * The cells the photograph may take in one class: the [band] the fit of the words chooses from, from the compact share to one more
 * than the direction's share asks for, and the [given] cells the laws write when nothing chooses.
 */
internal class LawCells(
    val band: IntRange,
    val given: Int
)

/**
 * The band and the given cells of [shape] under [resolved], or null where the fit of the words has nothing to choose: a banner (the
 * wide and the strip are not decided by their words), and a full photograph under a scrim, which always
 * takes the class's largest share (a full photograph that is the product itself has a window and no scrim, PackShotLaw.kt). The band
 * starts at the compact share and ends one cell above the direction's share (a diagonal seam already takes one more), never over the
 * class's maximum nor so many that the words lose the room their class needs; a band that would start above its end is the end alone.
 */
internal fun lawCells(shape: AspectClass, resolved: Resolved): LawCells? {
    if (shape == AspectClass.WIDE || shape == AspectClass.STRIP)
        return null

    val direction = resolved.directionIn(shape, mutableListOf())
    val axis = resolved.placementIn(shape).axis
    val treatment = treatmentOf(shape, axis, direction, mutableListOf())
    val cap = textCap(shape, axis, treatment)

    if (direction.arrangement == Arrangement.FULL && !resolved.packShot) {
        val scrimPlot = plotOf(shape, axis, min(maxCells(shape, axis), cap), treatment, 0)
        val scrim = if (direction.photo.tone == PictureTone.TINTED) null else scrimOf(axis, scrimPlot, direction.ground)

        if (scrim != null)
            return null
    }

    val diagonal = direction.isDiagonal()
    val wanted = requestedCells(shape, axis, direction.photo.share, diagonal)
    val top = min(min(wanted + 1, maxCells(shape, axis)), cap)
    val floor = requestedCells(shape, axis, PhotoShare.COMPACT, false)

    return LawCells(band = min(floor, top)..top, given = min(wanted, cap))
}

/** The band of [shape] under [resolved] (see [lawCells]), or null where there is none. */
internal fun lawBand(shape: AspectClass, resolved: Resolved): IntRange? = lawCells(shape, resolved)?.band

/**
 * The layout the laws write for [shape] under [resolved] with the photograph taking [cells] cells: the split, the inset or the full
 * photograph of the direction, as expandDirection writes it, without the note that the words limited the photograph.
 */
internal fun lawLayoutAt(shape: AspectClass, resolved: Resolved, cells: Int): ShapeLayout {
    val notes = mutableListOf<LawNote>()
    val direction = resolved.directionIn(shape, notes)
    val placement = resolved.placementIn(shape)

    return when (direction.arrangement) {
        Arrangement.SPLIT -> splitLayout(shape, direction, placement, notes, cells)
        Arrangement.FULL -> fullLayoutOf(shape, resolved, notes, cells)
        Arrangement.INSET -> insetLayout(shape, direction, placement, notes, cells)
    }
}
