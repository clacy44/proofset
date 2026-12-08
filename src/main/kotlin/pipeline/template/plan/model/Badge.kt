package io.github.clacy44.creative.pipeline.template.plan.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class BadgeStyle {
    @SerialName("circle") CIRCLE,
    @SerialName("burst") BURST,
    @SerialName("pill") PILL,
    @SerialName("ribbon") RIBBON,
}

/** A promotional badge; [tilt] is in degrees. */
@Serializable
data class Badge(
    val area: Area,
    val shape: BadgeStyle,
    val color: FillRole,
    val tilt: Int
)
