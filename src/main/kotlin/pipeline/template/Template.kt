package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.document.Point
import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.AccentTarget
import io.github.clacy44.creative.pipeline.document.style.BadgeShape
import io.github.clacy44.creative.pipeline.document.style.ColorRef
import io.github.clacy44.creative.pipeline.document.style.CtaIcon
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.ImageTone
import io.github.clacy44.creative.pipeline.document.style.Mask
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.TextTransform
import io.github.clacy44.creative.pipeline.document.style.VAlign
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.seam.SeamSpec
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Template(
    val id: String, // [a-z0-9]+(-[a-z0-9]+)*
    val name: String,
    val description: String,
    val categories: List<String>, // the template categories it covers
    val layouts: Map<AspectClass, ClassLayout>, // all seven classes required
    /**
     * True for a plan's template: a format with a safe area of its own (the story) is laid out as the square-class
     * frame that remains once its covered top and bottom bands are cut off, and the result is placed in the real frame
     * (StoryFrame.kt). NEVER keeps the bytes of every template without it.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val virtualFrame: Boolean = false,
    /**
     * The layout of the story (a format with a safe area of its own, among the presets 1080 by 1920) of a plan expanded
     * from an art direction, derived from its tall layout (PlanStory.kt). Where it is set the story is built at its real
     * frame, with this layout in the tall class's place, instead of at the virtual frame (LayoutSetup.kt). NEVER keeps
     * the bytes of every template without it.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val story: ClassLayout? = null,
    /**
     * True for the template of a plan that carries an art direction: the build then balances the headline's box, and draws a
     * button that is too small for a disc as a pill (layout/HeadlineBalance.kt, LayoutStacks.kt). NEVER keeps the bytes of
     * every template without it, so the built-in families and the plans with no direction build as they always did.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val directed: Boolean = false,
    /**
     * True for the template of a plan whose art direction is in a loud style (bold or geometric; the studio stamps the style on the direction) and
     * is a split: the product of a cut-out may then stand across the seam's edge onto the ground, over the wedge, by the share of the short side
     * product/ProductBreakout.kt names, as the reference designs stand their product over the bands. NEVER keeps the bytes of every template without it.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val productBreaksOut: Boolean = false
) {

    /**
     * This template as the plan's stages read it: without the product's crossing of the seam and with the headline level. The plan of a loud cut-out
     * is then exactly the plain plan (the same windows, mends and words), and the crossing and the angle are decided last, for each build, where they
     * can only make the product larger and keep the words' room (layout/LayoutTilt.kt).
     */
    fun planReading(): Template {
        if (!productBreaksOut && !asksTilt())
            return this

        return copy(productBreaksOut = false, layouts = layouts.mapValues { it.value.levelHeadline() }, story = story?.levelHeadline())
    }
}

@Serializable
data class ClassLayout(
    val background: ColorRef, // becomes the full-artboard shape layer "background"
    val shapes: List<ShapeSpec> = emptyList(), // decoration, in draw order
    val hero: HeroSpec? = null,
    val logo: BoxSpec,
    val stacks: List<StackSpec>, // text columns; a slot appears in at most one stack
    val badge: BadgeSpec? = null,
    val dropOrder: List<String>, // optional slots, dropped first to last when space runs out
    // A wide or strip layout of a made design that asks the engine for a larger picture on the right (BannerShare.kt);
    // NEVER keeps the bytes of every family template, which never set it.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val bannerPicture: BannerPicture? = null,
    // The seam where the photograph meets the color field, with the devices that ride it, drawn when the layout is built
    // (layout/seam/SeamLayers.kt); NEVER keeps the bytes of every template without one.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val seam: SeamSpec? = null
)

/**
 * How much of a banner the picture may take: the engine looks for the widest share of the width from [maxShare] down to
 * [minShare] (in steps of 0.05) at which the copy still fits as large as it does without the picture window, and falls
 * back to smaller shares when none does. Shares are fractions of the artboard's width.
 */
@Serializable
data class BannerPicture(
    val minShare: Double,
    val maxShare: Double = 0.45
)

@Serializable
data class BoxSpec(
    val x: String,
    val y: String,
    val w: String,
    val h: String, // length expressions (Length.kt), artboard frame
    val aspect: Double? = null, // if set: the largest box of this width/height ratio inside, placed by anchor
    val anchor: Anchor = Anchor.CENTER
)

@Serializable
enum class Anchor {
    @SerialName("topLeft") TOP_LEFT,
    @SerialName("top") TOP,
    @SerialName("topRight") TOP_RIGHT,
    @SerialName("left") LEFT,
    @SerialName("center") CENTER,
    @SerialName("right") RIGHT,
    @SerialName("bottomLeft") BOTTOM_LEFT,
    @SerialName("bottom") BOTTOM,
    @SerialName("bottomRight") BOTTOM_RIGHT
}

@Serializable
data class ShapeSpec(
    val slot: String, // becomes the layer id, e.g. "panel", "stripe", "orbit-ring"
    val name: String,
    val shape: ShapeKind,
    val box: BoxSpec,
    val points: List<Point> = emptyList(), // POLYGON, box-relative 0..1
    val cornerRadius: String? = null,
    val fill: FillSpec? = null,
    val stroke: StrokeSpec? = null,
    val aboveHero: Boolean = false, // false: drawn before the hero; true: after it
    // The Arch halo is "brand:accent at opacity 0.30" and a brand token cannot carry alpha.
    val opacity: Double = 1.0 // becomes the layer's opacity
)

/** Exactly one of [color] and [gradient] is set. */
@Serializable
data class FillSpec(
    val color: ColorRef? = null,
    val gradient: Fill.Linear? = null
)

@Serializable
data class StrokeSpec(
    val color: ColorRef,
    val width: String
)

@Serializable
data class HeroSpec(
    val box: BoxSpec,
    val mask: Mask? = null,
    val focusX: Double = 0.5,
    val focusY: Double = 0.5,
    val zoom: Double = 1.0,
    // Beyond the plain image layer: the Arch window carries a primary outline, and the image layer
    // has a stroke.
    val stroke: StrokeSpec? = null,
    // The tone of the photograph (the backdrop, when the content has one); the cut-out product keeps its colors. NEVER
    // keeps the bytes of every template without one (PlanDigestGoldenTest).
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val tone: ImageTone = ImageTone(),
    // True for a picture whose focus the story's law measured (LayoutPlan.storyCrop's exact anchor): the builder draws it as given and does not move it clear of the seam
    // (SubjectClear.kt). NEVER keeps the bytes of every template without one.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val exact: Boolean = false
)

@Serializable
data class StackSpec(
    val id: String,
    val box: BoxSpec,
    val align: HAlign = HAlign.LEFT, // text align of its items and anchor of its CTA
    val valign: VAlign = VAlign.MIDDLE,
    val items: List<ItemSpec>
)

@Serializable
data class ItemSpec(
    val slot: String, // "eyebrow" | "headline" | "subheadline" | "cta" | "legal"
    val gapBefore: String = "0px", // ignored for the first item placed
    val style: TextStyleSpec,
    val cta: CtaStyleSpec? = null, // required when slot == "cta"
    // true: kept only while it costs the other items of its stack little (StackFit.kt, YIELD_TOLERANCE); else left out
    // for room
    val yields: Boolean = false,
    // The type the headline of a strip is set in when the type set's own does not fit the words (LayoutStacks.kt, the strip's last try);
    // written only by a plan's type set. Never written when null, so every template without one keeps its bytes.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val familyType: FamilyType? = null
)

/** The type of a headline in the family's own case, line height and gap: its [gapBefore] and its [style]. */
@Serializable
data class FamilyType(
    val gapBefore: String,
    val style: TextStyleSpec
)

/**
 * One line of a headline in another color, as the plan compiler writes it: [line], drawn in the first of [colors] that
 * stands out against [on], the color the words sit on, and that is not the color of the words themselves
 * (HeadlineAccent.kt). The compiler lists the brand's accent, then its secondary color. [target] says whether it is the
 * line or the first or the last word of the headline (then [line] is not read), and [font] is the face of that word,
 * written as "brand:text" or a registered family; both go to the document's accent as they are. Neither is written
 * when it is the default, so a template without them keeps its bytes.
 */
@Serializable
data class AccentSpec(
    val line: AccentLine,
    val colors: List<ColorRef>,
    val on: ColorRef,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val target: AccentTarget = AccentTarget.LINE,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val font: FontRef? = null
)

@Serializable
data class TextStyleSpec(
    val font: String, // "brand:display" | "brand:text" | a registered family
    val weight: Int,
    val maxSize: String,
    val minSize: String,
    val maxLines: Int,
    val lineHeight: Double = 1.15,
    val letterSpacing: Double = 0.0,
    val color: ColorRef,
    val transform: TextTransform = TextTransform.NONE,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    // headline only; NEVER keeps the bytes of every template without one (PlanDigestGoldenTest)
    val accent: AccentSpec? = null,
    /**
     * How far above [maxSize] / [headroom] the item may be set: 1.0 for every built-in family; the plan compiler gives
     * the headline the step its size word adds (StackFit.kt, FitItem.headroom).
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val headroom: Double = 1.0,
    /**
     * Whether the headline may be set at an angle, rising toward the reading end; the engine decides the sizes that keep it
     * level. Headline only; NEVER keeps the bytes of every template that is level (PlanDigestGoldenTest).
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val tilt: Boolean = false
)

@Serializable
data class CtaStyleSpec(
    val fill: ColorRef,
    val textColor: ColorRef,
    val stroke: StrokeSpec? = null,
    val radius: String, // length expression, "pill", or "circle" (as wide as high)
    val padX: String,
    val padY: String,
    val icon: CtaIcon = CtaIcon.ARROW
)

@Serializable
data class BadgeSpec(
    val box: BoxSpec,
    val shape: BadgeShape,
    val fill: ColorRef,
    val textColor: ColorRef,
    val font: String,
    val weight: Int,
    val maxSize: String,
    val rotation: Double = 0.0,
    // A pill that is no larger than its words need, set against the side of its box that is nearest the picture
    // (LayoutEngine.kt, [hugBox]); never written when false, so a template that does not ask for it, as every family
    // template, keeps its bytes.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val hug: Boolean = false
)
