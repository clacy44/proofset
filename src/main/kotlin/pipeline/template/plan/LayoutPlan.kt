package io.github.clacy44.creative.pipeline.template.plan

import io.github.clacy44.creative.pipeline.format.AspectClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A layout plan: what a model answers instead of a template. Every value is a fixed word or a small whole number; there are no lengths,
 * no fonts and no hex colours. Positions are in twelfths of the artboard ([Area]). [PlanCompiler.kt] turns an accepted plan into a template.
 * Read strictly (PlanDecode.kt): an unknown key, a missing key (except headlineAccent and typeSet, which read as none and classic), a number with a fraction or a word outside the lists below is an error.
 */
@Serializable
data class LayoutPlan(
    val name: String, // 3 to 32 characters, PlanRules.kt
    val idea: String, // 0 to 120 characters: one line on the composition
    val type: PlanType, // supplies type sizes, logo and badge sizes and the wide and strip layouts
    val layouts: PlanLayouts,
    val headlineAccent: HeadlineAccent = HeadlineAccent.NONE, // may be left out: reads as none (PlanStrict.kt)
    val typeSet: TypeSet = TypeSet.CLASSIC, // may be left out: reads as classic, and classic is never written, so a stored plan keeps its digest
)

/**
 * The look of the type of a whole plan, in every size and language: the weights, the case and the lines of the headline, the eyebrow and the button (PlanTypeSet.kt). classic is
 * the family's own type; the other four restyle it. A plan that does not name one reads as classic.
 */
@Serializable
enum class TypeSet {
    @SerialName("classic") CLASSIC,
    @SerialName("poster") POSTER,
    @SerialName("editorial") EDITORIAL,
    @SerialName("kicker") KICKER,
    @SerialName("caps") CAPS,
}

/** One line of the headline in a second brand colour: the first or the last of the lines the studio sets it in, in every size and language. */
@Serializable
enum class HeadlineAccent {
    @SerialName("none") NONE,
    @SerialName("firstLine") FIRST_LINE,
    @SerialName("lastLine") LAST_LINE,
}

/** The four built-in families a plan builds on. */
@Serializable
enum class PlanType {
    @SerialName("diagonal") DIAGONAL,
    @SerialName("orbit") ORBIT,
    @SerialName("arch") ARCH,
    @SerialName("fullbleed") FULLBLEED,
}

/** The five shapes a plan lays out; the wide and strip shapes follow the family and are not the plan's to write. */
@Serializable
data class PlanLayouts(
    val skyscraper: ShapeLayout, val tall: ShapeLayout, val portrait: ShapeLayout, val square: ShapeLayout, val landscape: ShapeLayout,
) {
    operator fun get(shape: AspectClass): ShapeLayout? = when (shape) {
        AspectClass.SKYSCRAPER -> skyscraper
        AspectClass.TALL -> tall
        AspectClass.PORTRAIT -> portrait
        AspectClass.SQUARE -> square
        AspectClass.LANDSCAPE -> landscape
        AspectClass.WIDE, AspectClass.STRIP -> null
    }
}

/** The shapes a plan writes, in the order its sentences name them. */
val planShapes: List<AspectClass> = listOf(AspectClass.SKYSCRAPER, AspectClass.TALL, AspectClass.PORTRAIT, AspectClass.SQUARE, AspectClass.LANDSCAPE)

/** One shape of a plan: where everything goes. */
@Serializable
data class ShapeLayout(
    val background: Role,
    val panels: List<Panel>, // 0 to MAX_PANELS (6), drawn in this order
    val picture: Picture?,
    val text: TextBlock,
    val button: Button,
    val legal: LegalBlock,
    val logo: PlanLogo,
    val badge: Badge?, // null on every skyscraper, as in the four built-in families
)

/** A place on the artboard in twelfths: [x] and [w] of its width, [y] and [h] of its height. */
@Serializable
data class Area(val x: Int, val y: Int, val w: Int, val h: Int)

/** The colours of a brand kit a plan may name; the brand decides what they look like. */
@Serializable
enum class Role {
    @SerialName("primary") PRIMARY,
    @SerialName("secondary") SECONDARY,
    @SerialName("accent") ACCENT,
    @SerialName("surface") SURFACE,
    @SerialName("ink") INK,
}

/**
 * What a panel looks like in its area. rect is a rectangle; rounded, a rectangle with round corners; ellipse, an oval that fills its area; arch, a rectangle
 * with a round top; slantUp and slantDown, a rectangle whose top edge rises or falls by a fifth of the area's height from one side to the other.
 * circle is the largest true circle that fits in the area, centred in it and filled with the colour, so that circles whose areas have the same centre sit one
 * inside another (a sun and its halo); ring is the outline of that same circle, a thin line in the colour with nothing inside it, and a ring never counts as
 * covering the picture. Neither a circle nor a ring is a plain rectangle, so neither may lie under the words, the legal line or a button's own area.
 * The decoration words (PlanDecor.kt) draw the shapes of a motif at one angle, [DIAGONAL_DEGREES]: bandUp and bandDown are parallelograms across the area,
 * the four corner words are right triangles in a corner of it, and triangle is a triangle with its base along the bottom of the area. None of them is a plain
 * rectangle, so none may lie under the words, the legal line or a button's own area.
 * The four fade words draw a rectangle of the colour that is solid at the named edge, stays solid to the middle of the area and fades to nothing at the
 * opposite edge; words may lie on its solid half, over the picture, and nowhere else on it.
 * rectOutline, roundedOutline, triangleOutline, bandUpOutline and bandDownOutline are the thin outline of the shape of the same name with nothing inside it,
 * and arcs are three thin concentric circles centred in the area; like a ring they are lines, never cover the picture and may not lie under the words.
 * leanRight and leanLeft are parallelograms that follow the band rules. dots, hatch, perforation, barcode, rays, rule, cornerMarks and chevrons are texture marks: the area
 * holds many small shapes (PlanMarks.kt), the studio draws only the ones that keep off the words, the button, the badge, the logo's corner and the product, and a mark is
 * never a reason to refuse a plan.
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
}

/** A coloured shape. [opacity] is a percentage; [overPicture] draws it after the picture instead of before. */
@Serializable
data class Panel(val shape: PanelShape, val area: Area, val color: Role, val opacity: Int, val overPicture: Boolean)

/**
 * The shape of the picture window. none shows the whole rectangle; ellipse is an oval that fills the area; arch is a rectangle with a round top.
 * archOutlined is the arch with a thin outline all round it, in the brand's primary colour, or its accent colour when the background of the shape is primary
 * or ink (where the primary would not show). circle is the photograph in the largest true circle that fits in the area, centred in it, and circleOutlined is
 * that circle with the same outline. A circle window is drawn smaller than its area when the area is not square, and the rules count what covers the window.
 * framed is the whole rectangle with a thick border all round it, in the surface colour, or in ink when the background of the shape is surface, like a print laid
 * on the ground; a panel behind it, offset by one cell, makes its shadow.
 */
@Serializable
enum class PictureMask {
    @SerialName("none") NONE,
    @SerialName("ellipse") ELLIPSE,
    @SerialName("arch") ARCH,
    @SerialName("archOutlined") ARCH_OUTLINED,
    @SerialName("circle") CIRCLE,
    @SerialName("circleOutlined") CIRCLE_OUTLINED,
    @SerialName("framed") FRAMED,
}

/** Which part of a photograph stays in view when the window is narrower than the photograph. */
@Serializable
enum class PictureFocus {
    @SerialName("center") CENTER,
    @SerialName("top") TOP,
    @SerialName("bottom") BOTTOM,
    @SerialName("left") LEFT,
    @SerialName("right") RIGHT,
}

/** The picture window; [zoom] is a percentage. */
@Serializable
data class Picture(val area: Area, val mask: PictureMask, val focus: PictureFocus, val zoom: Int)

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
data class TextBlock(val area: Area, val align: TextAlign, val valign: TextValign, val size: HeadlineSize, val eyebrow: EyebrowCase)

/** The colours a button or a badge may be filled with. */
@Serializable
enum class FillRole {
    @SerialName("primary") PRIMARY,
    @SerialName("accent") ACCENT,
}

@Serializable
enum class ButtonShape {
    @SerialName("pill") PILL,
    @SerialName("rounded") ROUNDED,
    @SerialName("square") SQUARE,
}

@Serializable
enum class ButtonIcon {
    @SerialName("arrow") ARROW,
    @SerialName("chevron") CHEVRON,
    @SerialName("none") NONE,
}

/** The button; a null [area] puts it at the end of the text column. */
@Serializable
data class Button(val area: Area?, val color: FillRole, val shape: ButtonShape, val icon: ButtonIcon)

@Serializable
data class LegalBlock(val area: Area)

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
data class PlanLogo(val place: LogoCorner, val size: LogoSize)

@Serializable
enum class BadgeStyle {
    @SerialName("circle") CIRCLE,
    @SerialName("burst") BURST,
    @SerialName("pill") PILL,
    @SerialName("ribbon") RIBBON,
}

/** A promotional badge; [tilt] is in degrees. */
@Serializable
data class Badge(val area: Area, val shape: BadgeStyle, val color: FillRole, val tilt: Int)
