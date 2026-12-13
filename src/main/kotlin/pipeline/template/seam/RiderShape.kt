package io.github.clacy44.creative.pipeline.template.seam

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What a rider on a seam is drawn as. */
@Serializable
enum class RiderShape {
    @SerialName("band") BAND,
    @SerialName("ghost") GHOST,
    @SerialName("outline") OUTLINE,
    @SerialName("echo") ECHO,
    @SerialName("swath") SWATH,
    @SerialName("dots") DOTS
}
