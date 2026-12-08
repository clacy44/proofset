package io.github.clacy44.creative.pipeline.template.plan.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class TextAlign {
    @SerialName("left") LEFT,
    @SerialName("center") CENTER,
    @SerialName("right") RIGHT,
}

@Serializable
enum class TextValign {
    @SerialName("top") TOP,
    @SerialName("middle") MIDDLE,
    @SerialName("bottom") BOTTOM,
}

@Serializable
enum class HeadlineSize {
    @SerialName("small") SMALL,
    @SerialName("regular") REGULAR,
    @SerialName("large") LARGE,
}

@Serializable
enum class EyebrowCase {
    @SerialName("upper") UPPER,
    @SerialName("asWritten") AS_WRITTEN,
}

/** The column that holds the eyebrow, headline, subheadline and, when the button has no area of its own, the button. */
@Serializable
data class TextBlock(
    val area: Area,
    val align: TextAlign,
    val valign: TextValign,
    val size: HeadlineSize,
    val eyebrow: EyebrowCase
)

/** The colors a button or a badge may be filled with. */
@Serializable
enum class FillRole {
    @SerialName("primary") PRIMARY,
    @SerialName("accent") ACCENT,
}

@Serializable
data class LegalBlock(val area: Area)
