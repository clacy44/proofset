package io.github.clacy44.creative.pipeline.template.plan.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Which way an arc seam bulges: in toward the photograph's part, or out. */
@Serializable
enum class SeamBulge {
    @SerialName("in") IN,
    @SerialName("out") OUT
}
