package io.github.clacy44.creative.pipeline.document.style

import kotlinx.serialization.EncodeDefault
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
 * One line or one word of a text in another color. By default ([target] LINE) it is the first, the middle or the last
 * of the lines with words that the text is set in (DrawText.kt, accentLineIndex), named by [line]. For FIRST_WORD and
 * LAST_WORD it is the first or the last word of the text, wherever the lines break, and [line] is not read; [font],
 * when it is set, is the face that word is set in (the line's own face where it is null, or where the face has no
 * glyph for the word). [target] is never written when it is LINE and [font] never when it is null, so a document with a
 * line accent keeps its bytes. A [plate] puts a solid plate of its color behind what the accent colors, which is then set in [color]; it
 * is never written when it is null.
 */
@Serializable
data class TextAccent(
    val line: AccentLine,
    val color: ColorRef,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val target: AccentTarget = AccentTarget.LINE,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val font: FontRef? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val plate: AccentPlate? = null
)

/** What an accent colors: a whole line, or the first or the last word of the text. */
@Serializable
enum class AccentTarget {
    @SerialName("line") LINE,
    @SerialName("firstWord") FIRST_WORD,
    @SerialName("lastWord") LAST_WORD,
}

@Serializable
enum class AccentLine {
    @SerialName("first") FIRST,
    @SerialName("middle") MIDDLE,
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
