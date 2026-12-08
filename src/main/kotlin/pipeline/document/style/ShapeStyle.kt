package io.github.clacy44.creative.pipeline.document.style

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** "#RRGGBB", "#RRGGBBAA", or "brand:<token>" (primary, secondary, accent, surface, ink, onPrimary, onAccent). */
typealias ColorRef = String

/** Width in px, centered on the edge. */
@Serializable
data class Stroke(
    val color: ColorRef,
    val width: Double
)

@Serializable
data class Shadow(
    val color: ColorRef,
    val dx: Double,
    val dy: Double,
    val blur: Double,
    val opacity: Double = 0.35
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
