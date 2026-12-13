package io.github.clacy44.creative.pipeline.template.seam

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** An end of a seam's inner edge: where along the edge the cut of a diagonal seam reaches furthest into the photograph. */
@Serializable
enum class SeamEnd {
    @SerialName("start") START,
    @SerialName("end") END
}
