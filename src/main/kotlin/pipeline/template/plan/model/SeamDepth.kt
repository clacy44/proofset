package io.github.clacy44.creative.pipeline.template.plan.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** How deep an arc seam curves: shallow, regular or deep. */
@Serializable
enum class SeamDepth {
    @SerialName("shallow") SHALLOW,
    @SerialName("regular") REGULAR,
    @SerialName("deep") DEEP
}
