package io.github.clacy44.creative.pipeline.template.plan.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class LogoCorner {
    @SerialName("topLeft") TOP_LEFT,
    @SerialName("top") TOP,
    @SerialName("topRight") TOP_RIGHT,
    @SerialName("bottomLeft") BOTTOM_LEFT,
    @SerialName("bottom") BOTTOM,
    @SerialName("bottomRight") BOTTOM_RIGHT,
}

@Serializable
enum class LogoSize {
    @SerialName("small") SMALL,
    @SerialName("regular") REGULAR,
    @SerialName("large") LARGE,
}

/** Where the logo goes and how large; the engine moves it into the safe area. */
@Serializable
data class PlanLogo(
    val place: LogoCorner,
    val size: LogoSize
)
