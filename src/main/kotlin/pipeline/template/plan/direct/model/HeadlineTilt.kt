package io.github.clacy44.creative.pipeline.template.plan.direct.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Whether the headline stands level or is set at an angle: the model writes one closed word and never a number. The studio
 * decides the angle, the sizes where the headline can take it and the sizes where it stays level.
 */
@Serializable
enum class HeadlineTilt {
    @SerialName("level") LEVEL,
    @SerialName("tilted") TILTED
}
