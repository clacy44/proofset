package io.github.clacy44.creative.pipeline.template.plan.prompt.direction

import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ECHO_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.direct.model.GHOST_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.direct.model.MAX_RIDERS
import io.github.clacy44.creative.pipeline.template.plan.direct.model.MIN_RIDER_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.RiderWeight
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.kindsNeedingSeam
import io.github.clacy44.creative.pipeline.template.plan.rules.sidesOfKind

private val defaults = ArtDirection()

private val riderDefaults = RiderDirection(kind = RiderKind.BAND, color = Role.PRIMARY)

/** The most a place, a length or an opacity is, in percent. */
private const val PERCENT = 100

/** What each kind of rider is, as one sentence. */
private fun RiderKind.sentence(): String = when (this) {
    RiderKind.BAND -> "The ${inQuotes()} rider is a solid strip whose edge on the seam is the seam."
    RiderKind.GHOST -> "The ${inQuotes()} rider is the band repeated a little further from the seam, see-through."
    RiderKind.OUTLINE -> "The ${inQuotes()} rider is a thin line shape centered on the seam."
    RiderKind.ECHO -> "The ${inQuotes()} rider is three thin lines parallel to the seam, behind the words."
    RiderKind.SWATH -> "The ${inQuotes()} rider is two ragged brush strokes at opposite corners, crossing the edge of the photograph."
    RiderKind.DOTS -> "The ${inQuotes()} rider is the dot texture placed along the seam."
}

/** The sides a kind of rider may lie on, as one sentence that names the kind's own side. */
private fun RiderKind.sidesSentence(): String {
    val sides = sidesOfKind.getValue(this)

    return if (sides.size == 1)
        "The ${inQuotes()} rider lies on ${sides.first().inQuotes()}."
    else
        "The ${inQuotes()} rider lies on ${sides.quotedOr()}, and its own side is ${sides.first().inQuotes()}."
}

/**
 * What the corner side means, as one sentence: where each kind that may take it lies, how rider.at and rider.length read,
 * and that it needs no seam.
 */
private fun cornerSentence(): String =
    "The side ${RiderSide.CORNER.inQuotes()} lies at the corners of the frame: the ${RiderKind.SWATH.inQuotes()} rider takes two opposite corners and the ${RiderKind.DOTS.inQuotes()} rider one corner, bleeding off the frame's edges, so it needs no seam and works in any arrangement; rider.at then chooses the corner and rider.length its size."

/** The riders: the devices that ride the seam, and the ground the words sit on. */
internal fun StringBuilder.appendRiders() {
    val needSeam = kindsNeedingSeam.toList()
    val needNone = RiderKind.entries - kindsNeedingSeam

    appendLine("RIDERS")
    appendParagraph(
        "direction.riders is a list of at most ${MAX_RIDERS} riders, the devices that ride the seam; it is an empty list when left out.",
        "Each rider is an object with the keys kind, side, color, weight, at, length and opacity; only kind and color must be written."
    )
    appendParagraph("rider.kind is one of ${RiderKind.entries.quotedOr()}.", *RiderKind.entries.map { it.sentence() }.toTypedArray())
    appendParagraph(
        "rider.side is one of ${RiderSide.entries.quotedOr()}, or null for the kind's own side; it is null when left out.",
        *RiderKind.entries.map { it.sidesSentence() }.toTypedArray(),
        cornerSentence()
    )
    appendParagraph("The riders ${needSeam.quotedAnd()} need a seam, so they need a split; the riders ${needNone.quotedAnd()} do not.")
    appendParagraph("rider.color is a color role, one of ${Role.entries.quotedOr()}.")
    appendParagraph("rider.weight is one of ${RiderWeight.entries.quotedOr()}; it is ${riderDefaults.weight.inQuotes()} when left out.")
    appendParagraph("rider.at is a whole number from 0 to ${PERCENT}, the place along the seam in percent; it is ${riderDefaults.at} when left out.")
    appendParagraph("rider.length is a whole number from ${MIN_RIDER_LENGTH} to ${PERCENT}, the part of the seam's length that it covers in percent; it is ${riderDefaults.length} when left out.")
    appendParagraph(
        "rider.opacity is a whole number from ${MIN_OPACITY} to ${MAX_OPACITY} in percent, or null for the kind's own; it is null when left out.",
        "The kind's own opacity is ${GHOST_OPACITY} for a ghost, ${ECHO_OPACITY} for an echo and ${MAX_OPACITY} for the rest."
    )
    appendLine()
}

/** The ground: the color role the words sit on; the studio chooses the color of the words from it. */
internal fun StringBuilder.appendGround() {
    val grounds = Role.entries - Role.SECONDARY

    appendLine("GROUND")
    appendParagraph(
        "direction.ground is one of ${grounds.quotedOr()}; it is ${defaults.ground.inQuotes()} when left out.",
        "It is the color role that the words sit on; ${Role.SECONDARY.inQuotes()} is a line color and no ground for words.",
        "The studio chooses the color of the words from what they sit on, so any brand color works as a ground."
    )
    appendLine()
}
