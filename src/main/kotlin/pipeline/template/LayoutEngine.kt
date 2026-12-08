package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.BadgeLayer
import io.github.clacy44.creative.pipeline.document.BadgeShape
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Crop
import io.github.clacy44.creative.pipeline.document.CtaLayer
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
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.defaultSafeArea
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.FontRegistry
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.brandedWeight
import io.github.clacy44.creative.pipeline.render.draw.planBadge
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.layout.CLEARANCE
import io.github.clacy44.creative.pipeline.template.layout.LOW_STRIP_HEIGHT
import io.github.clacy44.creative.pipeline.template.layout.accountForSlotsWithoutPlace
import io.github.clacy44.creative.pipeline.template.layout.addLogoPlate
import io.github.clacy44.creative.pipeline.template.layout.bannerShares
import io.github.clacy44.creative.pipeline.template.layout.buildInVirtualFrame
import io.github.clacy44.creative.pipeline.template.layout.buttonWidthOf
import io.github.clacy44.creative.pipeline.template.layout.familyPictureShare
import io.github.clacy44.creative.pipeline.template.layout.fitStack
import io.github.clacy44.creative.pipeline.template.layout.frameOf
import io.github.clacy44.creative.pipeline.template.layout.logoLayer
import io.github.clacy44.creative.pipeline.template.layout.moveInside
import io.github.clacy44.creative.pipeline.template.layout.overlaps
import io.github.clacy44.creative.pipeline.template.layout.sizeFloors
import io.github.clacy44.creative.pipeline.template.layout.stackLayers
import io.github.clacy44.creative.pipeline.template.layout.turned
import io.github.clacy44.creative.pipeline.template.layout.withBannerShare
import io.github.clacy44.creative.pipeline.template.product.ProductCut
import io.github.clacy44.creative.pipeline.template.product.placeProduct
import io.github.clacy44.creative.pipeline.template.product.placeProductClear
import java.awt.geom.Area as OutlineArea
import java.awt.geom.Rectangle2D
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlinx.serialization.Serializable

private const val BADGE_MARGIN = 0.012 // of u: how close a badge may come to the copy
// of the width: the strip of a widened banner picture, beside its inner edge, that the product stays out of
internal const val PRODUCT_EDGE_BAND = 0.06

private val bannerSlotPattern = Regex("banner-\\d+(-m\\d+|-arc\\d+)?")

/**
 * True when [slot] is the slot of a device a plan adds to a banner (plan/PlanBanner.kt): "banner-3", "banner-3-m2" (a
 * small shape of a mark), "banner-3-arc2".
 */
internal fun isBannerSlot(slot: String?): Boolean = slot != null && bannerSlotPattern.matches(slot)

// The Product's soft shadow, in fractions of u (the artboard's shorter side); Shadow's offset and blur are artboard
// pixels, its blur the full reach of the fade.
private const val PRODUCT_SHADOW_COLOR = "#000000"
private const val PRODUCT_SHADOW_DROP = 0.012
private const val PRODUCT_SHADOW_BLUR = 0.03
private const val PRODUCT_SHADOW_OPACITY = 0.28

/**
 * Lays out one creative: template + format + content + brand to a document, or the reason it does not fit. Build order,
 * which is also the layer order: background, shapes below the hero, hero, shapes above it, logo, the text stacks, badge
 * (C.4). A creative whose content names the product alone and a backdrop has those two pictures, the Backdrop then the
 * Product, where the hero would be. Text is fitted by [fitStack]; whatever the layout leaves out is listed in the
 * document's origin.
 */
fun buildDocument(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry
): BuildResult {
    if (template.virtualFrame && format.safeArea != null) return buildInVirtualFrame(
        template,
        format,
        content,
        tokens,
        fonts
    )
    val first = buildWithRetries(template, format, content, tokens, fonts, null)
    val shape = aspectClassOf(format.width, format.height)
    val layout = template.layouts[shape]
    val picture = layout?.bannerPicture
    if (first !is Built || layout == null || picture == null) return first
    // A banner of a made design asks for a larger picture (BannerShare.kt). The share is decided for this copy and
    // locale against the headline the build above gave it: the widest share, from the largest the layout names down, at
    // which the headline is as large, and no slot is left out or squeezed that the build above kept, so the same copy
    // always gives the same share.
    val frame = frameOf(format)
    val family = layout.familyPictureShare(frame) ?: return first
    if (family >= picture.maxShare) return first
    val floor = (first.document.headlineSize() ?: return first) * BANNER_HEADLINE_KEEP
    for (share in bannerShares(picture, family)) {
        val tried = buildWithRetries(template, format, content, tokens, fonts, share)
        if (tried is Built && tried.document.headlineSize()?.let { it >= floor - HEADLINE_TOLERANCE } == true && tried.document.leavesNoMoreThan(first.document)) return tried
    }
    return first
}

/**
 * The share of its size the headline must keep in a build with a larger picture, against the build without it. The
 * references' strips set the headline's capital height at .20 to .45 of the strip's height and the made designs' is .25
 * to .30 today, so 85 percent of today stays inside that range. Measured on the example brands, both languages: at 1.0
 * the picture reaches the
 * target share (a quarter of the width on a strip, three tenths on a wide banner) in 26 of 32 builds at 728 by 90, 24 of 32 at 970 by 250, 22 of 32 at 600 by 200 and 24 of 32 at 1920 by 640;
 * at 0.8 in every one of those; at 0.85 in every one but the six builds of MigaSol's Spanish headlines at 728 by 90,
 * which stop at 20 percent.
 */
internal const val BANNER_HEADLINE_KEEP = 0.85

/**
 * px: how much smaller than the build without the larger picture a headline may be and still count as the same size.
 */
private const val HEADLINE_TOLERANCE = 0.01

private fun CreativeDocument.headlineSize(): Double? = layers
    .filterIsInstance<TextLayer>()
    .firstOrNull { it.slot == "headline" }
    ?.fontSize

/**
 * Whether this document leaves out or squeezes no slot [other] does not: the badge, which a picture that grows may
 * cover, is the one slot allowed to go.
 */
private fun CreativeDocument.leavesNoMoreThan(other: CreativeDocument): Boolean {
    val left = origin?.dropped.orEmpty().map { it.slot }.filter { it != "badge" }
    val had = other.origin?.dropped.orEmpty().map { it.slot }
    val squeezed = origin?.squeezed.orEmpty().map { it.slot }
    val squeezedBefore = other.origin?.squeezed.orEmpty().map { it.slot }
    return had.containsAll(left) && squeezedBefore.containsAll(squeezed)
}

/**
 * One build of the creative with the retries below, for a picture of [bannerShare] of the width (null: the layout as it
 * is). A logo that had to be widened can crowd the copy. The tries run in this order and the first that builds is the
 * result, so a build that succeeds at an earlier try never changes: the logo set against the top of its box (it leaves
 * the copy more height), then the copy beside the logo instead of under it, then on a strip class format under 60 px
 * tall the headline down to 8 px, the same two ways again.
 */
private fun buildWithRetries(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    bannerShare: Double?
): BuildResult {
    val builder = LayoutBuilder(template, format, content, tokens, fonts, bannerShare = bannerShare)
    val first = builder.run()
    if (first !is Failed || !builder.logoWidened) return first
    val raised = LayoutBuilder(
        template,
        format,
        content,
        tokens,
        fonts,
        raiseWidenedLogo = true,
        bannerShare = bannerShare
    ).run()
    if (raised is Built) return raised
    val beside = LayoutBuilder(
        template,
        format,
        content,
        tokens,
        fonts,
        besideWidenedLogo = true,
        bannerShare = bannerShare
    ).run()
    if (beside is Built) return beside
    if (format.height >= LOW_STRIP_HEIGHT || aspectClassOf(format.width, format.height) != AspectClass.STRIP) return first
    val low = LayoutBuilder(
        template,
        format,
        content,
        tokens,
        fonts,
        raiseWidenedLogo = true,
        lowStripFloor = true,
        bannerShare = bannerShare
    ).run()
    if (low is Built) return low
    val lowBeside = LayoutBuilder(
        template,
        format,
        content,
        tokens,
        fonts,
        besideWidenedLogo = true,
        lowStripFloor = true,
        bannerShare = bannerShare
    ).run()
    return lowBeside as? Built ?: first
}

sealed interface BuildResult

data class Built(val document: CreativeDocument) : BuildResult

data class Failed(val failure: LayoutFailure) : BuildResult

@Serializable
data class LayoutFailure(
    val templateId: String,
    val formatId: String,
    val productId: String,
    val locale: String,
    val slot: String, // the element that could not be placed
    // a sentence, e.g. "the headline needs 3 lines at the 14 px minimum; this column allows 2"
    val reason: String,
    val neededPx: Double? = null,
    val availablePx: Double? = null
)

internal class LayoutAbort(val failure: LayoutFailure) : Exception(failure.reason)

/** The state of one layout run; the stacks' part of it is in LayoutStacks.kt. */
internal class LayoutBuilder(
    val template: Template,
    val format: Format,
    val content: CreativeContent,
    val tokens: BrandTokens,
    fonts: FontRegistry,
    /**
     * True for the second try at a format whose widened logo left the copy too little room: the widened logo then sits
     * against the top of its box.
     */
    val raiseWidenedLogo: Boolean = false,
    /** True for the third try: a column that overlaps a widened logo sideways starts beside it instead of under it. */
    val besideWidenedLogo: Boolean = false,
    /**
     * True for the last tries at a strip under 60 px tall: the headline may be squeezed down to 8 px instead of 10 px.
     */
    val lowStripFloor: Boolean = false,
    /**
     * The share of the banner's width its picture takes, for the tries of [buildDocument] that look for a larger one
     * (BannerShare.kt); null builds the layout as the template has it.
     */
    val bannerShare: Double? = null
) {
    val frame = frameOf(format)
    val ctx = RenderContext(tokens, fonts, { null }, Locale.forLanguageTag(content.locale))
    val layers = mutableListOf<Layer>()
    val dropped = mutableListOf<DroppedSlot>()
    val squeezed = mutableListOf<SqueezedSlot>()
    /** What a badge must not cover: the logo and the extent of each text and button actually placed. */
    val copyBoxes = mutableListOf<Box>()
    /** Where the logo was placed; a text column that overlaps it sideways starts below it. */
    var logoBox: Box? = null
    /**
     * Set with the logo when it cannot be read on its ground and the kit has no variant that can; [addLogoPlate] then
     * sets a plate under it.
     */
    var logoNeedsPlate = false
    /**
     * Set with the logo when it is drawn in a box wider than the template's, because it would otherwise be under the
     * minimum height.
     */
    var logoWidened = false

    /**
     * The font a layer is written with: the template's family and weight, the weight moved to the brand's (see
     * [brandedWeight]). Fitting measures this reference, so the document says what is drawn and what was measured.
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
            val laid = if (bannerShare == null) layout else layout.withBannerShare(bannerShare, frame, shape, layout.stacks.firstNotNullOfOrNull { stack -> buttonWidthOf(stack) })
                ?: return Failed(failure("template", "this layout has no picture on the right to widen"))
            Built(build(laid))
        } catch (e: LayoutAbort) {
            Failed(e.failure)
        } catch (e: LengthException) {
            Failed(failure("template", e.message ?: "a length in the template is not valid"))
        } catch (_: IllegalArgumentException) {
            Failed(failure("template", "a box in the layout cannot be placed at this size"))
        }
    }

    fun build(layout: ClassLayout): CreativeDocument {
        layers += ShapeLayer(
            id = "background",
            name = "Background",
            slot = "background",
            x = 0.0,
            y = 0.0,
            width = frame.width,
            height = frame.height,
            shape = ShapeKind.RECT,
            fill = SolidFill(layout.background)
        )
        layout.shapes.filter { !it.aboveHero }.forEach { layers += shapeLayer(it) }
        layers += pictureLayers(layout)
        layout.shapes.filter { it.aboveHero }.forEach { layers += shapeLayer(it) }
        layers += logoLayer(layout.logo)
        accountForSlotsWithoutPlace(layout)
        layout.stacks.forEach { layers += stackLayers(it, layout) }
        layout.badge?.let { badgeLayer(it) }?.let { layers += it }
        addLogoPlate(layout)
        placeProductClear()
        dropBannerDevices()
        val s = format.safeArea ?: defaultSafeArea(format.width, format.height)
        return CreativeDocument(
            artboard = Artboard(format.width, format.height, null, Insets(s.top, s.right, s.bottom, s.left)),
            layers = layers,
            origin = Origin(
                template.id,
                format.id,
                content.productId,
                content.locale,
                dropped.toList(),
                squeezed = squeezed.toList(),
                legalRequired = content.legalRequired
            )
        )
    }

    /**
     * Takes out each device a plan added to a banner (a shape whose slot is [isBannerSlot]) whose outline, and not its
     * bounding box, meets a box the copy or a picture holds, each grown by [CLEARANCE]: the text and button extents,
     * the logo's keep-out, the badge and the product's box. A device is decoration, as a texture mark is, so what is
     * taken out is not recorded in the origin's list of what was left out, and what remains never decides whether a
     * layout builds.
     */
    private fun dropBannerDevices() {
        if (layers.none { it is ShapeLayer && isBannerSlot(it.slot) }) return
        val room = CLEARANCE * frame.u
        // With a larger picture the copy is also held to its ink, which a brush script reaches past its line box with.
        val ink = if (bannerShare == null) emptyList() else layers.filter { it is TextLayer || it is CtaLayer }.map { measureLayer(it, ctx).bounds }
        val others = buildList {
            addAll(this@LayoutBuilder.copyBoxes)
            addAll(ink)
            this@LayoutBuilder.layers.mapNotNullTo(this) { layer ->
                when (layer) {
                    is BadgeLayer -> turned(Box(layer.x, layer.y, layer.width, layer.height), layer.rotation)
                    is ImageLayer if layer.slot == "product" -> Box(layer.x, layer.y, layer.width, layer.height)
                    is ShapeLayer if layer.slot == "logo-plate" -> Box(layer.x, layer.y, layer.width, layer.height)
                    else -> null
                }
            }
        }
        val grown = others.map { Box(it.x - room, it.y - room, it.width + 2 * room, it.height + 2 * room) }
        layers.removeAll { layer ->
            layer is ShapeLayer && isBannerSlot(layer.slot) && grown.any { meets(layer, it) }
        }
    }

    /** Whether the outline of [layer] shares any area with [box]. */
    private fun meets(layer: ShapeLayer, box: Box): Boolean {
        val outline = shapePath(
            layer.shape,
            Box(layer.x, layer.y, layer.width, layer.height),
            layer.cornerRadius,
            layer.points
        )
        if (!outline.bounds2D.intersects(box.x, box.y, box.width, box.height)) return false
        val shared = OutlineArea(outline)
        shared.intersect(OutlineArea(Rectangle2D.Double(box.x, box.y, box.width, box.height)))
        return !shared.isEmpty
    }

    private fun shapeLayer(spec: ShapeSpec): ShapeLayer {
        val box = frame.box(spec.box)
        if (box.width <= 0.0 || box.height <= 0.0) abort(
            spec.slot,
            "the decoration \"${spec.slot}\" has no area at ${format.width} x ${format.height}"
        )
        return ShapeLayer(
            id = spec.slot,
            name = spec.name,
            slot = spec.slot,
            x = box.x,
            y = box.y,
            width = box.width,
            height = box.height,
            opacity = spec.opacity,
            shape = spec.shape,
            cornerRadius = spec.cornerRadius?.let { frame.length(it) } ?: 0.0,
            points = spec.points,
            fill = spec.fill?.let { it.color?.let { color -> SolidFill(color) } ?: it.gradient },
            stroke = spec.stroke?.let { Stroke(it.color, frame.length(it.width)) }
        )
    }

    /**
     * The picture layers of the hero's place: the Backdrop and the Product when the content holds both, else the hero
     * as always.
     */
    private fun pictureLayers(layout: ClassLayout): List<ImageLayer> {
        val spec = layout.hero ?: return emptyList()
        val cut = content.product
        val backdrop = content.backdrop
        return if (cut != null && backdrop != null) splitLayers(spec, cut, backdrop) else listOfNotNull(heroLayer(layout))
    }

    /**
     * The template's window holding the backdrop, with the product alone directly above it, placed where it stood in
     * its picture (see [placeProduct]).
     */
    private fun splitLayers(spec: HeroSpec, cut: ProductCut, backdrop: String): List<ImageLayer> {
        val window = frame.box(spec.box)
        if (window.width <= 0.0 || window.height <= 0.0) abort(
            "hero",
            "the hero window has no area at ${format.width} x ${format.height}"
        )
        // In a banner with a widened picture the window is short against its width, so the backdrop is framed on the
        // product's own height: the product then has the same room above and below it.
        val crop = if (bannerShare == null) Crop(spec.focusX, spec.focusY, spec.zoom) else Crop(spec.focusX, (cut.y + cut.height / 2.0) / max(1, cut.canvasHeight), spec.zoom)
        // In a banner with a widened picture the product stays in the outer part of the window, clear of the band
        // beside its inner edge where the devices ride.
        val room = if (bannerShare == null) Box(0.0, 0.0, frame.width, frame.height) else Box(window.x + PRODUCT_EDGE_BAND * frame.width, 0.0, window.width - PRODUCT_EDGE_BAND * frame.width, frame.height)
        val place = placeProduct(window, crop, spec.mask, cut, room)
        return listOf(
            ImageLayer(
                id = "backdrop",
                name = "Backdrop",
                slot = "backdrop",
                link = LinkField.BACKDROP,
                x = window.x,
                y = window.y,
                width = window.width,
                height = window.height,
                asset = backdrop,
                crop = crop,
                mask = spec.mask,
                stroke = spec.stroke?.let { Stroke(it.color, frame.length(it.width)) },
                tone = spec.tone
            ),
            ImageLayer(
                id = "product",
                name = "Product",
                slot = "product",
                link = LinkField.PRODUCT,
                x = place.x,
                y = place.y,
                width = place.width,
                height = place.height,
                asset = cut.asset,
                fit = ImageFit.CONTAIN,
                shadow = productShadow()
            )
        )
    }

    /** The soft shadow that sets the Product on its backdrop; the Backdrop has none. */
    private fun productShadow() = Shadow(
        PRODUCT_SHADOW_COLOR,
        0.0,
        frame.u * PRODUCT_SHADOW_DROP,
        frame.u * PRODUCT_SHADOW_BLUR,
        PRODUCT_SHADOW_OPACITY
    )

    private fun heroLayer(layout: ClassLayout): ImageLayer? {
        val spec = layout.hero ?: return null
        val asset = content.hero
        if (asset == null) {
            dropped += DroppedSlot("hero", "no hero image yet", DropKind.NO_HERO)
            return null
        }
        val box = frame.box(spec.box)
        if (box.width <= 0.0 || box.height <= 0.0) abort(
            "hero",
            "the hero window has no area at ${format.width} x ${format.height}"
        )
        return ImageLayer(
            id = "hero",
            name = "Hero",
            slot = "hero",
            link = LinkField.HERO,
            x = box.x,
            y = box.y,
            width = box.width,
            height = box.height,
            asset = asset,
            crop = Crop(spec.focusX, spec.focusY, spec.zoom),
            mask = spec.mask,
            stroke = spec.stroke?.let { Stroke(it.color, frame.length(it.width)) },
            tone = spec.tone
        )
    }

    private fun badgeLayer(spec: BadgeSpec): BadgeLayer? {
        val lines = content.badge.map { it.trim() }.filter { it.isNotEmpty() }.take(3)
        if (lines.isEmpty()) return null
        if (lines.any { it.length > 24 }) {
            dropped += DroppedSlot("badge", "a badge line is longer than 24 characters", DropKind.TOO_LONG)
            return null
        }
        // The badge carries words, so the box it covers when it is turned (the review measures it so) lies inside the
        // safe area.
        val area = frame.box(spec.box)
        val raw = if (spec.hug && spec.shape == BadgeShape.PILL) hugBox(spec, area, lines) else area
        val turnedRaw = turned(raw, spec.rotation)
        val inside = moveInside(turnedRaw, frame.safe)
        val box = Box(raw.x + inside.x - turnedRaw.x, raw.y + inside.y - turnedRaw.y, raw.width, raw.height)
        // A circle shows only its inscribed circle; other shapes fill their box, so the turned box is what they cover.
        val covered = if (spec.shape == BadgeShape.CIRCLE) box else turned(box, spec.rotation)
        if (copyBoxes.any { covered.overlaps(it, BADGE_MARGIN * frame.u) }) {
            dropped += DroppedSlot("badge", "would cover the copy", DropKind.NO_ROOM)
            return null
        }
        val size = badgeType(spec)
        val badge = BadgeLayer(
            id = "badge",
            name = "Promotional badge",
            slot = "badge",
            link = LinkField.BADGE,
            x = box.x,
            y = box.y,
            width = box.width,
            height = box.height,
            rotation = spec.rotation,
            shape = spec.shape,
            lines = lines,
            font = fontRef(spec.font, spec.weight),
            fontSize = size,
            textColor = spec.textColor,
            fill = SolidFill(spec.fill)
        )
        // The renderer sets a badge's words smaller to fit; when they do not fit even at its smallest size the badge is
        // left out (the review would warn).
        val drawn = planBadge(badge, ctx).metrics.text
        if (drawn != null && drawn.overflow) {
            dropped += DroppedSlot("badge", "too small for its words", DropKind.NO_ROOM)
            return null
        }
        return badge
    }

    /**
     * The largest type of a badge. A pill that hugs its words is button-like, so its type is held to [PILL_OF_BUTTON]
     * times the button's type in the same build, or to [PILL_OF_SUBHEADLINE] times the subheadline's when the build has
     * no button, and is as the spec says when it has neither; a round or burst badge keeps the size its spec gives.
     */
    private fun badgeType(spec: BadgeSpec): Double {
        val own = max(sizeFloors.getValue("badge"), frame.length(spec.maxSize))
        if (!(spec.hug && spec.shape == BadgeShape.PILL)) return own
        val button = layers.filterIsInstance<CtaLayer>().firstOrNull()?.fontSize?.let { it * PILL_OF_BUTTON }
        val sub = layers.filterIsInstance<TextLayer>().firstOrNull { it.slot == "subheadline" }?.fontSize?.let { it * PILL_OF_SUBHEADLINE }
        val cap = button ?: sub ?: return own
        return min(own, max(sizeFloors.getValue("badge"), cap))
    }

    /**
     * The box of a pill that hugs its words, in [area]: as high as the area gives (the height the words' size is set
     * to), but at most [HUG_HEIGHT] times the height of its words; as wide as its widest line plus the pill's padding
     * ([HUG_PADDING] of its height beyond the inner width the renderer leaves its words); and set against the side of
     * the area that is nearest the picture, or centered along an axis on which the area meets the picture (a badge that
     * lies on the photograph is centered in its area).
     */
    private fun hugBox(spec: BadgeSpec, area: Box, lines: List<String>): Box {
        val trial = BadgeLayer(
            id = "badge",
            name = "Promotional badge",
            slot = "badge",
            link = LinkField.BADGE,
            x = area.x,
            y = area.y,
            width = area.width,
            height = area.height,
            rotation = spec.rotation,
            shape = spec.shape,
            lines = lines,
            font = fontRef(spec.font, spec.weight),
            fontSize = badgeType(spec),
            textColor = spec.textColor,
            fill = SolidFill(spec.fill)
        )
        val words = planBadge(trial, ctx).metrics.text ?: return area
        if (words.overflow || words.lineWidths.isEmpty()) return area
        val height = min(area.height, HUG_HEIGHT * words.contentHeight)
        val width = min(area.width, words.lineWidths.max() + HUG_PADDING * height)
        val picture = layers
            .filterIsInstance<ImageLayer>()
            .firstOrNull { it.slot == "hero" || it.slot == "backdrop" }
            ?.let { Box(it.x, it.y, it.width, it.height) }
        fun place(start: Double, length: Double, size: Double, from: Double?, extent: Double?): Double = when {
            from == null || extent == null || (from < start + length && from + extent > start) -> start + (length - size) / 2
            from + extent <= start -> start
            else -> start + length - size
        }
        return Box(
            place(area.x, area.width, width, picture?.x, picture?.width),
            place(area.y, area.height, height, picture?.y, picture?.height),
            width,
            height
        )
    }
}

/**
 * A hugging pill is a label like the button, so its type is at most this many times the button's: a big area must not
 * make the pill the loudest type after the headline.
 */
private const val PILL_OF_BUTTON = 1.25

/** With no button in the build, a hugging pill's type is at most this many times the subheadline's. */
private const val PILL_OF_SUBHEADLINE = 1.6

/**
 * A pill that hugs its words is at most this many times as high as they are (their block, cap height of the first line
 * to the baseline of the last).
 */
private const val HUG_HEIGHT = 2.4

/**
 * The width a hugging pill has beyond its widest line, in heights of the pill: the renderer's inner box is narrower
 * than the pill by 0.55 of its height; this is the room the words have beyond that.
 */
private const val HUG_PADDING = 0.85
