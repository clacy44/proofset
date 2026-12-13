package io.github.clacy44.creative.pipeline.template.seam

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Which way an arc seam bulges: into the photograph (the ground bulges in) or out of it (the photograph bulges into the ground). */
@Serializable
enum class SeamBulgeKind {
    @SerialName("in") IN,
    @SerialName("out") OUT
}
