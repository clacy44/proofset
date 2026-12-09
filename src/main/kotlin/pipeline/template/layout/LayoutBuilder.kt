package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.Origin
import io.github.clacy44.creative.pipeline.document.SqueezedSlot
import io.github.clacy44.creative.pipeline.document.style.BadgeShape
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.ImageFit
import io.github.clacy44.creative.pipeline.document.style.LinkField
import io.github.clacy44.creative.pipeline.document.style.Shadow
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.Stroke
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.defaultSafeArea
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.brandedWeight
import io.github.clacy44.creative.pipeline.render.draw.planBadge
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.BadgeSpec
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.HeroSpec
import io.github.clacy44.creative.pipeline.template.LengthException
import io.github.clacy44.creative.pipeline.template.ShapeSpec
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.product.ProductCut
import io.github.clacy44.creative.pipeline.template.product.placeProduct
import io.github.clacy44.creative.pipeline.template.product.placeProductClear
import java.awt.geom.Area as OutlineArea
import java.awt.geom.Rectangle2D
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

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
    val renderContext = RenderContext(
        tokens = tokens,
        fonts = fonts,
        images = { null },
        locale = Locale.forLanguageTag(content.locale)
    )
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
    fun fontRef(family: String, weight: Int): FontRef {
        val branded = brandedWeight(
            family = family,
            templateWeight = weight,
            tokens = tokens,
            fonts = renderContext.fonts
        )

        return FontRef(family, branded)
    }

    fun failure(slot: String, reason: String, needed: Double? = null, available: Double? = null) =
        LayoutFailure(
            templateId = template.id,
            formatId = format.id,
            productId = content.productId,
            locale = content.locale,
            slot = slot,
            reason = reason,
            neededPx = needed,
            availablePx = available
        )

    fun abort(slot: String, reason: String, needed: Double? = null, available: Double? = null): Nothing =
        throw LayoutAbort(failure(slot, reason, needed, available))

    /** The layout of this builder's creative, or the reason it does not fit. */
    fun run(): BuildResult {
        val shape = aspectClassOf(format.width, format.height)
        val noLayout = "template \"${template.id}\" has no layout for ${shape.name.lowercase()} formats"
        val layout = template.layouts[shape] ?: return BuildResult.Failed(failure("template", noLayout))

        return try {
            val laid = if (bannerShare == null) {
                layout
            } else {
                val buttonWidth = layout.stacks.firstNotNullOfOrNull { stack -> buttonWidthOf(stack) }
                val widened = layout.withBannerShare(
                    share = bannerShare,
                    frame = frame,
                    shape = shape,
                    buttonWidth = buttonWidth
                )
                val noPicture = "this layout has no picture on the right to widen"
                widened ?: return BuildResult.Failed(failure("template", noPicture))
            }

            BuildResult.Built(build(laid))
        } catch (e: LayoutAbort) {
            BuildResult.Failed(e.failure)
        } catch (e: LengthException) {
            BuildResult.Failed(failure("template", e.message ?: "a length in the template is not valid"))
        } catch (_: IllegalArgumentException) {
            BuildResult.Failed(failure("template", "a box in the layout cannot be placed at this size"))
        }
    }

    fun build(layout: ClassLayout): CreativeDocument {
        layers += Layer.Shape(
            id = "background",
            name = "Background",
            slot = "background",
            x = 0.0,
            y = 0.0,
            width = frame.width,
            height = frame.height,
            shape = ShapeKind.RECT,
            fill = Fill.Solid(layout.background)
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

        val safeArea = format.safeArea ?: defaultSafeArea(format.width, format.height)
        val insets = Insets(
            top = safeArea.top,
            right = safeArea.right,
            bottom = safeArea.bottom,
            left = safeArea.left
        )

        return CreativeDocument(
            artboard = Artboard(
                width = format.width,
                height = format.height,
                background = null,
                safeArea = insets
            ),
            layers = layers,
            origin = Origin(
                templateId = template.id,
                formatId = format.id,
                productId = content.productId,
                locale = content.locale,
                dropped = dropped.toList(),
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
        if (layers.none { it is Layer.Shape && isBannerSlot(it.slot) })
            return

        val room = CLEARANCE * frame.u

        // With a larger picture the copy is also held to its ink, which a brush script reaches past its line box with.
        val ink = if (bannerShare == null) {
            emptyList()
        } else {
            layers.filter { it is Layer.Text || it is Layer.Cta }.map { measureLayer(it, renderContext).bounds }
        }

        val others = buildList {
            addAll(this@LayoutBuilder.copyBoxes)
            addAll(ink)
            this@LayoutBuilder.layers.mapNotNullTo(this) { layer ->
                when (layer) {
                    is Layer.Badge -> {
                        val badgeBox = Box(
                            x = layer.x,
                            y = layer.y,
                            width = layer.width,
                            height = layer.height
                        )
                        turned(badgeBox, layer.rotation)
                    }
                    is Layer.Image if layer.slot == "product" -> Box(
                        x = layer.x,
                        y = layer.y,
                        width = layer.width,
                        height = layer.height
                    )
                    is Layer.Shape if layer.slot == "logo-plate" -> Box(
                        x = layer.x,
                        y = layer.y,
                        width = layer.width,
                        height = layer.height
                    )
                    else -> null
                }
            }
        }
        val grown = others.map {
            Box(
                x = it.x - room,
                y = it.y - room,
                width = it.width + 2 * room,
                height = it.height + 2 * room
            )
        }
        layers.removeAll { layer ->
            layer is Layer.Shape && isBannerSlot(layer.slot) && grown.any { meets(layer, it) }
        }
    }

    /** Whether the outline of [layer] shares any area with [box]. */
    private fun meets(layer: Layer.Shape, box: Box): Boolean {
        val layerBox = Box(
            x = layer.x,
            y = layer.y,
            width = layer.width,
            height = layer.height
        )
        val outline = shapePath(
            kind = layer.shape,
            box = layerBox,
            cornerRadius = layer.cornerRadius,
            points = layer.points
        )

        if (!outline.bounds2D.intersects(box.x, box.y, box.width, box.height))
            return false

        val shared = OutlineArea(outline)
        shared.intersect(OutlineArea(Rectangle2D.Double(box.x, box.y, box.width, box.height)))

        return !shared.isEmpty
    }

    private fun shapeLayer(spec: ShapeSpec): Layer.Shape {
        val box = frame.box(spec.box)

        if (box.width <= 0.0 || box.height <= 0.0)
            abort(spec.slot, "the decoration \"${spec.slot}\" has no area at ${format.width} x ${format.height}")

        return Layer.Shape(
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
            fill = spec.fill?.let { it.color?.let { color -> Fill.Solid(color) } ?: it.gradient },
            stroke = spec.stroke?.let { Stroke(it.color, frame.length(it.width)) }
        )
    }

    /**
     * The picture layers of the hero's place: the Backdrop and the Product when the content holds both, else the hero
     * as always.
     */
    private fun pictureLayers(layout: ClassLayout): List<Layer.Image> {
        val spec = layout.hero ?: return emptyList()
        val cut = content.product
        val backdrop = content.backdrop

        return if (cut != null && backdrop != null) {
            splitLayers(spec, cut, backdrop)
        } else {
            listOfNotNull(heroLayer(layout))
        }
    }

    /**
     * The template's window holding the backdrop, with the product alone directly above it, placed where it stood in
     * its picture (see [placeProduct]).
     */
    private fun splitLayers(spec: HeroSpec, cut: ProductCut, backdrop: String): List<Layer.Image> {
        val window = frame.box(spec.box)

        if (window.width <= 0.0 || window.height <= 0.0)
            abort("hero", "the hero window has no area at ${format.width} x ${format.height}")

        // In a banner with a widened picture the window is short against its width, so the backdrop is framed on the
        // product's own height: the product then has the same room above and below it.
        val crop = if (bannerShare == null) {
            Crop(spec.focusX, spec.focusY, spec.zoom)
        } else {
            Crop(spec.focusX, (cut.y + cut.height / 2.0) / max(1, cut.canvasHeight), spec.zoom)
        }

        // In a banner with a widened picture the product stays in the outer part of the window, clear of the band
        // beside its inner edge where the devices ride.
        val room = if (bannerShare == null) {
            Box(
                x = 0.0,
                y = 0.0,
                width = frame.width,
                height = frame.height
            )
        } else {
            Box(
                x = window.x + PRODUCT_EDGE_BAND * frame.width,
                y = 0.0,
                width = window.width - PRODUCT_EDGE_BAND * frame.width,
                height = frame.height
            )
        }

        val place = placeProduct(
            window = window,
            crop = crop,
            mask = spec.mask,
            cut = cut,
            artboard = room
        )

        return listOf(
            Layer.Image(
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
            Layer.Image(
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
        color = PRODUCT_SHADOW_COLOR,
        dx = 0.0,
        dy = frame.u * PRODUCT_SHADOW_DROP,
        blur = frame.u * PRODUCT_SHADOW_BLUR,
        opacity = PRODUCT_SHADOW_OPACITY
    )

    private fun heroLayer(layout: ClassLayout): Layer.Image? {
        val spec = layout.hero ?: return null
        val asset = content.hero

        if (asset == null) {
            dropped += DroppedSlot("hero", "no hero image yet", DropKind.NO_HERO)
            return null
        }

        val box = frame.box(spec.box)

        if (box.width <= 0.0 || box.height <= 0.0)
            abort("hero", "the hero window has no area at ${format.width} x ${format.height}")

        return Layer.Image(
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

    private fun badgeLayer(spec: BadgeSpec): Layer.Badge? {
        val lines = content.badge.map { it.trim() }.filter { it.isNotEmpty() }.take(3)

        if (lines.isEmpty())
            return null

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
        val box = Box(
            x = raw.x + inside.x - turnedRaw.x,
            y = raw.y + inside.y - turnedRaw.y,
            width = raw.width,
            height = raw.height
        )

        // A circle shows only its inscribed circle; other shapes fill their box, so the turned box is what they cover.
        val covered = if (spec.shape == BadgeShape.CIRCLE) box else turned(box, spec.rotation)

        if (copyBoxes.any { covered.overlaps(it, BADGE_MARGIN * frame.u) }) {
            dropped += DroppedSlot("badge", "would cover the copy", DropKind.NO_ROOM)
            return null
        }

        val size = badgeType(spec)
        val badge = Layer.Badge(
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
            fill = Fill.Solid(spec.fill)
        )

        // The renderer sets a badge's words smaller to fit; when they do not fit even at its smallest size the badge is
        // left out (the review would warn).
        val drawn = planBadge(badge, renderContext).metrics.text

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

        if (!(spec.hug && spec.shape == BadgeShape.PILL))
            return own

        val button = layers
            .filterIsInstance<Layer.Cta>()
            .firstOrNull()
            ?.fontSize
            ?.let { it * PILL_OF_BUTTON }
        val sub = layers
            .filterIsInstance<Layer.Text>()
            .firstOrNull { it.slot == "subheadline" }
            ?.fontSize
            ?.let { it * PILL_OF_SUBHEADLINE }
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
        val trial = Layer.Badge(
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
            fill = Fill.Solid(spec.fill)
        )
        val words = planBadge(trial, renderContext).metrics.text ?: return area

        if (words.overflow || words.lineWidths.isEmpty())
            return area

        val height = min(area.height, HUG_HEIGHT * words.contentHeight)
        val width = min(area.width, words.lineWidths.max() + HUG_PADDING * height)
        val picture = layers
            .filterIsInstance<Layer.Image>()
            .firstOrNull { it.slot == "hero" || it.slot == "backdrop" }
            ?.let {
                Box(
                    x = it.x,
                    y = it.y,
                    width = it.width,
                    height = it.height
                )
            }

        fun place(start: Double, length: Double, size: Double, from: Double?, extent: Double?): Double = when {
            from == null || extent == null || (from < start + length && from + extent > start) -> {
                start + (length - size) / 2
            }
            from + extent <= start -> start
            else -> start + length - size
        }

        val x = place(
            start = area.x,
            length = area.width,
            size = width,
            from = picture?.x,
            extent = picture?.width
        )
        val y = place(
            start = area.y,
            length = area.height,
            size = height,
            from = picture?.y,
            extent = picture?.height
        )

        return Box(x, y, width, height)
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
