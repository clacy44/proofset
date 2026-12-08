package io.github.clacy44.creative.pipeline.document

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** "#RRGGBB", "#RRGGBBAA", or "brand:<token>" (primary, secondary, accent, surface, ink, onPrimary, onAccent). */
typealias ColorRef = String

/**
 * A family in the font registry ("Inter", "Oswald", "Playfair Display", "Outfit") or "brand:display" / "brand:text".
 */
@Serializable
data class FontRef(
    val family: String,
    val weight: Int = 400,
    val italic: Boolean = false
)

@Serializable
sealed class Fill

@Serializable
@SerialName("solid")
data class SolidFill(val color: ColorRef) : Fill()

@Serializable
@SerialName("linear")
data class LinearFill(
    val angle: Double, // degrees: 0 runs left to right, 90 top to bottom
    val stops: List<GradientStop> // 2..8, offsets ascending in 0..1
) : Fill()

@Serializable
data class GradientStop(
    val offset: Double,
    val color: ColorRef,
    val opacity: Double = 1.0
)

/** Width in px, centred on the edge. */
@Serializable
data class Stroke(
    val color: ColorRef,
    val width: Double
)

/**
 * One line of a text in another colour: the first or the last of the lines with words that the text is set in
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
data class Shadow(
    val color: ColorRef,
    val dx: Double,
    val dy: Double,
    val blur: Double,
    val opacity: Double = 0.35
)

/**
 * How a picture is toned before it is drawn: none leaves its colours, mono turns it to greys, tinted lays a colour over
 * the greys, deep turns it to greys that are darker and stronger in contrast than mono's, so that a light backdrop
 * reads as a dark photograph (ImageTone.kt in the renderer).
 */
@Serializable
enum class ToneMode {
    @SerialName("none") NONE,
    @SerialName("mono") MONO,
    @SerialName("tinted") TINTED,
    @SerialName("deep") DEEP,
}

/** The share, in 100, of the tint colour that a tinted picture shows over its greys when the tone does not say. */
const val DEFAULT_TONE_AMOUNT = 70

/**
 * The tone of a picture. [tint] is the colour a tinted picture is laid over with, [amount] its share in 100 (0 to 100);
 * a mono or a plain picture has no use for either.
 */
@Serializable
data class ImageTone(
    val mode: ToneMode = ToneMode.NONE,
    val tint: ColorRef? = null,
    val amount: Int = DEFAULT_TONE_AMOUNT
)

@Serializable
data class Crop(
    val focusX: Double = 0.5,
    val focusY: Double = 0.5,
    val zoom: Double = 1.0
)

@Serializable
data class Mask(
    val shape: ShapeKind,
    val cornerRadius: Double = 0.0,
    val points: List<Point> = emptyList()
)

@Serializable
data class TextFit(
    val minSize: Double,
    val maxSize: Double,
    val maxLines: Int
)

/**
 * ARCH: the box with its top edge replaced by a semicircle whose diameter is the box width (a top half-ellipse when the
 * box is shorter than half its width).
 */
@Serializable
enum class ShapeKind {
    @SerialName("rect") RECT,
    @SerialName("ellipse") ELLIPSE,
    @SerialName("polygon") POLYGON,
    @SerialName("arch") ARCH,
}

@Serializable
enum class ImageFit {
    @SerialName("cover") COVER,
    @SerialName("contain") CONTAIN,
}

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

@Serializable
enum class CtaIcon {
    @SerialName("none") NONE,
    @SerialName("arrow") ARROW,
    @SerialName("chevron") CHEVRON,
}

@Serializable
enum class BadgeShape {
    @SerialName("circle") CIRCLE,
    @SerialName("burst") BURST,
    @SerialName("pill") PILL,
    @SerialName("ribbon") RIBBON,
}

@Serializable
enum class LogoVariant {
    @SerialName("primary") PRIMARY,
    @SerialName("secondary") SECONDARY,
    @SerialName("mark") MARK,
    @SerialName("light") LIGHT,
    @SerialName("dark") DARK,
}

@Serializable
enum class LinkField {
    @SerialName("eyebrow") EYEBROW,
    @SerialName("headline") HEADLINE,
    @SerialName("subheadline") SUBHEADLINE,
    @SerialName("cta") CTA,
    @SerialName("legal") LEGAL,
    @SerialName("badge") BADGE,
    @SerialName("hero") HERO,
    @SerialName("logo") LOGO,
    @SerialName("backdrop") BACKDROP,
    @SerialName("product") PRODUCT,
}
