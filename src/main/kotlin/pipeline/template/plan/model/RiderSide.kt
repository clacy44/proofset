package io.github.clacy44.creative.pipeline.template.plan.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Which side of the seam a rider lies on: the photograph's, the ground's, or across the seam; or, for a swath and dots, the
 * corners of the artboard, which need no seam.
 */
@Serializable
enum class RiderSide {
    @SerialName("photo") PHOTO,
    @SerialName("ground") GROUND,
    @SerialName("across") ACROSS,
    @SerialName("corner") CORNER
}
