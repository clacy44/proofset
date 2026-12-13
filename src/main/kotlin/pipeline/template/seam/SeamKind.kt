package io.github.clacy44.creative.pipeline.template.seam

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The shape of a seam, the edge where the ground meets the photograph. */
@Serializable
enum class SeamKind {
    @SerialName("straight") STRAIGHT,
    @SerialName("diagonal") DIAGONAL,
    @SerialName("arc") ARC
}
