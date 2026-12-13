package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LineEnd
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.TextAlign
import io.github.clacy44.creative.pipeline.template.plan.rules.pictureAreaLimitsOf
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import kotlin.math.min

// The photograph of a pack shot is the product itself: a tone would recolor the product, and words that lie on the photograph
// lie on the product. So the laws never tone it and never put the words over it. A split and an inset already keep the
// words off the photograph, so for them only the tone changes (and an upright square, whose window would be wide and short, is set at
// the end); a full photograph is set as a field in the ground's role
// with the photograph in a window of the class's share, which is what the wide banner and the strip always had.

/**
 * [this] as the laws read it for a photograph that is the product itself: the tone of the photograph is none, whatever the
 * direction says, and [notes] says so when the direction asked for another tone.
 */
internal fun Resolved.readAsPackShot(notes: MutableList<LawNote>): Resolved {
    if (direction.photo.tone != PictureTone.NONE)
        notes += LawNote(null, "The photograph is the product itself, so its tone is written as none: a tone would recolor the product.")

    val upright = direction.arrangement == Arrangement.SPLIT && placementIn(AspectClass.SQUARE).axis == Axis.UPRIGHT

    if (upright)
        notes += LawNote(AspectClass.SQUARE, "The square sets the photograph beside the words: a wide, short window on top cannot hold an upright pack.")

    val side = Placement(Axis.SIDE, flipColumns = direction.photo.end == LineEnd.START)
    val placed = if (upright) placements + (AspectClass.SQUARE to side) else placements

    return Resolved(direction.withoutTone(), placed, packShot = true)
}

/**
 * [this] read for a picture of [kind]: as a pack shot when it is one (the stage reads the direction as expandDirection did), else as
 * it is.
 */
internal fun Resolved.forPicture(kind: PictureKind?, located: Boolean = false): Resolved = when {
    kind == PictureKind.PACK_SHOT -> readAsPackShot(mutableListOf())
    kind == PictureKind.SCENE && located -> asLocatedScene(mutableListOf())
    else -> this
}

/**
 * The layout of [shape] for a full photograph under [resolved]: a window beside the words for a pack shot, else the photograph over
 * the artboard.
 */
internal fun fullLayoutOf(shape: AspectClass, resolved: Resolved, notes: MutableList<LawNote>, cells: Int? = null): ShapeLayout {
    val placement = resolved.placementIn(shape)

    if (resolved.packShot)
        return packShotLayout(shape, resolved.direction, placement, notes, cells)

    val laid = fullLayout(shape, resolved.direction, placement, mutableListOf(), cells)

    // Where no scrim can be made the full photograph is tinted instead; over a scene with a located product that would recolor it, so the photograph is
    // set in a window beside the words, as the clearing of the full photographs sets it.
    if (resolved.locatedScene && laid.picture?.tone == PictureTone.TINTED)
        return fullWindowLayout(shape, resolved, notes, cells)

    return fullLayout(shape, resolved.direction, placement, notes, cells)
}

private fun ArtDirection.withoutTone(): ArtDirection = copy(photo = photo.copy(tone = PictureTone.NONE))

/**
 * The layout of [shape] for a full photograph that is the product itself: the ground of the direction, and the photograph in
 * a window of the class's share at the end the placement names, without a tone, and the words, the legal line, the button and
 * the logo beside it on the ground, so that the product stands in its window and never under the words. It is the layout
 * the wide banner and the strip have for a full photograph (FullLaw.kt), in every class: the cells of the words, the legal
 * line, the button, the logo and the badge are the ones of the full photograph's, and the strip has its words centered.
 * With [cells] the photograph takes exactly that many cells (the fit of the words chooses them, LawBand.kt) and the notes
 * do not say that the words limited it.
 */
internal fun packShotLayout(
    shape: AspectClass,
    direction: ArtDirection,
    placement: Placement,
    notes: MutableList<LawNote>,
    cells: Int? = null
): ShapeLayout = windowLayout(
    shape = shape,
    direction = direction,
    placement = placement,
    tone = PictureTone.NONE,
    windowNote = "The ${shape.word} sets the photograph in a window beside the words: it is the product itself, so the words never lie on it.",
    notes = notes,
    cells = cells
)

/**
 * The layout of [shape] for a full photograph whose scene shows a located product that the full photograph's scrim or tint would
 * cover: the photograph in a window beside the words, as a pack shot's (packShotLayout), with the tone the direction asks for kept,
 * so that the product stands clear of the words and the design stays the direction's. A square whose placement is upright is set
 * at the side, at the end the photograph asks for, as a pack shot's is, since a wide, short window on top cannot hold an upright
 * product. [notes] says what the law did. With [placed] the window stands where that placement says, whatever the class: the fit of the
 * windows lays a square's window across the frame's width where none beside the words shows the product whole.
 */
internal fun fullWindowLayout(
    shape: AspectClass,
    resolved: Resolved,
    notes: MutableList<LawNote>,
    cells: Int? = null,
    placed: Placement? = null
): ShapeLayout {
    val direction = resolved.direction

    return windowLayout(
        shape = shape,
        direction = direction,
        placement = placed ?: windowPlacement(shape, resolved),
        tone = direction.photo.tone,
        windowNote = "The ${shape.word} sets the photograph in a window beside the words, so that the product stands clear of them.",
        notes = notes,
        cells = cells
    )
}

/**
 * The most cells the photograph of [shape] can take in the window of [fullWindowLayout] and leave the words the room their class
 * needs, so that the window fills what the words leave (no band of rows or columns lies empty between them).
 */
internal fun fullWindowCells(shape: AspectClass, resolved: Resolved): Int {
    val axis = windowPlacement(shape, resolved).axis
    val treatment = treatmentOf(shape, axis, resolved.direction, mutableListOf())

    return min(maxCells(shape, axis), textCap(shape, axis, treatment))
}

/**
 * The cell counts the photograph of a pack shot in [shape] may take under [resolved], from the fewest the plan rules give a
 * picture window (PlanLimits.kt) to the most the class gives it that leaves the words the room their class needs ([textCap]):
 * the counts the fit of the pack's window chooses from (PackWindowFit.kt).
 */
internal fun lawWindowCells(shape: AspectClass, resolved: Resolved): IntRange {
    val axis = resolved.placementIn(shape).axis
    val treatment = treatmentOf(shape, axis, resolved.direction, mutableListOf())

    return pictureAreaLimitsOf(shape).w.min..min(maxCells(shape, axis), textCap(shape, axis, treatment))
}

/** Where the window of [shape] stands: the placement of the photograph, and for a square whose photograph is on top the side. */
private fun windowPlacement(shape: AspectClass, resolved: Resolved): Placement {
    val placement = resolved.placementIn(shape)
    val upright = shape == AspectClass.SQUARE && placement.axis == Axis.UPRIGHT

    return if (upright) Placement(Axis.SIDE, flipColumns = resolved.direction.photo.end == LineEnd.START) else placement
}

/**
 * The layout of [shape] with the photograph in a window of the class's share at the end [placement] names, in [tone], and the
 * words, the legal line, the button and the logo beside it on the ground. [windowNote] is the note a window that is not a banner's
 * writes; the rest is as packShotLayout says.
 */
private fun windowLayout(
    shape: AspectClass,
    direction: ArtDirection,
    placement: Placement,
    tone: PictureTone,
    windowNote: String,
    notes: MutableList<LawNote>,
    cells: Int? = null
): ShapeLayout {
    val axis = placement.axis
    val treatment = treatmentOf(shape, axis, direction, notes)
    val wanted = requestedCells(shape, axis, direction.photo.share, false)
    val taken = cells ?: min(wanted, textCap(shape, axis, treatment))
    val banner = shape == AspectClass.WIDE || shape == AspectClass.STRIP

    if (cells == null && taken < wanted && !banner)
        notes += limitedNote(shape, taken, wanted)

    if (!banner)
        notes += LawNote(shape, windowNote)

    val layout = layoutFrom(
        shape = shape,
        direction = direction,
        placement = placement,
        treatment = treatment,
        picture = windowOf(pictureArea(axis, taken), PictureMask.NONE, tone),
        panels = emptyList(),
        plot = plotOf(shape, axis, taken, treatment, 0),
        seam = null,
        riders = emptyList(),
        notes = notes
    )

    return if (shape == AspectClass.STRIP) layout.copy(text = layout.text.copy(align = TextAlign.CENTER)) else layout
}
