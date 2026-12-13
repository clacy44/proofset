package io.github.clacy44.creative.pipeline.template.plan.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** How thick a rider is: thin, regular or wide. */
@Serializable
enum class RiderWeight {
    @SerialName("thin") THIN,
    @SerialName("regular") REGULAR,
    @SerialName("wide") WIDE
}
