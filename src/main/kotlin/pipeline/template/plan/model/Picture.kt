package io.github.clacy44.creative.pipeline.template.plan.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The shape of the picture window. none shows the whole rectangle; ellipse is an oval that fills the area; arch is a
 * rectangle with a round top. archOutlined is the arch with a thin outline all round it, in the brand's primary color,
 * or its accent color when the background of the shape is primary or ink (where the primary would not show). circle is
 * the photograph in the largest true circle that fits in the area, centered in it, and circleOutlined is that circle
 * with the same outline. A circle window is drawn smaller than its area when the area is not square, and the rules
 * count what covers the window. framed is the whole rectangle with a thick border all round it, in the surface color,
 * or in ink when the background of the shape is surface, like a print laid on the ground; a panel behind it, offset by
 * one cell, makes its shadow.
 */
@Serializable
enum class PictureMask {
    @SerialName("none") NONE,
    @SerialName("ellipse") ELLIPSE,
    @SerialName("arch") ARCH,
    @SerialName("archOutlined") ARCH_OUTLINED,
    @SerialName("circle") CIRCLE,
    @SerialName("circleOutlined") CIRCLE_OUTLINED,
    @SerialName("framed") FRAMED
}

/** Which part of a photograph stays in view when the window is narrower than the photograph. */
@Serializable
enum class PictureFocus {
    @SerialName("center") CENTER,
    @SerialName("top") TOP,
    @SerialName("bottom") BOTTOM,
    @SerialName("left") LEFT,
    @SerialName("right") RIGHT
}

/**
 * The tone of the photograph. none keeps its colors; mono draws it in grays; tinted draws it in grays with the
 * layout's background color laid over it, a little short of solid; deep draws it in grays that are darker and stronger
 * in contrast than mono's. The product's own cut-out, where a request has one, always keeps its colors.
 */
@Serializable
enum class PictureTone {
    @SerialName("none") NONE,
    @SerialName("mono") MONO,
    @SerialName("tinted") TINTED,
    @SerialName("deep") DEEP
}

/** The crop of the story's own picture ([LayoutPlan.storyCrop]): the [focus] and [zoom] (a percentage) that the story draws the photograph at. */
@Serializable
data class StoryCrop(
    val focus: PictureFocus,
    val zoom: Int,
    // may be left out: the exact point of the photograph that the window is centered on, as fractions of its width and height (the image layer's own focus, 0 to 1), which the
    // story's law finds by geometry (StoryAnchorGeometry.kt); null for both, which is never written, draws the named [focus] as it always has
    val anchorX: Double? = null,
    val anchorY: Double? = null
)

/**
 * The picture window; [zoom] is a percentage. A [tone] of none may be left out and is never written, so a stored plan
 * keeps its digest (PlanStrict.kt).
 */
@Serializable
data class Picture(
    val area: Area,
    val mask: PictureMask,
    val focus: PictureFocus,
    val zoom: Int,
    val tone: PictureTone = PictureTone.NONE
)
