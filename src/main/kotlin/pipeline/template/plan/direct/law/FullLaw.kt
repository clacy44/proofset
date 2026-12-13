package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.coversCell
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.holdsInSolidHalf
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.TextAlign
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_PICTURE_COVER
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import kotlin.math.min

/** The cells of the whole artboard: the photograph of a full layout. */
internal val wholeArtboard = Area(0, 0, GRID, GRID)

/**
 * The scrim that holds the words of the canonical layout on a photograph that is not tinted: a fade of the [ground], solid
 * at the edge the words stand at, as large as it must be for every area of the words to lie in its solid half. Null when
 * the fade would cover more of the photograph than the plan rules allow, or when the class has no such edge (a strip).
 */
internal fun scrimOf(axis: Axis, plot: Plot, ground: Role): Panel? {
    val parts = listOfNotNull(plot.text, plot.legal, plot.button)

    val (shape, area) = when (axis) {
        Axis.UPRIGHT -> {
            val height = 2 * (GRID - parts.minOf { it.y })
            PanelShape.FADE_FROM_BOTTOM to Area(0, GRID - height, GRID, height)
        }
        Axis.SIDE -> PanelShape.FADE_FROM_LEFT to Area(0, 0, 2 * parts.maxOf { it.x + it.w }, GRID)
    }

    val scrim = Panel(shape, area, ground, MAX_OPACITY, true)
    val cells = (0 until GRID).flatMap { y -> (0 until GRID).map { x -> Area(x, y, 1, 1) } }
    val covered = cells.count { scrim.coversCell(it) } * 100 / cells.size

    return scrim.takeIf { parts.all { part -> scrim.holdsInSolidHalf(part) } && covered <= MAX_PICTURE_COVER }
}

/**
 * A banner of a full photograph, the wide or the strip: the photograph in a window of its own at the end the placement
 * names (the same end as the landscape's), in the tone the direction asks, and the words, the legal line and the button
 * beside it on the ground, so that the product stands in its window and never on the headline (a photograph over the whole
 * banner gives the product no place off the words). The words stand on the ground, so the window keeps the direction's tone and the
 * product is not dimmed. The strip has three zones, the logo at the start, the words centered and the button of its own.
 */
private fun bannerWindow(shape: AspectClass, direction: ArtDirection, placement: Placement, notes: MutableList<LawNote>): ShapeLayout {
    val axis = placement.axis
    val treatment = treatmentOf(shape, axis, direction, notes)
    val cells = min(requestedCells(shape, axis, direction.photo.share, false), textCap(shape, axis, treatment))

    val layout = layoutFrom(
        shape = shape,
        direction = direction,
        placement = placement,
        treatment = treatment,
        picture = windowOf(pictureArea(axis, cells), PictureMask.NONE, direction.photo.tone),
        panels = emptyList(),
        plot = plotOf(shape, axis, cells, treatment, 0),
        seam = null,
        riders = emptyList(),
        notes = notes
    )

    val laidOut = if (shape == AspectClass.STRIP) layout.copy(text = layout.text.copy(align = TextAlign.CENTER)) else layout

    return laidOut.withCornerRiders(shape, direction, notes)
}

/**
 * The layout of [shape] for a full photograph: the photograph fills the artboard and the words sit on it,
 * either on the tint of the photograph (when the direction's tone is tinted) or on a scrim, a fade of the ground over the
 * photograph at the edge the words stand at. The scrim's solid half must hold the words and it may cover at most the
 * share of the photograph the plan rules allow, which only the smallest text areas of the class leave room for, so the
 * words then take the class's largest photograph share; where the scrim cannot be made the photograph is tinted instead
 * and [notes] says so. The cells of the words, the legal line, the button, the logo and the badge are the split's. A wide
 * banner and a strip have a window of the photograph at one end (bannerWindow). With [cells] a photograph that has no scrim takes
 * exactly that many cells (the fit of the words chooses them, LawBand.kt) and the notes do not say that the words limited it.
 */
internal fun fullLayout(
    shape: AspectClass,
    direction: ArtDirection,
    placement: Placement,
    notes: MutableList<LawNote>,
    cells: Int? = null
): ShapeLayout {
    if (shape == AspectClass.STRIP || shape == AspectClass.WIDE)
        return bannerWindow(shape, direction, placement, notes)

    val axis = placement.axis
    val treatment = treatmentOf(shape, axis, direction, notes)
    val tinted = direction.photo.tone == PictureTone.TINTED
    val scrimCells = min(maxCells(shape, axis), textCap(shape, axis, treatment))
    val scrimPlot = plotOf(shape, axis, scrimCells, treatment, 0)
    val scrim = if (tinted) null else scrimOf(axis, scrimPlot, direction.ground)

    if (!tinted && scrim == null)
        notes += LawNote(shape, "The ${shape.word} tints the photograph: a scrim under the words would cover more of it than the plan allows.")

    if (scrim != null)
        return layoutFrom(
            shape = shape,
            direction = direction,
            placement = placement,
            treatment = treatment,
            picture = windowOf(wholeArtboard, PictureMask.NONE, direction.photo.tone),
            panels = listOf(scrim),
            plot = scrimPlot,
            seam = null,
            riders = emptyList(),
            notes = notes
        ).withCornerRiders(shape, direction, notes)

    val wanted = requestedCells(shape, axis, direction.photo.share, false)
    val taken = cells ?: min(wanted, textCap(shape, axis, treatment))

    if (cells == null && taken < wanted)
        notes += limitedNote(shape, taken, wanted)

    return layoutFrom(
        shape = shape,
        direction = direction,
        placement = placement,
        treatment = treatment,
        picture = windowOf(wholeArtboard, PictureMask.NONE, PictureTone.TINTED),
        panels = emptyList(),
        plot = plotOf(shape, axis, taken, treatment, 0),
        seam = null,
        riders = emptyList(),
        notes = notes
    ).withCornerRiders(shape, direction, notes)
}
