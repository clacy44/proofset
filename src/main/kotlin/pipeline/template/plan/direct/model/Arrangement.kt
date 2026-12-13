package io.github.clacy44.creative.pipeline.template.plan.direct.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * How the photograph and the ground share the artboard. split gives each a part and an edge between them; full lets the
 * photograph fill the artboard with the words on it; inset sets the photograph in a window, with a mask, on the ground.
 */
@Serializable
enum class Arrangement {
    @SerialName("split") SPLIT,
    @SerialName("full") FULL,
    @SerialName("inset") INSET
}
