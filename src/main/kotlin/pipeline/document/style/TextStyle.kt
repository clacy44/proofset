package io.github.clacy44.creative.pipeline.document.style

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A family in the font registry ("Inter", "Oswald", "Playfair Display", "Outfit") or "brand:display" / "brand:text".
 */
@Serializable
data class FontRef(
    val family: String,
    val weight: Int = 400,
    val italic: Boolean = false
)

/**
 * One line of a text in another color: the first or the last of the lines with words that the text is set in
 * (DrawText.kt, accentLineIndex).
 */
@Serializable
data class TextAccent(
    val line: AccentLine,
    val color: ColorRef
)

@Serializable
enum class AccentLine {
    @SerialName("first") FIRST,
    @SerialName("last") LAST,
}

@Serializable
data class TextFit(
    val minSize: Double,
    val maxSize: Double,
    val maxLines: Int
)

@Serializable
enum class HAlign {
    @SerialName("left") LEFT,
    @SerialName("center") CENTER,
    @SerialName("right") RIGHT,
}

@Serializable
enum class VAlign {
    @SerialName("top") TOP,
    @SerialName("middle") MIDDLE,
    @SerialName("bottom") BOTTOM,
}

@Serializable
enum class TextTransform {
    @SerialName("none") NONE,
    @SerialName("uppercase") UPPERCASE,
}
