package io.github.clacy44.creative.pipeline.template.seam

import io.github.clacy44.creative.pipeline.document.checkColor
import io.github.clacy44.creative.pipeline.template.lengthProblem

/** The most riders a seam carries. */
internal const val MAX_SEAM_RIDERS = 3

/** The most decoration shapes a layout holds, its seam's layers counted with the rest (Templates.kt). */
internal const val MAX_SEAM_SHAPES = 32

/** The most wedges a seam draws: one for each of the two facing inner edges a window may have. */
private const val MAX_WEDGES = 2

/** The most dots one dots rider draws. */
private const val MAX_DOTS = 16

/** The steepest lean, in degrees, a seam may name; the plan's rules allow far fewer. */
private const val MAX_LEAN = 60.0

/** The deepest arc, as its height over its chord; the plan's rules allow 0.06 to 0.18. */
private const val MAX_DEPTH = 0.3

/** The sides each kind of rider may take, the first being its own (the table of the plan's riders); only a swath and dots take the corner. */
private val allowedSides = mapOf(
    RiderShape.BAND to listOf(RiderPlace.PHOTO, RiderPlace.GROUND),
    RiderShape.GHOST to listOf(RiderPlace.PHOTO, RiderPlace.GROUND),
    RiderShape.OUTLINE to listOf(RiderPlace.ACROSS),
    RiderShape.ECHO to listOf(RiderPlace.GROUND, RiderPlace.PHOTO),
    RiderShape.SWATH to listOf(RiderPlace.ACROSS, RiderPlace.PHOTO, RiderPlace.CORNER),
    RiderShape.DOTS to listOf(RiderPlace.GROUND, RiderPlace.PHOTO, RiderPlace.CORNER)
)

/**
 * How many decoration shapes the layers of [seam] come to at most: a wedge is one for each of the two inner edges a
 * window may have (a straight seam has none), a band or a ghost one, an outline one, an echo three, a swath two and
 * dots up to [MAX_DOTS].
 */
internal fun seamShapeCount(seam: SeamSpec?): Int {
    if (seam == null)
        return 0

    val wedge = if (seam.shape == SeamKind.STRAIGHT) 0 else MAX_WEDGES

    return wedge + seam.riders.sumOf {
        when (it.kind) {
            RiderShape.BAND, RiderShape.GHOST, RiderShape.OUTLINE -> 1
            RiderShape.ECHO -> 3
            RiderShape.SWATH -> 2
            RiderShape.DOTS -> MAX_DOTS
        }
    }
}

/**
 * The problems of the seam of the layout at [where], as sentences: a number out of its range, a rider on a side its kind
 * does not take, a color or a length that is not one, more than [MAX_SEAM_RIDERS] riders, or more shapes than a layout
 * holds once the [shapeCount] of the layout's own shapes and the seam's layers are added. Empty for no seam.
 */
internal fun seamProblems(where: String, seam: SeamSpec?, shapeCount: Int): List<String> = buildList {
    if (seam == null)
        return@buildList

    val at = "$where seam"

    if (!seam.lean.isFinite() || seam.lean !in 0.0..MAX_LEAN)
        add("$at: lean must be 0 to $MAX_LEAN degrees")

    if (!seam.depth.isFinite() || seam.depth !in 0.0..MAX_DEPTH)
        add("$at: depth must be 0 to $MAX_DEPTH")

    checkColor("$at ground", seam.ground)

    if (seam.riders.size > MAX_SEAM_RIDERS)
        add("$at: at most $MAX_SEAM_RIDERS riders")

    if (shapeCount + seamShapeCount(seam) > MAX_SEAM_SHAPES)
        add("$at: its layers and the shapes make more than $MAX_SEAM_SHAPES")

    val slots = mutableSetOf<String>()
    seam.riders.forEachIndexed { i, rider ->
        val here = "$at rider ${i + 1}"

        if (!slotPattern.matches(rider.slot) || !slots.add(rider.slot))
            add("$here: the slot must be rider-1 to rider-3, each once")

        if (rider.side !in allowedSides.getValue(rider.kind))
            add("$here: a ${rider.kind.name.lowercase()} cannot take the ${rider.side.name.lowercase()} side")

        if (!rider.at.isFinite() || rider.at !in 0.0..1.0)
            add("$here: at must be 0 to 1")

        if (!rider.length.isFinite() || rider.length !in MIN_RIDER_LENGTH..1.0)
            add("$here: length must be $MIN_RIDER_LENGTH to 1")

        if (!rider.opacity.isFinite() || rider.opacity !in MIN_RIDER_OPACITY..1.0)
            add("$here: opacity must be $MIN_RIDER_OPACITY to 1")

        checkColor("$here color", rider.color)
        lengthProblem(rider.thickness)?.let { add("$here thickness: $it") }
    }
}

private val slotPattern = Regex("rider-[1-3]")

/** The least share of the seam a rider spans. */
private const val MIN_RIDER_LENGTH = 0.2

/** The least opacity of a rider. */
private const val MIN_RIDER_OPACITY = 0.2
