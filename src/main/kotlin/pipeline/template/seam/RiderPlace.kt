package io.github.clacy44.creative.pipeline.template.seam

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The side of the seam a rider lies on: the photograph's, the ground's, across the seam, or none: at the corners of the
 * artboard, where it bleeds off the artboard's edges and needs no seam.
 */
@Serializable
enum class RiderPlace {
    @SerialName("photo") PHOTO,
    @SerialName("ground") GROUND,
    @SerialName("across") ACROSS,
    @SerialName("corner") CORNER
}
