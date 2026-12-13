package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.layout.intersect
import io.github.clacy44.creative.pipeline.template.layout.seam.FrameCorner
import io.github.clacy44.creative.pipeline.template.layout.seam.dotParts
import io.github.clacy44.creative.pipeline.template.layout.seam.swathParts
import io.github.clacy44.creative.pipeline.template.plan.model.Rider
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.subject
import io.github.clacy44.creative.pipeline.template.plan.truth.DeviceClaim
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace

/** The step, in percent of the seam, at which the place of the dots is looked for. */
private const val SCAN_STEP = 5

/** One hundred percent. */
private const val FULL_SEAM = 100

/** The places along the seam, in percent, to look at: [at] first, then each step farther from it on either side, within the seam. */
private fun scanFrom(at: Int): List<Int> =
    (listOf(at) + (1..FULL_SEAM / SCAN_STEP).flatMap { listOf(at + it * SCAN_STEP, at - it * SCAN_STEP) }).filter { it in 0..FULL_SEAM }

/** The dots of [this] measure, placed at [at] percent of the seam, as boxes. */
private fun Measure.dotBoxes(at: Int): List<Box> =
    dotParts(rider.copy(at = at / FULL_SEAM.toDouble()), line, frame).map { frame.box(it.box) }

/** Whether the dots of [this] measure, at [at] percent of the seam, keep off the words and, on the photograph, off the product too. */
private fun Measure.keepsDots(at: Int): Boolean = dotBoxes(at).none { meets(it) || (rider.side == RiderPlace.PHOTO && coversProduct(it)) }

/** The place along the seam nearest [at], in percent, where the dots keep clear at every one of [sizes], or null when there is none. */
private fun placeOfDots(sizes: List<Measure>, at: Int): Int? = scanFrom(at).firstOrNull { place -> sizes.all { it.keepsDots(place) } }

/**
 * The strokes of the swath of [this] measure, as boxes: the one on the ground's side where the swath lies across the seam
 * (the other lies on the photograph, where the words are not), the one alone where it lies on the photograph.
 */
private fun Measure.strokes(): List<Box> {
    val parts = swathParts(rider, line, frame)
    val kept = if (rider.side == RiderPlace.PHOTO) parts else parts.drop(1)

    return kept.filterNotNull().map { frame.box(it.box) }
}

/**
 * Whether the swath of [this] measure keeps off the words. A stroke on the photograph's side lies partly across the seam
 * (it crosses the edge, RiderSwath.kt), so only the part of it on the photograph is measured against the words, and a
 * stroke with no part there lies on the ground and meets them; it must keep off the product's box too.
 */
private fun Measure.keepsSwath(): Boolean {
    if (rider.side != RiderPlace.PHOTO)
        return strokes().none { meets(it) }

    return strokes().none { stroke ->
        val onPhotograph = intersect(stroke, window)

        onPhotograph == null || meets(onPhotograph, 0.0) || coversProduct(stroke)
    }
}

/** [rider] moved to the photograph's side, where a mark takes the role of the [ground] (a light mark over the picture, as the echo is). */
private fun Rider.onPhotograph(ground: Role): Rider = copy(side = RiderSide.PHOTO, color = ground)

/**
 * The dots of [rider] on the side the direction wrote, at the place along the seam nearest the direction's [Rider.at] where
 * no dot meets the words, the legal line, the button, the badge or the logo at any built-in size of [shape] (the story among
 * them in the tall class), and, on the photograph, the product's box. Null where that side has no such place. A note says what
 * moved. The geometry is the builder's own (RiderDots.kt) on the plan's cells.
 */
private fun writtenDots(shape: AspectClass, layout: ShapeLayout, rider: Rider, notes: MutableList<LawNote>): Rider? {
    val written = placeOfDots(measures(shape, layout, rider), rider.at) ?: return null

    if (written != rider.at)
        notes += LawNote(
            shape,
            "The ${shape.subject} moves the dots to $written percent of the seam: at ${rider.at} they would meet the words.",
            DeviceClaim(RiderKind.DOTS, drawn = true)
        )

    return rider.copy(at = written)
}

/**
 * The dots of [rider] moved to the photograph's side, in the role of the [ground], at the place along the seam nearest
 * the direction's [Rider.at] where they keep off the words and the product's box at every size; null where [rider] was written
 * on that side already (it was tried first) or where there is no such place. A note says what moved.
 */
private fun photographDots(shape: AspectClass, layout: ShapeLayout, rider: Rider, ground: Role, notes: MutableList<LawNote>): Rider? {
    if (rider.side == RiderSide.PHOTO)
        return null

    val moved = rider.onPhotograph(ground)
    val place = placeOfDots(measures(shape, layout, moved), rider.at) ?: return null

    notes += LawNote(shape, "The ${shape.subject} moves the dots to the photograph's side, at $place percent of the seam: no corner of the frame keeps them clear.", DeviceClaim(RiderKind.DOTS, drawn = true))

    return moved.copy(at = place)
}

/** The places along the seam, in percent, at which a swath on the photograph's side is tried: [at], then the other end of the seam. */
private fun swathPlaces(at: Int): List<Int> = listOf(at, if (at >= FULL_SEAM / 2) 0 else FULL_SEAM)

/** The place, in percent, of the stroke of [alone], a swath on the photograph's side, clear at every size of [shape], or null. */
private fun placeOfStroke(shape: AspectClass, layout: ShapeLayout, alone: Rider): Int? =
    swathPlaces(alone.at).firstOrNull { at -> measures(shape, layout, alone.copy(at = at)).all { it.keepsSwath() } }

/**
 * [rider], a swath, on the side the direction wrote: as written when its stroke on the ground's side keeps clear of the words,
 * the button, the logo and the badge at every built-in size (the story among them in the tall class), or, written on the
 * photograph, its stroke there alone at the end of the seam where it keeps clear of the words and of the product. Null where it
 * does not.
 */
private fun writtenSwath(shape: AspectClass, layout: ShapeLayout, rider: Rider): Rider? {
    if (rider.side != RiderSide.PHOTO)
        return rider.takeIf { measures(shape, layout, it).all { measure -> measure.keepsSwath() } }

    return placeOfStroke(shape, layout, rider)?.let { rider.copy(at = it) }
}

/**
 * [rider], a swath, as its stroke on the photograph's side alone, in the role of the [ground], at the end of the seam where that
 * stroke keeps clear of the words and of the product at every size; null where [rider] was written on that side already or
 * there is no such place. A note says what moved.
 */
private fun photographSwath(shape: AspectClass, layout: ShapeLayout, rider: Rider, ground: Role, notes: MutableList<LawNote>): Rider? {
    if (rider.side == RiderSide.PHOTO)
        return null

    val alone = rider.onPhotograph(ground)
    val place = placeOfStroke(shape, layout, alone) ?: return null

    notes += LawNote(shape, "The ${shape.subject} draws only the swath's stroke on the photograph: no corner of the frame keeps the swath clear.", DeviceClaim(RiderKind.SWATH, drawn = true))

    return alone.copy(at = place)
}

/**
 * Whether a mark on the photograph in the role of the [ground] is in a color the photograph already has: a tinted photograph
 * is drawn in the ground's color, so such a mark is lost on it, as good as left out.
 */
private fun lostOnPhotograph(layout: ShapeLayout): Boolean = layout.picture?.tone == PictureTone.TINTED

/**
 * [rider] as it may be drawn in [shape] on [layout] (its photograph and seam, no rider yet) or, at the corners of the frame,
 * on [turned] (the same layout as it is drawn, turned by the placement): moved, or null when the laws leave it out. The order
 * of a swath or of dots is the side the direction wrote where it is clear (when [onSeam]), then the corners (CornerClear.kt),
 * then the photograph's side, in the role of the [ground] (not on a tinted photograph, which is in that color already), then
 * left out. [taken] are the corners the riders before this one of its kind draw at.
 */
internal fun clearedRider(
    shape: AspectClass,
    layout: ShapeLayout,
    turned: ShapeLayout,
    rider: Rider,
    ground: Role,
    taken: List<FrameCorner>,
    notes: MutableList<LawNote>,
    onSeam: Boolean = true
): Rider? {
    if (rider.kind !in paintKinds)
        return rider

    val alongSeam = onSeam && rider.side != RiderSide.CORNER
    val dots = rider.kind == RiderKind.DOTS

    val written = when {
        !alongSeam -> null
        dots -> writtenDots(shape, layout, rider, notes)
        else -> writtenSwath(shape, layout, rider)
    }

    if (written != null)
        return written

    val corner = clearedCorner(shape, turned, rider, ground, taken, alongSeam, notes, leaveOut = false)

    if (corner != null)
        return corner

    val photograph = when {
        !alongSeam || lostOnPhotograph(layout) -> null
        dots -> photographDots(shape, layout, rider, ground, notes)
        else -> photographSwath(shape, layout, rider, ground, notes)
    }

    return photograph ?: leftOut(shape, rider, alongSeam, notes)
}
