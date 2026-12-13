package io.github.clacy44.creative.pipeline.template.plan.model

import kotlinx.serialization.Serializable

/**
 * One device that rides a shape's seam: its [kind] and the [side] of the seam it lies on (each kind takes only some
 * sides, SeamRules.kt), in the [color] of a [Role]. [at] is the place along the seam in percent, 0 to 100; [length] is
 * the part of the seam it covers in percent, 20 to 100; [opacity] is 20 to 100 percent. A rider has no cells: it is
 * drawn from the seam when the layout is built, so it stays on the seam wherever the picture's edge comes to lie.
 */
@Serializable
data class Rider(
    val kind: RiderKind,
    val side: RiderSide,
    val color: Role,
    val weight: RiderWeight = RiderWeight.REGULAR,
    val at: Int = 50,
    val length: Int = 100,
    val opacity: Int = 100
)
