package io.github.clacy44.creative.pipeline.template.plan.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The shape of the edge where the ground meets the photograph: straight, slanted (diagonal) or curved (arc). It is the
 * word an art direction writes for its seam (SeamDirection.kt), and the plan's own seam reads the same words.
 */
@Serializable
enum class SeamShape {
    @SerialName("straight") STRAIGHT,
    @SerialName("diagonal") DIAGONAL,
    @SerialName("arc") ARC
}
