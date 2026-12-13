package io.github.clacy44.creative.pipeline.document

import io.github.clacy44.creative.pipeline.document.style.BadgeShape
import io.github.clacy44.creative.pipeline.document.style.ColorRef
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.document.style.CtaIcon
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.ImageFit
import io.github.clacy44.creative.pipeline.document.style.ImageTone
import io.github.clacy44.creative.pipeline.document.style.LinkField
import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.pipeline.document.style.Mask
import io.github.clacy44.creative.pipeline.document.style.Shadow
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.Stroke
import io.github.clacy44.creative.pipeline.document.style.TextAccent
import io.github.clacy44.creative.pipeline.document.style.TextFit
import io.github.clacy44.creative.pipeline.document.style.TextTransform
import io.github.clacy44.creative.pipeline.document.style.VAlign
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The most points a polygon layer or a polygon mask holds. A curve sampled to a quarter pixel needs up to 97 points a
 * side, and 256 holds the two sides of a band.
 */
internal const val MAX_POLYGON_POINTS = 256

@Serializable
sealed class Layer {
    abstract val id: String // unique in the document, [A-Za-z0-9_-]{1,64}; a template layer's id is its slot name
    abstract val name: String // shown in the layers panel
    abstract val slot: String? // template slot this layer fills; null for a layer the user added
    abstract val groupId: String? // id of a Layer.Group; groups do not nest
    abstract val x: Double // top-left corner of the unrotated box
    abstract val y: Double
    abstract val width: Double // > 0
    abstract val height: Double // > 0
    abstract val rotation: Double // degrees clockwise about the box center, in (-180, 180]
    abstract val opacity: Double // 0.0..1.0
    abstract val visible: Boolean
    abstract val locked: Boolean // locked layers cannot be selected on the canvas; the layers panel can unlock
    abstract val link: LinkField? // content bound to the campaign
    abstract val overrides: Set<String> // property names changed by hand in this document

    @Serializable
    @SerialName("text")
    data class Text(
        override val id: String,
        override val name: String,
        override val slot: String? = null,
        override val groupId: String? = null,
        override val x: Double,
        override val y: Double,
        override val width: Double,
        override val height: Double,
        override val rotation: Double = 0.0,
        override val opacity: Double = 1.0,
        override val visible: Boolean = true,
        override val locked: Boolean = false,
        override val link: LinkField? = null,
        override val overrides: Set<String> = emptySet(),
        // ---- above: the fourteen COMMON properties, declared first and identically in every layer type ----
        val text: String, // 1..500 characters; "\n" forces a line break
        val font: FontRef,
        val fontSize: Double, // px; when fit != null the renderer picks the size and reports it in TextMetrics
        val fit: TextFit? = null,
        val lineHeight: Double = 1.15, // line pitch = fontSize * lineHeight
        val letterSpacing: Double = 0.0, // em, -0.1..0.5 (java.awt.font.TextAttribute.TRACKING)
        val align: HAlign = HAlign.LEFT,
        val verticalAlign: VAlign = VAlign.TOP,
        val color: ColorRef,
        val transform: TextTransform = TextTransform.NONE, // UPPERCASE uses the document locale's rules
        val maxLines: Int? = null, // null = no limit beyond the box height
        val shadow: Shadow? = null,
        val outline: Stroke? = null, // stroke of the glyph outlines, drawn under the fill
        val accent: TextAccent? = null, // one line (drawn only when two or more lines have words) or one word in another color
    ) : Layer()

    @Serializable
    @SerialName("shape")
    data class Shape(
        override val id: String,
        override val name: String,
        override val slot: String? = null,
        override val groupId: String? = null,
        override val x: Double,
        override val y: Double,
        override val width: Double,
        override val height: Double,
        override val rotation: Double = 0.0,
        override val opacity: Double = 1.0,
        override val visible: Boolean = true,
        override val locked: Boolean = false,
        override val link: LinkField? = null,
        override val overrides: Set<String> = emptySet(),
        // ---- above: the fourteen COMMON properties, declared first and identically in every layer type ----
        val shape: ShapeKind,
        val cornerRadius: Double = 0.0, // px, RECT only
        val points: List<Point> = emptyList(), // POLYGON only: 3..MAX_POLYGON_POINTS points, box-relative 0..1
        val fill: Fill? = null,
        val stroke: Stroke? = null,
    ) : Layer()

    @Serializable
    @SerialName("image")
    data class Image(
        override val id: String,
        override val name: String,
        override val slot: String? = null,
        override val groupId: String? = null,
        override val x: Double,
        override val y: Double,
        override val width: Double,
        override val height: Double,
        override val rotation: Double = 0.0,
        override val opacity: Double = 1.0,
        override val visible: Boolean = true,
        override val locked: Boolean = false,
        override val link: LinkField? = null,
        override val overrides: Set<String> = emptySet(),
        // ---- above: the fourteen COMMON properties, declared first and identically in every layer type ----
        // Resolved by ImageSource (studio: asset id; a run of the pipeline on its own:
        // "hero/<productId>/<ratio folder>").
        val asset: String,
        val fit: ImageFit = ImageFit.COVER, // COVER fills the box and crops; CONTAIN shows the whole image (cutouts)
        val crop: Crop = Crop(), // COVER only
        val mask: Mask? = null, // clip shape inside the box
        val stroke: Stroke? = null, // drawn along the mask edge (or the box edge)
        // drawn under the picture, following what is drawn: the picture's own transparency for a CONTAIN picture with
        // alpha, else the mask or the box
        val shadow: Shadow? = null,
        // applied to the picture's pixels before they are drawn; NEVER keeps the bytes of every document without one
        @EncodeDefault(EncodeDefault.Mode.NEVER)
        val tone: ImageTone = ImageTone(),
    ) : Layer()

    @Serializable
    @SerialName("logo")
    data class Logo(
        override val id: String,
        override val name: String,
        override val slot: String? = null,
        override val groupId: String? = null,
        override val x: Double,
        override val y: Double,
        override val width: Double,
        override val height: Double,
        override val rotation: Double = 0.0,
        override val opacity: Double = 1.0,
        override val visible: Boolean = true,
        override val locked: Boolean = false,
        override val link: LinkField? = null,
        override val overrides: Set<String> = emptySet(),
        // ---- above: the fourteen COMMON properties, declared first and identically in every layer type ----
        val variant: LogoVariant = LogoVariant.PRIMARY, // resolved through the brand kit at render time
        val asset: String? = null, // an explicit asset wins over the variant
        // horizontal position of the contained logo in its box; always centered vertically
        val align: HAlign = HAlign.LEFT,
    ) : Layer()

    @Serializable
    @SerialName("cta")
    data class Cta(
        override val id: String,
        override val name: String,
        override val slot: String? = null,
        override val groupId: String? = null,
        override val x: Double,
        override val y: Double,
        override val width: Double,
        override val height: Double,
        override val rotation: Double = 0.0,
        override val opacity: Double = 1.0,
        override val visible: Boolean = true,
        override val locked: Boolean = false,
        override val link: LinkField? = null,
        override val overrides: Set<String> = emptySet(),
        // ---- above: the fourteen COMMON properties, declared first and identically in every layer type ----
        val text: String, // 1..40 characters, one line
        val font: FontRef,
        val fontSize: Double,
        val textColor: ColorRef,
        val fill: Fill? = null,
        val stroke: Stroke? = null, // border color and width
        val cornerRadius: Double = 0.0, // >= height / 2 draws a pill
        val paddingX: Double,
        val paddingY: Double,
        val icon: CtaIcon = CtaIcon.NONE, // vector glyph after the label, 0.6 em wide, 0.4 em gap
        val letterSpacing: Double = 0.0,
        val transform: TextTransform = TextTransform.NONE,
        // true: the server sets width from the label on every save; false: fixed box, label shrinks to fit (floor 0.6 x
        // fontSize)
        val hug: Boolean = true,
        val anchor: HAlign = HAlign.LEFT, // which edge stays put when hug changes the width
        val shadow: Shadow? = null,
    ) : Layer()

    @Serializable
    @SerialName("badge")
    data class Badge(
        override val id: String,
        override val name: String,
        override val slot: String? = null,
        override val groupId: String? = null,
        override val x: Double,
        override val y: Double,
        override val width: Double,
        override val height: Double,
        override val rotation: Double = 0.0,
        override val opacity: Double = 1.0,
        override val visible: Boolean = true,
        override val locked: Boolean = false,
        override val link: LinkField? = null,
        override val overrides: Set<String> = emptySet(),
        // ---- above: the fourteen COMMON properties, declared first and identically in every layer type ----
        val shape: BadgeShape,
        val lines: List<String>, // 1..3 lines, centered, each 1..24 characters
        val font: FontRef,
        val fontSize: Double, // largest size; the label shrinks to fit the shape's inner box (circle: inscribed square)
        val textColor: ColorRef,
        val fill: Fill,
        val stroke: Stroke? = null,
        val transform: TextTransform = TextTransform.UPPERCASE,
    ) : Layer()

    /** Box = union of the member boxes, maintained by the server; its groupId is always null. */
    @Serializable
    @SerialName("group")
    data class Group(
        override val id: String,
        override val name: String,
        override val slot: String? = null,
        override val groupId: String? = null,
        override val x: Double,
        override val y: Double,
        override val width: Double,
        override val height: Double,
        override val rotation: Double = 0.0,
        override val opacity: Double = 1.0,
        override val visible: Boolean = true,
        override val locked: Boolean = false,
        override val link: LinkField? = null,
        override val overrides: Set<String> = emptySet(),
    ) : Layer()
}
