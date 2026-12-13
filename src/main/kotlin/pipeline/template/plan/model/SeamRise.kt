package io.github.clacy44.creative.pipeline.template.plan.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The end of the seam where the cut reaches furthest into the photograph: the start or the end. */
@Serializable
enum class SeamRise {
    @SerialName("start") START,
    @SerialName("end") END
}
