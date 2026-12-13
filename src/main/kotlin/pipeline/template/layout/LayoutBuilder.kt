package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.Origin
import io.github.clacy44.creative.pipeline.document.PICTURE_WINDOW_SLOTS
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
import io.github.clacy44.creative.pipeline.format.AspectClass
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
import io.github.clacy44.creative.pipeline.render.turnedAbout
import io.github.clacy44.creative.pipeline.template.BadgeSpec
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.HeroSpec
import io.github.clacy44.creative.pipeline.template.LengthException
import io.github.clacy44.creative.pipeline.template.ShapeSpec
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.seam.SeamEchoes
import io.github.clacy44.creative.pipeline.template.layout.seam.closerAdmits
import io.github.clacy44.creative.pipeline.template.layout.seam.closerClearance
import io.github.clacy44.creative.pipeline.template.layout.seam.closerCrop
import io.github.clacy44.creative.pipeline.template.layout.seam.closerKeepIn
import io.github.clacy44.creative.pipeline.template.layout.seam.drawEchoesOnGround
import io.github.clacy44.creative.pipeline.template.layout.seam.heroCrop
import io.github.clacy44.creative.pipeline.template.layout.seam.placeMarks
import io.github.clacy44.creative.pipeline.template.layout.seam.placeSeam
import io.github.clacy44.creative.pipeline.template.product.ProductCut
import io.github.clacy44.creative.pipeline.template.product.placeProduct
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowOfLayers
import io.github.clacy44.creative.pipeline.template.product.placeProductClear
import java.awt.geom.Area as OutlineArea
import java.awt.geom.Rectangle2D
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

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
     * True for the try of a strip of a directed design whose copy would not fit under its logo (LayoutEngine.kt): a column that overlaps the logo sideways stands beside the logo and its plate, on the side of the logo it is on,
     * as the column of a strip that gives way does, whether or not the logo had to be widened.
     */
    val besideStrip: Boolean = false,
    /**
     * The share of the banner's width its picture takes, for the tries of [buildDocument] that look for a larger one
     * (BannerShare.kt); null builds the layout as the template has it.
     */
    val bannerShare: Double? = null,
    /** What a test hands to this build: the trace sink and the steps it turns off; the real ones by default ([BuildOptions]). */
    val options: BuildOptions = BuildOptions(),
    /**
     * The px from the seam's edge at which each column of words begins, for the build that gives the product room to stand across the seam
     * (SeamRoom.kt); null builds the columns as the layout has them.
     */
    val seamRoom: Double? = null,
    /**
     * True for the build of [tiltDecided] that sets the headline at an angle where the template asks for one (LayoutTiltFit.kt); false builds
     * the headline level, as every other build does.
     */
    val tiltHeadline: Boolean = false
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

    /** The px that the words' gaps were spread by ([spreadGaps]); a reading of the words' height takes it off, so that it stays the stack's. */
    var wordsSpread = 0.0

    /** The sentence that says the strip set its headline in the family's case ([STRIP_FAMILY_NOTE]); else null. */
    var stripNote: String? = null

    /** True while the headline of a strip is set without its plate ([STRIP_PLAIN_NOTE]); the accent then takes the first color that stands out. */
    var platesOff = false

    /** What a badge must not cover: the logo and the extent of each text and button actually placed. */
    val copyBoxes = mutableListOf<Box>()

    /** Where the logo was placed; a text column that overlaps it sideways starts below it. */
    var logoBox: Box? = null

    /**
     * Set with the logo when [logoTreatment] gives it a plate; [addLogoPlate] then sets a plate under it.
     */
    var logoNeedsPlate = false

    /**
     * Set with the logo of a directed design that will stand on a plate: the logo is seated with the plate's reach to spare, and the words keep the usual gap from the
     * plate and not from the logo alone (LayoutStacks.kt).
     */
    var logoPlated = false

    /** Set with the logo of a directed design that is drawn smaller so that its plate keeps its air from the frame's edges ([PLATE_FIT_NOTE]). */
    var logoFitted = false

    /** Set with the logo of a directed design whose box lies over the picture's window and that stands on a flat color it can be read on, so that no plate is drawn ([LOGO_BARE_NOTE]). */
    var logoPlateLeftOut = false

    /** Set with the logo of a directed story that stood bare where it was given and that the band seating moved onto the photograph, where it takes a plate: it is seated again with the padding of the plate ([logoLayer]). */
    var logoPlatedBySeating = false

    /**
     * Set with the logo when it is drawn in a box wider than the template's, because it would otherwise be under the
     * minimum height.
     */
    var logoWidened = false

    /** The size the headline was set at, to which the button of a strip's own column is held (LayoutStacks.kt); null until placed. */
    var headlineSize: Double? = null

    /** The sentence that says why the wash was left out, when the contrast of the copy on it decided so (seam/WashLayers.kt); else null. */
    var washNote: String? = null

    /** Where the words of a directed template end, by the id of the stack that stands below them in its columns (StackFollow.kt). */
    val followed = mutableMapOf<String, Double>()

    /** The sentence that says a swath's stroke slid along an edge of its corner (seam/CornerSlide.kt); else null. */
    var slideNote: String? = null

    /** The zoom the photograph is drawn at where its window was drawn closer on a small located product (seam/ProductCloser.kt); null where it was not. */
    var closerZoom: Double? = null

    /** The box the product of a cut-out was let stand in when it crosses the seam's edge (product/ProductBreakout.kt); null in every other build. */
    var productReach: Box? = null

    /** The sentence that says the seam's outline was left out because the product stands over most of it (OutlineUnderProduct.kt); else null. */
    var outlineNote: String? = null

    /** The sentence that says a seam's ghost was left out because the product stands over most of it (GhostUnderProduct.kt); else null. */
    var ghostNote: String? = null
    var ringNote: String? = null

    /** The echoes of the seam that lie on the photograph's side as planned, with the seam line they follow (seam/GroundEcho.kt); null where the seam draws none. */
    var seamEchoes: SeamEchoes? = null

    /** The sentences that say why a device of a seam's rider was left out whole: it could not be shown to read, or the product would cut it (DeviceStrength.kt). */
    val deviceNotes = mutableListOf<String>()

    /** Set when a word accent asked for a second face that cannot set the word, which then keeps its line's face. */
    var droppedAccentFace = false

    /** The sentence that says the headline fell on one line and its line accent stands on a word ([accentKeptOnOneLine]); else null. */
    var accentNote: String? = null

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
            // A banner the plan wrote has its words beside its logo and its photograph widened where it can be (WrittenBannerRoom.kt); the family's own banner gets the family's share.
            val written = roomyWritten()
            val roomy = if (written && shape == AspectClass.WIDE) layout.withWordsToLogoSide(frame) else layout

            val laid = if (bannerShare == null) {
                roomy
            } else {
                val buttonWidth = layout.stacks.firstNotNullOfOrNull { stack -> buttonWidthOf(stack) }

                val widened = if (written) {
                    roomy.withWrittenShare(share = bannerShare, frame = frame, shape = shape, buttonWidth = buttonWidth)
                } else {
                    layout.withBannerShare(share = bannerShare, frame = frame, shape = shape, buttonWidth = buttonWidth)
                }

                val noPicture = "this layout has no picture on the side to widen"
                widened ?: return BuildResult.Failed(failure("template", noPicture))
            }

            // A skyscraper whose window is drawn down to the first line of words (TallWindowRoom.kt); the window that cannot be drawn there fails the build, so the finish keeps the plan's own.
            val footed = options.windowFoot?.let { foot -> laid.withWindowFoot(foot, frame) ?: return BuildResult.Failed(failure("template", "the window cannot be drawn down to this foot")) } ?: laid

            // A strip that gives way lays its parts side by side: the words reach the button (StripYield.kt).
            val reached = options.stripYield.buttonStart?.let { footed.withWordsToButton(frame, it) } ?: footed

            BuildResult.Built(build(reached))
        } catch (e: LayoutAbort) {
            BuildResult.Failed(e.failure)
        } catch (e: LengthException) {
            BuildResult.Failed(failure("template", e.message ?: "a length in the template is not valid"))
        } catch (_: IllegalArgumentException) {
            BuildResult.Failed(failure("template", "a box in the layout cannot be placed at this size"))
        }
    }

    /**
     * Places what the picture's crop must stay clear of, in the order [build] does: the logo, the text columns and the
     * badge (what [heroCrop] reads the badge from).
     */
    fun placeCopy(layout: ClassLayout) {
        layers += logoLayer(layout.logo)

        accountForSlotsWithoutPlace(layout)
        // In a directed template the stacks of words come first, so that what follows them can stand under them (StackFollow.kt).
        val ordered = if (template.directed) layout.stacks.sortedBy { stack -> if (stack.items.any { it.slot == "headline" }) 0 else 1 } else layout.stacks

        ordered.forEach { layers += stackLayers(it, layout) }
        keepLegalApartFromButton()
        layout.badge?.let { badgeLayer(it) }?.let { layers += it }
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
        val aboveHero = layout.shapes.filter { it.aboveHero }
        val beneath = fadesBeneathProduct(layout, aboveHero)
        val productAt = layers.indexOfFirst { it is Layer.Image && it.slot == "product" }
        // The scrim of a full photograph lies between the Backdrop and the Product, so that the product stands over it and is never tinted by it.
        beneath.forEachIndexed { index, spec -> layers.add(productAt + index, shapeLayer(spec)) }
        val picturesEnd = layers.size
        // Where the picture is a Backdrop and a Product (a cut-out) the seam's wedge and riders lie between the two, so that the
        // product stands over the bands; with a single photograph they lie right after it.
        val seamAt = layers.indexOfFirst { it is Layer.Image && it.slot == "product" }.takeIf { it >= 0 } ?: picturesEnd
        (aboveHero - beneath.toSet()).forEach { layers += shapeLayer(it) }
        placeCopy(layout)
        val marksAt = placeSeam(layout, seamAt, picturesEnd)

        addLogoPlate(layout)
        placeProductClear()
        placeMarks(layout, marksAt)
        dropOutlineStrips()
        dropOutlinesUnderProduct()
        dropGhostsUnderProduct()
        dropMarksOnWords()
        dropMarksOnProduct()
        drawEchoesOnGround()
        dropRidersOnStoryCopy()
        holdDeviceStrength()
        paintOneColor()
        dropBannerDevices()
        drawCloser(layout)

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
                legalRequired = content.legalRequired,
                accentFaceDropped = droppedAccentFace,
                washNote = washNote,
                wordsSpread = wordsSpread,
                stripNote = stripNote,
                productReach = productReach,
                slideNote = slideNote,
                outlineNote = outlineNote,
                ghostNote = ghostNote,
                ringNote = ringNote,
                deviceNote = deviceNotes.distinct().joinToString(" ").ifEmpty { null },
                plateNote = if (logoFitted) PLATE_FIT_NOTE else null,
                logoNote = if (logoPlateLeftOut) LOGO_BARE_NOTE else null,
                accentNote = accentNote,
                closerZoom = closerZoom,
                heroSubject = content.heroSubject
            )
        )
    }

    /**
     * The last step of a build: a located product that is small in the photograph's window is drawn closer ([closerCrop]), now that everything over the picture is final. The window is read from the layers as they
     * stand, the geometry the picture rules measure with, so the crop chosen is clean in the same way the template's own crop was and no finding is made or lost by it.
     */
    private fun drawCloser(layout: ClassLayout) {
        val spec = layout.hero ?: return
        val subject = content.heroSubject ?: return

        if (!closerAdmits(options, template, format, spec, content))
            return

        val at = layers.indexOfFirst { it is Layer.Image && it.slot in PICTURE_WINDOW_SLOTS && it.visible }

        if (at < 0)
            return

        val hero = layers[at] as Layer.Image
        val window = heroWindowOfLayers(layers, aspectClassOf(format), "", Box(x = 0.0, y = 0.0, width = frame.width, height = frame.height)) ?: return
        val crop = closerCrop(window, subject, hero.crop, closerClearance(format, frame.u), options.counts, closerKeepIn(format, frame.u)) ?: return

        layers[at] = hero.copy(crop = crop)
        closerZoom = crop.zoom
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
            layers.filter { it is Layer.Text || it is Layer.Cta }.map { turnedAbout(measureLayer(it, renderContext).bounds, it) }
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
    internal fun meets(layer: Layer.Shape, box: Box): Boolean {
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
            outerPartOf(window)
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
            crop = heroCrop(spec, layout),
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
        val isSeal = template.directed && (spec.shape == BadgeShape.CIRCLE || spec.shape == BadgeShape.BURST)
        val area = frame.box(spec.box).let { if (isSeal) sealBox(it, frame) else it }
        val raw = if (spec.hug && spec.shape == BadgeShape.PILL) hugBox(spec, area, lines) else area
        val turnedRaw = turned(raw, spec.rotation)
        val inside = moveInside(turnedRaw, if (inBands()) betweenBands(0.0) else frame.safe)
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

        // In a directed plan a badge whose words are set under the least size the layout keeps its type at is left out, as
        // the sheets read it: such words cannot be read.
        val least = sizeFloors.getValue("badge")

        if (template.directed && drawn != null && drawn.fontSize < least - BADGE_SIZE_TOLERANCE) {
            val set = "%.1f".format(Locale.ROOT, drawn.fontSize)
            val reason = "its words would be set at $set px, under the ${least.roundToInt()} px they are read at"
            dropped += DroppedSlot("badge", reason, DropKind.NO_ROOM)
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

/** How far under the badge's least size its drawn words may be and still count as at it: the rounding of the drawing. */
private const val BADGE_SIZE_TOLERANCE = 0.01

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
