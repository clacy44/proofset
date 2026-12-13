package io.github.clacy44.creative.pipeline.template.plan.direct.model

import io.github.clacy44.creative.pipeline.template.plan.model.BadgeStyle
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonIcon
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Where the button goes: in the text column, in an area of its own, or as a circle centered on the seam. */
@Serializable
enum class ButtonPlace {
    @SerialName("column") COLUMN,
    @SerialName("own") OWN,
    @SerialName("seam") SEAM
}

/** The button: where it goes, its [shape] (a button on the seam is a circle), its [icon] and its fill [color]. */
@Serializable
data class ButtonDirection(
    val place: ButtonPlace = ButtonPlace.COLUMN,
    val shape: ButtonShape = ButtonShape.PILL,
    val icon: ButtonIcon = ButtonIcon.ARROW,
    val color: FillRole = FillRole.ACCENT
)

/** The logo: how large it is; the studio decides where it goes. */
@Serializable
data class LogoDirection(
    val size: LogoSize = LogoSize.REGULAR
)

/** A promotional badge: its [shape] and its fill [color]; the studio decides where it goes. */
@Serializable
data class BadgeDirection(
    val shape: BadgeStyle,
    val color: FillRole
)
