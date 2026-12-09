package io.github.clacy44.creative.pipeline.template.plan.model

import io.github.clacy44.creative.pipeline.template.plan.rules.DIAGONAL_DEGREES
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * What a panel looks like in its area. rect is a rectangle; rounded, a rectangle with round corners; ellipse, an oval
 * that fills its area; arch, a rectangle with a round top; slantUp and slantDown, a rectangle whose top edge rises or
 * falls by a fifth of the area's height from one side to the other. circle is the largest true circle that fits in the
 * area, centered in it and filled with the color, so that circles whose areas have the same center sit one inside
 * another (a sun and its halo); ring is the outline of that same circle, a thin line in the color with nothing inside
 * it, and a ring never counts as covering the picture. Neither a circle nor a ring is a plain rectangle, so neither may
 * lie under the words, the legal line or a button's own area. The decoration words (PlanDecor.kt) draw the shapes of a
 * motif at one angle, [DIAGONAL_DEGREES]: bandUp and bandDown are parallelograms across the area, the four corner words
 * are right triangles in a corner of it, and triangle is a triangle with its base along the bottom of the area. None of
 * them is a plain rectangle, so none may lie under the words, the legal line or a button's own area. The four fade
 * words draw a rectangle of the color that is solid at the named edge, stays solid to the middle of the area and fades
 * to nothing at the opposite edge; words may lie on its solid half, over the picture, and nowhere else on it.
 * rectOutline, roundedOutline, triangleOutline, bandUpOutline and bandDownOutline are the thin outline of the shape of
 * the same name with nothing inside it, and arcs are three thin concentric circles centered in the area; like a ring
 * they are lines, never cover the picture and may not lie under the words. leanRight and leanLeft are parallelograms
 * that follow the band rules. dots, hatch, perforation, barcode, rays, rule, cornerMarks, chevrons and brush are
 * texture marks: the area holds many small shapes (a brush is two or three ragged strokes side by side, leaning at the
 * design's angle) (MarkPatterns.kt), the studio draws only the ones that keep off the words, the button, the badge, the
 * logo's corner and the product, and a mark is never a reason to refuse a plan.
 */
@Serializable
enum class PanelShape {
    @SerialName("rect") RECT,
    @SerialName("rounded") ROUNDED,
    @SerialName("ellipse") ELLIPSE,
    @SerialName("arch") ARCH,
    @SerialName("slantUp") SLANT_UP,
    @SerialName("slantDown") SLANT_DOWN,
    @SerialName("circle") CIRCLE,
    @SerialName("ring") RING,
    @SerialName("bandUp") BAND_UP,
    @SerialName("bandDown") BAND_DOWN,
    @SerialName("cornerTopLeft") CORNER_TOP_LEFT,
    @SerialName("cornerTopRight") CORNER_TOP_RIGHT,
    @SerialName("cornerBottomLeft") CORNER_BOTTOM_LEFT,
    @SerialName("cornerBottomRight") CORNER_BOTTOM_RIGHT,
    @SerialName("triangle") TRIANGLE,
    @SerialName("fadeFromTop") FADE_FROM_TOP,
    @SerialName("fadeFromBottom") FADE_FROM_BOTTOM,
    @SerialName("fadeFromLeft") FADE_FROM_LEFT,
    @SerialName("fadeFromRight") FADE_FROM_RIGHT,
    @SerialName("rectOutline") RECT_OUTLINE,
    @SerialName("roundedOutline") ROUNDED_OUTLINE,
    @SerialName("triangleOutline") TRIANGLE_OUTLINE,
    @SerialName("bandUpOutline") BAND_UP_OUTLINE,
    @SerialName("bandDownOutline") BAND_DOWN_OUTLINE,
    @SerialName("arcs") ARCS,
    @SerialName("leanRight") LEAN_RIGHT,
    @SerialName("leanLeft") LEAN_LEFT,
    @SerialName("dots") DOTS,
    @SerialName("hatch") HATCH,
    @SerialName("perforation") PERFORATION,
    @SerialName("barcode") BARCODE,
    @SerialName("rays") RAYS,
    @SerialName("rule") RULE,
    @SerialName("cornerMarks") CORNER_MARKS,
    @SerialName("chevrons") CHEVRONS,
    @SerialName("brush") BRUSH
}

/** A colored shape. [opacity] is a percentage; [overPicture] draws it after the picture instead of before. */
@Serializable
data class Panel(
    val shape: PanelShape,
    val area: Area,
    val color: Role,
    val opacity: Int,
    val overPicture: Boolean
)
