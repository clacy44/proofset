package io.github.clacy44.creative.pipeline.template.plan.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class ButtonShape {
    @SerialName("pill") PILL,
    @SerialName("rounded") ROUNDED,
    @SerialName("square") SQUARE,
    @SerialName("circle") CIRCLE,
}

@Serializable
enum class ButtonIcon {
    @SerialName("arrow") ARROW,
    @SerialName("chevron") CHEVRON,
    @SerialName("none") NONE,
}

/**
 * The button; a null [area] puts it at the end of the text column. A circle is as wide as it is high: the diameter is
 * what the label needs, within the area's shorter side, and it is centered in the area across the column. A [straddle]
 * button sits half on the picture and half on the ground: its area shares cells with the picture and does not lie
 * wholly inside it, and the color rules measure it on its ground side (PlanRules.kt). It is false, and not written,
 * for every button that does not.
 */
@Serializable
data class Button(
    val area: Area?,
    val color: FillRole,
    val shape: ButtonShape,
    val icon: ButtonIcon,
    val straddle: Boolean = false
)
