package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.BadgeShape
import io.github.clacy44.creative.pipeline.document.BadgeLayer
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Crop
import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.document.FontRef
import io.github.clacy44.creative.pipeline.document.ImageFit
import io.github.clacy44.creative.pipeline.document.ImageLayer
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.LinkField
import io.github.clacy44.creative.pipeline.document.Origin
import io.github.clacy44.creative.pipeline.document.Shadow
import io.github.clacy44.creative.pipeline.document.ShapeKind
import io.github.clacy44.creative.pipeline.document.ShapeLayer
import io.github.clacy44.creative.pipeline.document.SolidFill
import io.github.clacy44.creative.pipeline.document.SqueezedSlot
import io.github.clacy44.creative.pipeline.document.Stroke
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.defaultSafeArea
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.BrandTokens
import io.github.clacy44.creative.pipeline.render.FontRegistry
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.brandedWeight
import io.github.clacy44.creative.pipeline.render.planBadge
import java.util.Locale
import kotlin.math.max
import kotlinx.serialization.Serializable

private const val BADGE_MARGIN = 0.012 // of u: how close a badge may come to the copy

// The Product's soft shadow, in fractions of u (the artboard's shorter side); Shadow's offset and blur are artboard pixels, its blur the full reach of the fade.
private const val PRODUCT_SHADOW_COLOR = "#000000"
private const val PRODUCT_SHADOW_DROP = 0.012
private const val PRODUCT_SHADOW_BLUR = 0.03
private const val PRODUCT_SHADOW_OPACITY = 0.28

/**
 * Lays out one creative: template + format + content + brand to a document, or the reason it does not fit.
 * Build order, which is also the layer order: background, shapes below the hero, hero, shapes above it, logo, the text stacks,
 * badge (C.4). A creative whose content names the product alone and a backdrop has those two pictures, the Backdrop then the Product,
 * where the hero would be. Text is fitted by [fitStack]; whatever the layout leaves out is listed in the document's origin.
 */
fun buildDocument(
    template: Template, format: Format, content: CreativeContent,
    tokens: BrandTokens, fonts: FontRegistry,
): BuildResult {
    val builder = LayoutBuilder(template, format, content, tokens, fonts)
    val first = builder.run()
    if (first !is Failed || !builder.logoWidened) return first
    // A logo that had to be widened can crowd the copy. The tries run in this order and the first that builds is the result, so a build
    // that succeeds at an earlier try never changes: the logo set against the top of its box (it leaves the copy more height), then the
    // copy beside the logo instead of under it, then on a strip class format under 60 px tall the headline down to 8 px, the same two ways again.
    val raised = LayoutBuilder(template, format, content, tokens, fonts, raiseWidenedLogo = true).run()
    if (raised is Built) return raised
    val beside = LayoutBuilder(template, format, content, tokens, fonts, besideWidenedLogo = true).run()
    if (beside is Built) return beside
    if (format.height >= LOW_STRIP_HEIGHT || aspectClassOf(format.width, format.height) != AspectClass.STRIP) return first
    val low = LayoutBuilder(template, format, content, tokens, fonts, raiseWidenedLogo = true, lowStripFloor = true).run()
    if (low is Built) return low
    val lowBeside = LayoutBuilder(template, format, content, tokens, fonts, besideWidenedLogo = true, lowStripFloor = true).run()
    return if (lowBeside is Built) lowBeside else first
}

sealed interface BuildResult

data class Built(val document: CreativeDocument) : BuildResult

data class Failed(val failure: LayoutFailure) : BuildResult

@Serializable
data class LayoutFailure(
    val templateId: String, val formatId: String, val productId: String, val locale: String,
    val slot: String, // the element that could not be placed
    // a sentence, e.g. "the headline needs 3 lines at the 14 px minimum; this column allows 2"
    val reason: String,
    val neededPx: Double? = null, val availablePx: Double? = null,
)

internal class LayoutAbort(val failure: LayoutFailure) : Exception(failure.reason)

/** The state of one layout run; the stacks' part of it is in LayoutStacks.kt. */
internal class LayoutBuilder(
    val template: Template, val format: Format, val content: CreativeContent, val tokens: BrandTokens, fonts: FontRegistry,
    /** True for the second try at a format whose widened logo left the copy too little room: the widened logo then sits against the top of its box. */
    val raiseWidenedLogo: Boolean = false,
    /** True for the third try: a column that overlaps a widened logo sideways starts beside it instead of under it. */
    val besideWidenedLogo: Boolean = false,
    /** True for the last tries at a strip under 60 px tall: the headline may be squeezed down to 8 px instead of 10 px. */
    val lowStripFloor: Boolean = false,
) {
    val frame = frameOf(format)
    val ctx = RenderContext(tokens, fonts, ImageSource { null }, Locale.forLanguageTag(content.locale))
    val layers = mutableListOf<Layer>()
    val dropped = mutableListOf<DroppedSlot>()
    val squeezed = mutableListOf<SqueezedSlot>()
    /** What a badge must not cover: the logo and the extent of each text and button actually placed. */
    val copyBoxes = mutableListOf<Box>()
    /** Where the logo was placed; a text column that overlaps it sideways starts below it. */
    var logoBox: Box? = null
    /** Set with the logo when it cannot be read on its ground and the kit has no variant that can; [addLogoPlate] then sets a plate under it. */
    var logoNeedsPlate = false
    /** Set with the logo when it is drawn in a box wider than the template's, because it would otherwise be under the minimum height. */
    var logoWidened = false

    /**
     * The font a layer is written with: the template's family and weight, the weight moved to the brand's (see [brandedWeight]).
     * Fitting measures this reference, so the document says what is drawn and what was measured.
     */
    fun fontRef(family: String, weight: Int) = FontRef(family, brandedWeight(family, weight, tokens, ctx.fonts))

    fun failure(slot: String, reason: String, needed: Double? = null, available: Double? = null) =
        LayoutFailure(template.id, format.id, content.productId, content.locale, slot, reason, needed, available)

    fun abort(slot: String, reason: String, needed: Double? = null, available: Double? = null): Nothing =
        throw LayoutAbort(failure(slot, reason, needed, available))

    /** The layout of this builder's creative, or the reason it does not fit. */
    fun run(): BuildResult {
        val shape = aspectClassOf(format.width, format.height)
        val layout = template.layouts[shape]
            ?: return Failed(failure("template", "template \"${template.id}\" has no layout for ${shape.name.lowercase()} formats"))
        return try {
            Built(build(layout))
        } catch (e: LayoutAbort) {
            Failed(e.failure)
        } catch (e: LengthException) {
            Failed(failure("template", e.message ?: "a length in the template is not valid"))
        } catch (e: IllegalArgumentException) {
            Failed(failure("template", "a box in the layout cannot be placed at this size"))
        }
    }

    fun build(layout: ClassLayout): CreativeDocument {
        layers += ShapeLayer(
            id = "background", name = "Background", slot = "background", x = 0.0, y = 0.0, width = frame.width, height = frame.height,
            shape = ShapeKind.RECT, fill = SolidFill(layout.background),
        )
        layout.shapes.filter { !it.aboveHero }.forEach { layers += shapeLayer(it) }
        layers += pictureLayers(layout)
        layout.shapes.filter { it.aboveHero }.forEach { layers += shapeLayer(it) }
        layers += logoLayer(layout.logo)
        accountForSlotsWithoutPlace(layout)
        layout.stacks.forEach { layers += stackLayers(it, layout) }
        layout.badge?.let { badgeLayer(it) }?.let { layers += it }
        addLogoPlate(layout)
        val s = format.safeArea ?: defaultSafeArea(format.width, format.height)
        return CreativeDocument(
            artboard = Artboard(format.width, format.height, null, Insets(s.top, s.right, s.bottom, s.left)),
            layers = layers,
            origin = Origin(template.id, format.id, content.productId, content.locale, dropped.toList(), squeezed = squeezed.toList(), legalRequired = content.legalRequired),
        )
    }

    private fun shapeLayer(spec: ShapeSpec): ShapeLayer {
        val box = frame.box(spec.box)
        if (box.width <= 0.0 || box.height <= 0.0) abort(spec.slot, "the decoration \"${spec.slot}\" has no area at ${format.width} x ${format.height}")
        return ShapeLayer(
            id = spec.slot, name = spec.name, slot = spec.slot, x = box.x, y = box.y, width = box.width, height = box.height,
            opacity = spec.opacity, shape = spec.shape, cornerRadius = spec.cornerRadius?.let { frame.length(it) } ?: 0.0,
            points = spec.points, fill = spec.fill?.let { it.color?.let { color -> SolidFill(color) } ?: it.gradient },
            stroke = spec.stroke?.let { Stroke(it.color, frame.length(it.width)) },
        )
    }

    /** The picture layers of the hero's place: the Backdrop and the Product when the content holds both, else the hero as always. */
    private fun pictureLayers(layout: ClassLayout): List<ImageLayer> {
        val spec = layout.hero ?: return emptyList()
        val cut = content.product
        val backdrop = content.backdrop
        return if (cut != null && backdrop != null) splitLayers(spec, cut, backdrop) else listOfNotNull(heroLayer(layout))
    }

    /** The template's window holding the backdrop, with the product alone directly above it, placed where it stood in its picture (see [placeProduct]). */
    private fun splitLayers(spec: HeroSpec, cut: ProductCut, backdrop: String): List<ImageLayer> {
        val window = frame.box(spec.box)
        if (window.width <= 0.0 || window.height <= 0.0) abort("hero", "the hero window has no area at ${format.width} x ${format.height}")
        val crop = Crop(spec.focusX, spec.focusY, spec.zoom)
        val place = placeProduct(window, crop, spec.mask, cut, Box(0.0, 0.0, frame.width, frame.height))
        return listOf(
            ImageLayer(
                id = "backdrop", name = "Backdrop", slot = "backdrop", link = LinkField.BACKDROP, x = window.x, y = window.y, width = window.width, height = window.height,
                asset = backdrop, crop = crop, mask = spec.mask, stroke = spec.stroke?.let { Stroke(it.color, frame.length(it.width)) },
            ),
            ImageLayer(
                id = "product", name = "Product", slot = "product", link = LinkField.PRODUCT, x = place.x, y = place.y, width = place.width, height = place.height,
                asset = cut.asset, fit = ImageFit.CONTAIN, shadow = productShadow(),
            ),
        )
    }

    /** The soft shadow that sets the Product on its backdrop; the Backdrop has none. */
    private fun productShadow() = Shadow(PRODUCT_SHADOW_COLOR, 0.0, frame.u * PRODUCT_SHADOW_DROP, frame.u * PRODUCT_SHADOW_BLUR, PRODUCT_SHADOW_OPACITY)

    private fun heroLayer(layout: ClassLayout): ImageLayer? {
        val spec = layout.hero ?: return null
        val asset = content.hero
        if (asset == null) {
            dropped += DroppedSlot("hero", "no hero image yet", DropKind.NO_HERO)
            return null
        }
        val box = frame.box(spec.box)
        if (box.width <= 0.0 || box.height <= 0.0) abort("hero", "the hero window has no area at ${format.width} x ${format.height}")
        return ImageLayer(
            id = "hero", name = "Hero", slot = "hero", link = LinkField.HERO, x = box.x, y = box.y, width = box.width, height = box.height,
            asset = asset, crop = Crop(spec.focusX, spec.focusY, spec.zoom), mask = spec.mask,
            stroke = spec.stroke?.let { Stroke(it.color, frame.length(it.width)) },
        )
    }

    private fun badgeLayer(spec: BadgeSpec): BadgeLayer? {
        val lines = content.badge.map { it.trim() }.filter { it.isNotEmpty() }.take(3)
        if (lines.isEmpty()) return null
        if (lines.any { it.length > 24 }) {
            dropped += DroppedSlot("badge", "a badge line is longer than 24 characters", DropKind.TOO_LONG)
            return null
        }
        // The badge carries words, so the box it covers when it is turned (the review measures it so) lies inside the safe area.
        val raw = frame.box(spec.box)
        val turnedRaw = turned(raw, spec.rotation)
        val inside = moveInside(turnedRaw, frame.safe)
        val box = Box(raw.x + inside.x - turnedRaw.x, raw.y + inside.y - turnedRaw.y, raw.width, raw.height)
        // A circle shows only its inscribed circle; other shapes fill their box, so the turned box is what they cover.
        val covered = if (spec.shape == BadgeShape.CIRCLE) box else turned(box, spec.rotation)
        if (copyBoxes.any { covered.overlaps(it, BADGE_MARGIN * frame.u) }) {
            dropped += DroppedSlot("badge", "would cover the copy", DropKind.NO_ROOM)
            return null
        }
        val size = max(sizeFloors.getValue("badge"), frame.length(spec.maxSize))
        val badge = BadgeLayer(
            id = "badge", name = "Promotional badge", slot = "badge", link = LinkField.BADGE, x = box.x, y = box.y, width = box.width, height = box.height,
            rotation = spec.rotation, shape = spec.shape, lines = lines, font = fontRef(spec.font, spec.weight), fontSize = size,
            textColor = spec.textColor, fill = SolidFill(spec.fill),
        )
        // The renderer sets a badge's words smaller to fit; when they do not fit even at its smallest size the badge is left out (the review would warn).
        val drawn = planBadge(badge, ctx).metrics.text
        if (drawn != null && drawn.overflow) {
            dropped += DroppedSlot("badge", "too small for its words", DropKind.NO_ROOM)
            return null
        }
        return badge
    }
}
