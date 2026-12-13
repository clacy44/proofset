package io.github.clacy44.creative.pipeline.template.plan.direct.model

import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.RiderWeight
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import kotlinx.serialization.Serializable

/**
 * One device that rides the seam. [side] null is the kind's own side. [at] is the place along the seam in percent, 0 to
 * 100; [length] is the part of the seam it covers in percent, [MIN_RIDER_LENGTH] to 100; [opacity] is 20 to 100 percent,
 * and null is the kind's own ([GHOST_OPACITY] for a ghost, [ECHO_OPACITY] for an echo, 100 for the rest).
 */
@Serializable
data class RiderDirection(
    val kind: RiderKind,
    val side: RiderSide? = null,
    val color: Role,
    val weight: RiderWeight = RiderWeight.REGULAR,
    val at: Int = 50,
    val length: Int = 100,
    val opacity: Int? = null
)
