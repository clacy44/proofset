package io.github.clacy44.creative.pipeline.template.plan.direct.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * How much a design carries beyond its photograph and words, as a constraint over the riders and the type contrast of
 * an art direction (StyleRules.kt). The studio stamps it on the direction from the request; the model never writes it.
 */
@Serializable
enum class Density {
    @SerialName("quiet") QUIET,
    @SerialName("balanced") BALANCED,
    @SerialName("rich") RICH
}
