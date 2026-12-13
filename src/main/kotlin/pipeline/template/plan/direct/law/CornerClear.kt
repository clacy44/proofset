package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.layout.PRODUCT_EDGE_BAND
import io.github.clacy44.creative.pipeline.template.layout.overlaps
import io.github.clacy44.creative.pipeline.template.layout.seam.CORNER_MINIMUM
import io.github.clacy44.creative.pipeline.template.layout.seam.CORNER_NOMINAL
import io.github.clacy44.creative.pipeline.template.layout.seam.CornerPart
import io.github.clacy44.creative.pipeline.template.layout.seam.FrameCorner
import io.github.clacy44.creative.pipeline.template.layout.seam.cornerAt
import io.github.clacy44.creative.pipeline.template.layout.seam.cornerFitted
import io.github.clacy44.creative.pipeline.template.layout.seam.dotsFan
import io.github.clacy44.creative.pipeline.template.layout.seam.swathStrokes
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.MAX_RIDERS
import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord
import io.github.clacy44.creative.pipeline.template.plan.model.Rider
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.subject
import io.github.clacy44.creative.pipeline.template.plan.truth.DeviceClaim
import kotlin.math.ceil
import kotlin.math.max

/** The steps, in percent of its full size, by which a corner mark is made smaller until it keeps clear. */
private const val LENGTH_STEP = 10

/** One hundred percent. */
private const val FULL = 100.0

/** The length, in percent, at which a corner mark is the least it is drawn at ([CORNER_MINIMUM] over [CORNER_NOMINAL]). */
private val leastLength: Int = ceil(CORNER_MINIMUM / CORNER_NOMINAL * FULL).toInt()

/** The sizes, in percent, a corner mark is tried at: [written] (at least the least), then each step smaller, down to the least. */
private fun lengthsFrom(written: Int): List<Int> {
    val steps = (max(written, leastLength) downTo leastLength step LENGTH_STEP).toList()

    return if (steps.last() == leastLength) steps else steps + leastLength
}

/**
 * The parts of [rider] at [corner], at [length] percent of its full size, at [frame]: the strokes of a swath, whose first
 * is at [corner], or the fan of dots.
 */
private fun partsOf(rider: Rider, corner: FrameCorner, length: Int, frame: Frame): List<CornerPart> =
    if (rider.kind == RiderKind.SWATH) swathStrokes(corner, length / FULL, frame) else dotsFan(corner, length / FULL, frame)

/**
 * Whether the outline of [this] part keeps off every box [measure] says to keep clear of, and its box off the product's box by
 * the band the builder takes a part out of the product's way by (dropMarksOnProduct: a box, not an outline).
 */
private fun CornerPart.keepsClear(measure: CornerMeasure): Boolean {
    val margin = KEEP_OFF * measure.frame.u
    val product = measure.product

    return measure.clear.none { meets(it, margin) } && (product == null || !box.overlaps(product, PRODUCT_EDGE_BAND * measure.frame.width))
}

/** The corners of [parts] whose every part keeps clear at [this] measure. */
private fun CornerMeasure.clearCorners(parts: List<CornerPart>): List<FrameCorner> =
    parts.groupBy { it.corner }.filter { (_, own) -> own.all { it.keepsClear(this) } }.keys.toList()

/**
 * The corners [rider] is tried at, the one its place names first: a swath its two diagonals, dots that corner, its
 * opposite and the others.
 */
private fun positions(rider: Rider): List<FrameCorner> {
    val chosen = cornerAt(rider.at / FULL)

    if (rider.kind == RiderKind.SWATH)
        return listOf(chosen, chosen.otherDiagonal)

    return listOf(chosen, chosen.opposite) + (FrameCorner.entries - setOf(chosen, chosen.opposite))
}

/** Where a corner mark lies: its first [corner], at [length] percent of its full size, drawing at [drawn] corners. */
private class Placed(
    val corner: FrameCorner,
    val length: Int,
    val drawn: List<FrameCorner>
)

/**
 * The first corner, at the largest size, where [rider] keeps clear at every one of [measures] (the built-in sizes of its
 * class): its own corners first, each size down to the least before the next corners. A swath is clear where at least one of
 * its strokes is, at each size, off the corners [taken]; dots where the fan is. Null when there is none.
 */
private fun placeAtCorners(measures: List<CornerMeasure>, rider: Rider, taken: List<FrameCorner>): Placed? {
    for (corner in positions(rider))
        for (length in lengthsFrom(rider.length)) {
            val drawn = measures.map { measure ->
                measure.clearCorners(partsOf(rider, corner, length, measure.frame)).filter { it !in taken }
            }

            if (drawn.isNotEmpty() && drawn.all { it.isNotEmpty() })
                return Placed(corner, length, drawn.flatten().distinct())
        }

    return null
}

/** The corners the corner mark [rider] of [shape] draws at, on [turned]: those where a part keeps clear at some size. */
private fun drawnCorners(shape: AspectClass, turned: ShapeLayout, rider: Rider): List<FrameCorner> {
    val corner = cornerAt(rider.at / FULL)
    // The builder fits the marks of the roomy classes size by size, so what is measured is the least it draws; the wide banner and the strip are measured at their own length.
    val length = if (cornerFitted(shape)) leastLength else rider.length

    return cornerMeasures(shape, turned).flatMap { it.clearCorners(partsOf(rider, corner, length, it.frame)) }.distinct()
}

/** The corners that the riders [written] before [rider], of its kind and on the corner side, draw at in [shape] on [turned]. */
internal fun cornersTaken(shape: AspectClass, turned: ShapeLayout, written: List<Rider>, rider: Rider): List<FrameCorner> =
    written.filter { it.side == RiderSide.CORNER && it.kind == rider.kind }.flatMap { drawnCorners(shape, turned, it) }

/**
 * The role a corner mark takes: its own, unless that is the [ground] it lies on, when it is the accent, or the secondary
 * where the ground is the accent.
 */
private fun colorOf(rider: Rider, ground: Role): Role = when {
    rider.color != ground -> rider.color
    ground == Role.ACCENT -> Role.SECONDARY
    else -> Role.ACCENT
}

/**
 * Null, with a note that [shape] leaves [rider] out: no place along the seam (when [alongSeam]) and no corner of the frame
 * keeps it clear.
 */
internal fun leftOut(shape: AspectClass, rider: Rider, alongSeam: Boolean, notes: MutableList<LawNote>): Rider? {
    val dots = rider.kind == RiderKind.DOTS
    val where = if (alongSeam) "no place along the seam and no corner of the frame" else "no corner of the frame"
    val keeps = if (dots) "them" else "it"

    notes += LawNote(
        shape,
        "The ${shape.subject} leaves out the ${rider.kind.directionWord()}: $where keeps $keeps off the words, the button, the logo, the badge and the product.",
        DeviceClaim(rider.kind, drawn = false)
    )

    return null
}

/**
 * [rider], a swath or dots, as a corner mark in [shape] on [turned] (the layout as it is drawn): the corner it names where it
 * keeps clear of the words, the button, the logo, the badge and the product at every built-in size (CornerMeasure), at the size
 * it asks for or smaller, down to the least; else the other corner or diagonal; else null, left out with a note. A corner mark
 * takes its own role, except that one whose role is the [ground] it lies on takes the accent, or the secondary where the ground
 * is the accent. [taken] are the corners an earlier rider of its kind draws at, and [alongSeam] says that the seam's side was
 * tried first. A note says what moved, what shrank and, when [leaveOut], what was left out (the caller that tries the photograph's
 * side next leaves it out itself).
 */
internal fun clearedCorner(
    shape: AspectClass,
    turned: ShapeLayout,
    rider: Rider,
    ground: Role,
    taken: List<FrameCorner>,
    alongSeam: Boolean,
    notes: MutableList<LawNote>,
    leaveOut: Boolean = true
): Rider? {
    val word = shape.subject
    val kind = rider.kind.directionWord()
    val dots = rider.kind == RiderKind.DOTS
    val placed = placeAtCorners(cornerMeasures(shape, turned), rider, taken)

    if (placed == null)
        return if (leaveOut) leftOut(shape, rider, alongSeam, notes) else null

    val chosen = cornerAt(rider.at / FULL)
    // The roomy classes keep the direction's own length: the builder sizes each mark at each size. The wide banner and the strip keep the shrunk one.
    val fitted = cornerFitted(shape)
    val smaller = !fitted && placed.length < max(rider.length, leastLength)
    val partial = !dots && placed.drawn.size < 2

    if (alongSeam || placed.corner != chosen || smaller || partial) {
        val corners = placed.drawn.joinToString(" and ") { it.words } + if (placed.drawn.size == 1) " corner" else " corners"
        val seamReason = "no place along the seam keeps ${if (dots) "them" else "it"} clear of what the words, the logo, the badge and the product take"
        val cornerReason = "the corner it asks for would meet the words, the button, the logo, the badge or the product"
        val reason = if (alongSeam) seamReason else cornerReason
        val size = if (smaller) " It is drawn at ${placed.length} percent of its full size so that it keeps clear." else ""
        val stroke = if (partial) " Only this stroke is drawn: the other would meet something at some size or lie where another swath does." else ""

        notes += LawNote(
            shape,
            "The $word draws the $kind at the $corners: $reason.$size$stroke",
            DeviceClaim(rider.kind, drawn = true, corners = placed.drawn, onlyThisStroke = partial)
        )
    }

    val color = colorOf(rider, ground)

    if (color != rider.color)
        notes += LawNote(shape, "The $word draws the $kind in the ${color.name.lowercase()}: its own color is the ground's, and a mark in the color it lies on is lost.", DeviceClaim(rider.kind, drawn = true))

    return rider.copy(
        side = RiderSide.CORNER,
        at = if (placed.corner == chosen) rider.at else placed.corner.centerPercent,
        length = if (fitted) rider.length else placed.length,
        color = color
    )
}

/**
 * The corner marks a full or an inset arrangement of [shape] keeps on [layout]: the direction's swaths and dots ([named]),
 * written by [riderOf] on the corner side, since such an arrangement has no seam; each cleared as [clearedCorner] clears it.
 * A wide banner or a strip carries at most one rider; [notes] says which was left out and why.
 */
internal fun cornerRidersOf(
    shape: AspectClass,
    named: List<RiderDirection>,
    ground: Role,
    layout: ShapeLayout,
    notes: MutableList<LawNote>
): List<Rider> {
    val limit = if (shape == AspectClass.WIDE || shape == AspectClass.STRIP) 1 else MAX_RIDERS
    val written = mutableListOf<Rider>()

    for (direction in named.filter { it.kind in paintKinds }) {
        val rider = riderOf(direction, ground).copy(side = RiderSide.CORNER)

        paintColorNote(shape, direction, rider)?.let { notes += it }

        if (written.size == limit)
            notes += LawNote(
                shape,
                "The ${shape.subject} leaves out the ${direction.kind.directionWord()} rider: it carries one rider.",
                DeviceClaim(direction.kind, drawn = false)
            )
        else
            clearedCorner(shape, layout, rider, ground, cornersTaken(shape, layout, written, rider), false, notes)?.let { written += it }
    }

    return written
}

/** [this] layout with the corner marks of [direction] ([cornerRidersOf]): the riders of a full or an inset arrangement. */
internal fun ShapeLayout.withCornerRiders(shape: AspectClass, direction: ArtDirection, notes: MutableList<LawNote>): ShapeLayout =
    copy(riders = cornerRidersOf(shape, direction.riders, direction.ground, this, notes))
