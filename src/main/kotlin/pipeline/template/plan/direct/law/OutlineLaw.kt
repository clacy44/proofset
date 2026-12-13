package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.Rider
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import kotlin.math.max

/** The least length, in percent of the seam, an outline is written at: a hairline frame shorter than that reads as a stray mark. */
internal const val OUTLINE_LEAST_LENGTH = 50

/** The places along the seam, in percent, an outline is centered on: within them it stays on the seam whatever its length. */
private val outlinePlaces = 25..75

/**
 * The outline the laws write for [direction]: the rider as [riderOf] writes it (across the seam), at least [OUTLINE_LEAST_LENGTH]
 * percent long, centered within the places of the seam, and in the color [outlineColor] gives.
 */
internal fun outlineRider(direction: RiderDirection, ground: Role, tone: PictureTone): Rider {
    val written = riderOf(direction, ground)

    return written.copy(
        length = max(written.length, OUTLINE_LEAST_LENGTH),
        at = written.at.coerceIn(outlinePlaces),
        color = outlineColor(written.color, ground, tone)
    )
}

/**
 * The color of an outline: the role the direction named, except when that role is the ground's and the photograph keeps its own
 * colors ([PictureTone.NONE]), which can be as pale or as dark as the ground (a pack shot is): the line would then vanish, so it is
 * written in the role that contrasts with the ground, the ink on a light ground and the surface on the ink.
 */
internal fun outlineColor(named: Role, ground: Role, tone: PictureTone): Role = when {
    named != ground || tone != PictureTone.NONE -> named
    ground == Role.INK -> Role.SURFACE
    else -> Role.INK
}
