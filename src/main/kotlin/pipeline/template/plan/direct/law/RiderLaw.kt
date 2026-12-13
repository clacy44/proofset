package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.layout.seam.RIDER_MIN_SPAN_PX
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ECHO_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.direct.model.GHOST_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.riderReadsOn
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.sideOf
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.splitSkeletonOf
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.Rider
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.RiderWeight
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.kindsNeedingSeam
import io.github.clacy44.creative.pipeline.template.plan.rules.subject
import io.github.clacy44.creative.pipeline.template.plan.truth.DeviceClaim
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** One hundred percent. */
private const val PERCENT = 100

/** The opacity, in percent, a rider that does not say one has: its kind's own. */
private fun defaultOpacity(kind: RiderKind): Int = when (kind) {
    RiderKind.GHOST -> GHOST_OPACITY
    RiderKind.ECHO -> ECHO_OPACITY
    else -> PERCENT
}

/**
 * The least opacity, in percent, of an echo the laws write: its rings, in the ground's pale color, must read over the
 * photograph at the size of a sheet; at 30 to 45 they were lost on a pale photograph.
 */
private const val ECHO_LEAST_OPACITY = 60

/** The most opacity, in percent, of an echo the laws write: the rings are an echo, not a second seam. */
private const val ECHO_MOST_OPACITY = 85

/**
 * The opacity, in percent, of a ghost the laws write: a ghost is a second, lighter tone of its band's color, drawn at this
 * opacity over what it lies on, beside the solid band; the device floor (DeviceContrast.kt) may have raised it, and it is then written at that.
 */
private const val GHOST_TONE_OPACITY = 60

/** The length, in percent of the seam, of a ghost the laws write: 60 to 70 of the band's. */
private const val GHOST_LENGTH = 65

/** The place, in percent, of a ghost whose direction says the middle of the seam: set toward one end, a little farther along than the band's. */
private const val GHOST_TOWARD_END = 62

/** The nearest and the farthest places, in percent, a ghost of [GHOST_LENGTH] may be centered at so that it keeps within the seam. */
private val ghostPlaces = 33..67

/** The places, in percent, that are the middle of the seam as far as a ghost goes: there it is set toward one end ([GHOST_TOWARD_END]). */
private val middlePlaces = 41..59

/** The share of the short side of a wide banner or a strip that a rider along the seam must span: the whole seam, which is short there. */
private const val BANNER_SPAN_SHARE = 0.8

/** The place, in percent, of a rider that spans the whole seam. */
private const val CENTERED = 50

/** The most riders a wide banner carries; a strip carries one. */
private const val WIDE_RIDERS = 2

/**
 * [rider] as the laws draw it on a seam that is [straight] or not: a band or a ghost written for the ground's side lies on the
 * photograph's side of a straight seam, flush with it, since the ground is where the words stand (on a diagonal or an arc seam it
 * stays, over the wedge, and the builder clips it at the picture window's edge); [notes] says so.
 */
private fun onPhotoOfStraight(shape: AspectClass, rider: Rider, straight: Boolean, notes: MutableList<LawNote>): Rider {
    if (!straight || rider.side != RiderSide.GROUND || (rider.kind != RiderKind.BAND && rider.kind != RiderKind.GHOST))
        return rider

    notes += LawNote(
        shape,
        "The ${shape.subject} draws the ${rider.kind.directionWord()} rider on the photograph's side: on a straight seam it lies flush with the seam, where the words do not stand.",
        DeviceClaim(rider.kind, drawn = true)
    )

    return rider.copy(side = RiderSide.PHOTO)
}

/** The kinds of rider that are marks of paint: a mark in the surface color is lost on a pale ground, so the laws write another color. */
internal val paintKinds = setOf(RiderKind.SWATH, RiderKind.DOTS)

/**
 * The rider the plan writes for [direction]: the side, and the opacity, filled in with the kind's own. An echo is written
 * as reference 4 draws it: on the photograph's side, in the role of the [ground] (the rings of the ground repeat into the
 * picture), at an opacity of [ECHO_LEAST_OPACITY] to [ECHO_MOST_OPACITY]. A swath or dots in the surface color are written
 * in the accent, bold.
 */
internal fun riderOf(direction: RiderDirection, ground: Role): Rider {
    val written = Rider(
        kind = direction.kind,
        side = sideOf(direction),
        color = direction.color,
        weight = direction.weight,
        at = direction.at,
        length = direction.length,
        opacity = direction.opacity ?: defaultOpacity(direction.kind)
    )

    return when {
        written.kind == RiderKind.GHOST -> written.copy(opacity = max(GHOST_TONE_OPACITY, direction.opacity ?: 0), length = GHOST_LENGTH, at = ghostAt(written.at))
        written.kind == RiderKind.ECHO ->
            written.copy(side = RiderSide.PHOTO, color = ground, opacity = written.opacity.coerceIn(ECHO_LEAST_OPACITY, ECHO_MOST_OPACITY))
        written.kind in paintKinds && written.color == Role.SURFACE -> written.copy(color = Role.ACCENT, weight = RiderWeight.WIDE)
        else -> written
    }
}

/** The place, in percent, a ghost written at [at] is drawn at: toward one end, within the seam. */
private fun ghostAt(at: Int): Int = if (at in middlePlaces) GHOST_TOWARD_END else at.coerceIn(ghostPlaces)

/** The length of the seam, in pixels, in the smallest built-in size of [shape]: the window's height in a wide banner or a strip. */
private fun smallestSeamPx(shape: AspectClass): Int = builtInFormats().filter { aspectClassOf(it) == shape }.minOf { it.height }

/** The stretch of the seam, in pixels, that [rider] spans in the smallest size of [shape], kept within the seam. */
private fun spanPx(shape: AspectClass, rider: Rider): Double {
    val from = max(0.0, rider.at / PERCENT.toDouble() - rider.length / (2.0 * PERCENT))
    val to = min(1.0, rider.at / PERCENT.toDouble() + rider.length / (2.0 * PERCENT))

    return (to - from) * smallestSeamPx(shape)
}

/** The note for a swath or dots that the laws write in the accent, bold, where [direction] wrote the surface color; null for any other. */
internal fun paintColorNote(shape: AspectClass, direction: RiderDirection, rider: Rider): LawNote? =
    if (rider.color != direction.color && rider.kind in paintKinds)
        LawNote(shape, "The ${shape.subject} writes the ${rider.kind.directionWord()} in the accent, bold: one in the surface color is lost on the ground.")
    else
        null

/**
 * The riders [shape] carries, written by [riderOf] and cleared of the words (RiderClear.kt) on [layout], the shape with
 * its photograph and seam and no rider yet, and on [turned], the same layout turned as the placement turns it (the corner
 * marks lie at the artboard's corners, which the placement mirrors with the words): dots and paint that have no clear place
 * on the ground's side move to the photograph's side, in the role of the [ground], or to the corners of the frame (CornerClear.kt),
 * or are left out. An outline is written across the seam by [outlineRider]. The roomy classes carry the direction's riders as they are, except an echo, which is drawn only where it reads as rings, on an
 * arc seam: on any other seam it is left out and [notes] says so. A wide banner carries at most two riders and a strip one: those the
 * direction names first that the words leave room for. A band or an echo there is written at the whole length of the seam, which
 * is short, and must span [BANNER_SPAN_SHARE] of the short side (a ghost is written at [GHOST_LENGTH] percent of it, toward one end); a swath or dots that span less than [RIDER_MIN_SPAN_PX] pixels in the smallest
 * size of the class try the corners. Each other rider is left out and [notes] says which and why.
 */
internal fun ridersOf(
    shape: AspectClass,
    named: List<RiderDirection>,
    ground: Role,
    layout: ShapeLayout,
    turned: ShapeLayout,
    notes: MutableList<LawNote>
): List<Rider> {
    val skeleton = splitSkeletonOf(layout.seam?.shape)
    val kept = named.filter { riderReadsOn(it.kind, skeleton) }

    if (kept.size < named.size)
        notes += LawNote(
            shape,
            "The ${shape.subject} leaves out the echo: its rings read only on an arc seam.",
            DeviceClaim(RiderKind.ECHO, drawn = false)
        )

    val straight = layout.seam?.shape == SeamShape.STRAIGHT
    val tone = layout.picture?.tone ?: PictureTone.NONE
    val riders = kept
        .map { if (it.kind == RiderKind.OUTLINE) outlineRider(it, ground, tone) else riderOf(it, ground) }
        .map { onPhotoOfStraight(shape, it, straight, notes) }

    for ((direction, rider) in kept.zip(riders))
        paintColorNote(shape, direction, rider)?.let { notes += it }

    if (shape != AspectClass.WIDE && shape != AspectClass.STRIP) {
        val written = mutableListOf<Rider>()

        for (rider in riders)
            clearedRider(shape, layout, turned, rider, ground, cornersTaken(shape, turned, written, rider), notes)?.let { written += it }

        return written
    }

    val limit = if (shape == AspectClass.WIDE) WIDE_RIDERS else 1
    val chosen = mutableListOf<Rider>()

    for (written in riders) {
        val ghost = written.kind == RiderKind.GHOST
        val alongSeam = written.kind in kindsNeedingSeam && !ghost
        val rider = if (alongSeam) written.copy(at = CENTERED, length = PERCENT) else written
        val kind = rider.kind.directionWord()
        val span = spanPx(shape, rider)
        val onSeam = span >= if (alongSeam) BANNER_SPAN_SHARE * smallestSeamPx(shape) else RIDER_MIN_SPAN_PX

        if (!onSeam && rider.kind !in paintKinds) {
            notes += LawNote(shape, "The ${shape.subject} leaves out the $kind rider: it would span only ${span.roundToInt()} pixels of the seam at the smallest size.", DeviceClaim(rider.kind, drawn = false))
            continue
        }

        if (chosen.size == limit) {
            notes += LawNote(
                shape,
                "The ${shape.subject} leaves out the $kind rider: it carries ${if (limit == 1) "one rider" else "two riders"}.",
                DeviceClaim(rider.kind, drawn = false)
            )
            continue
        }

        clearedRider(shape, layout, turned, rider, ground, emptyList(), notes, onSeam)?.let { chosen += it }
    }

    return chosen
}
