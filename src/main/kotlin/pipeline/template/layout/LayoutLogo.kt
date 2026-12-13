package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.PICTURE_WINDOW_SLOTS
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.LinkField
import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.render.logo.LogoInk
import io.github.clacy44.creative.pipeline.render.logo.MIN_SEEN_SHARE
import io.github.clacy44.creative.pipeline.render.logo.flatGroundsUnder
import io.github.clacy44.creative.pipeline.render.logo.isReadable
import io.github.clacy44.creative.pipeline.render.logo.seenShare
import io.github.clacy44.creative.pipeline.render.logo.worstSeenShare
import io.github.clacy44.creative.pipeline.template.Anchor
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.ClassLayout
import java.awt.Color
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The smallest height a logo is drawn at; a layout that cannot give the logo this much is refused. */
private const val MIN_LOGO_HEIGHT = 16.0

/**
 * The plate behind a logo that cannot be read: its margin round the logo as a share of the logo's height, and at least
 * this many pixels.
 */
private const val PLATE_PAD_X = 0.45

/** How far the plate under [logo] reaches past the logo's box to each side, in px: the room a strip that gives way keeps for it beside the words. */
internal fun plateReach(logo: Box): Double = maxOf(PLATE_PAD_X * logo.height, PLATE_MIN_PAD)

/** How far the plate under [logo] reaches past the logo's box above and below it, in px. */
internal fun platePadY(logo: Box): Double = maxOf(PLATE_PAD_Y * logo.height, PLATE_MIN_PAD)

private const val PLATE_PAD_Y = 0.3
private const val PLATE_MIN_PAD = 2.0

/** The plate's corner radius as a share of its height, for a template that has no button to take its corners from. */
private const val PLATE_FALLBACK_RADIUS = 0.2

/** How far, in pixels, a plate stays from the copy beside it when it can. */
private const val PLATE_CLEARANCE = 2.0

/**
 * The least a directed design's plate keeps from each edge of the frame, in px, and as a share of the frame's short side; the larger of the two stands (4 px at every
 * banner and skyscraper, 21.6 px at the story). [platesClamped] holds the plate to it.
 */
private const val PLATE_EDGE_FLOOR_PX = 4.0
private const val PLATE_EDGE_FLOOR_SHARE = 0.02

/** The least a directed design's plate keeps from an edge of a frame whose short side is [short], in px. */
internal fun plateEdgeFloor(short: Double): Double = max(PLATE_EDGE_FLOOR_PX, PLATE_EDGE_FLOOR_SHARE * short)

/**
 * The air a plate with its ring keeps from every edge of a frame that has no bands of its own: at least this many pixels, and this share of the frame's short side,
 * and the plate is at most [PLATE_WIDTH_SHARE] of the frame's width.
 */
private const val PLATE_AIR_PX = 6.0
private const val PLATE_AIR_SHARE = 0.05
private const val PLATE_WIDTH_SHARE = 0.86

/** The most air a plate is asked to keep from an edge, in px: the air is for narrow frames, and a large frame asks no more than this. */
private const val PLATE_AIR_MAX_PX = 24.0

/** The air a plate keeps from each edge of a frame whose short side is [short], in px: [PLATE_AIR_SHARE] of it, at least [PLATE_AIR_PX] and at most [PLATE_AIR_MAX_PX]. */
internal fun plateAirFloor(short: Double): Double = min(PLATE_AIR_MAX_PX, max(PLATE_AIR_PX, PLATE_AIR_SHARE * short))

/** The widest a plate may be in a frame [width] px wide, in px. */
internal fun plateWidthLimit(width: Double): Double = PLATE_WIDTH_SHARE * width

/** The sentence that says the logo was drawn smaller so that its plate keeps its air from the frame's edges. */
internal const val PLATE_FIT_NOTE = "The logo is drawn smaller so that its plate keeps its air from the frame's edges."

/**
 * The id and the slot of the plate layer; it is drawn directly under the logo, and the artboard's other layers keep
 * their order.
 */
private const val PLATE_ID = "logo-plate"

/** The brand colors a plate may be, tried in this order; the first the logo is best seen on wins. */
private val plateColors = listOf("brand:surface", "brand:ink")

/**
 * The variants tried, in this order, when the logo cannot be read on its ground; the logo's own variant is left out.
 */
private val contrastVariants = listOf(
    LogoVariant.LIGHT,
    LogoVariant.DARK,
    LogoVariant.SECONDARY,
    LogoVariant.PRIMARY,
    LogoVariant.MARK
)

/** A logo variant and the box the layout gives it. */
private data class LogoPlace(
    val variant: LogoVariant,
    val box: Box,
    val widened: Boolean = false,
    val mirrored: Boolean = false
)

/**
 * The logo layer. The logo is the brand's primary variant, unless it would be under [MIN_LOGO_HEIGHT] tall (then the
 * mark variant when the kit has one, else the same variant in a wider box) or cannot be read on the flat ground under
 * it (then the variant that can be read, else the same logo on a plate, which [addLogoPlate] sets under it once the
 * copy has its place). The copy keeps clear of the logo's own box. A logo that cannot be given [MIN_LOGO_HEIGHT] px
 * inside the safe area aborts the layout. A widened logo grows sideways to the edge of its column, so the copy is kept
 * off a box grown by [SIDE_CLEARANCE] on both sides, which holds the spacing rule of the overlap check; the layer and
 * the plate keep the logo's own box.
 */
internal fun LayoutBuilder.logoLayer(spec: BoxSpec): Layer.Logo {
    val first = floorPlace(spec)
    val chosen = if (readableOnGround(first)) first else readableVariant(spec, first) ?: first

    // In a directed design a logo that will stand on a plate is seated inward by the padding the plate lacks at the frame's edge where the build asks for the room
    // ([BuildOptions.plateRoom]), and the words keep their gap from the plate where it asks for that ([BuildOptions.plateGap]); see [platesDecided].
    val platedFirst = template.directed && treatmentOf(chosen.variant, chosen.box, layers) == LogoTreatment.PLATE
    val fitted = if (platedFirst && !inBands()) withPlateFit(spec, chosen) else chosen
    logoFitted = fitted.box.height < chosen.box.height - FLOOR_TOLERANCE
    // In a story the logo is seated between the bands whatever else the build asks for: the room the plate lacks at the frame's edge is made first, and the band room after it, so that a trial of the finishing build
    // never sets the plate back over a band's line. The seating may move a logo that stood bare onto the photograph, where it takes a plate: the plate is then decided where the logo stands after the first seating, and the logo is seated again
    // with the padding the plate needs, so that the plate lies between the bands too.
    val seated = if (inBands()) withBandRoom(if (platedFirst && options.plateRoom) withPlateRoom(fitted) else fitted, platedFirst) else null
    val platedNow = inBands() && !platedFirst && seated != null && treatmentOf(seated.variant, seated.box, layers) == LogoTreatment.PLATE
    val plated = platedFirst || platedNow
    logoPlatedBySeating = platedNow

    val seatedPlace = when {
        seated != null && platedNow -> withBandRoom(if (options.plateRoom) withPlateRoom(fitted) else fitted, true)
        seated != null -> seated
        plated && options.plateRoom -> withPlateRoom(fitted)
        else -> fitted
    }

    val place = if (inBands() && treatmentOf(seatedPlace.variant, seatedPlace.box, layers) == LogoTreatment.PLATE) clearOfProduct(spec, seatedPlace) else seatedPlace
    logoNeedsPlate = treatmentOf(place.variant, place.box, layers) == LogoTreatment.PLATE
    logoPlateLeftOut = template.directed && overPicture(place.box) && !logoNeedsPlate
    logoPlated = plated && options.plateGap
    logoWidened = place.widened

    val keepOut = if (place.widened) {
        Box(
            x = place.box.x - SIDE_CLEARANCE * frame.u,
            y = place.box.y,
            width = place.box.width + 2 * SIDE_CLEARANCE * frame.u,
            height = place.box.height
        )
    } else {
        place.box
    }

    copyBoxes += keepOut
    logoBox = keepOut

    val align = when (if (place.mirrored) mirroredAnchor(spec.anchor) else spec.anchor) {
        Anchor.TOP_LEFT, Anchor.LEFT, Anchor.BOTTOM_LEFT -> HAlign.LEFT
        Anchor.TOP_RIGHT, Anchor.RIGHT, Anchor.BOTTOM_RIGHT -> HAlign.RIGHT
        else -> HAlign.CENTER
    }

    return Layer.Logo(
        id = "logo",
        name = "Logo lockup",
        slot = "logo",
        link = LinkField.LOGO,
        x = place.box.x,
        y = place.box.y,
        width = place.box.width,
        height = place.box.height,
        variant = place.variant,
        align = align
    )
}

/** The anchor on the other side of the frame: the top left corner for the top right one and the other way round, the same anchor where it names no top corner. */
private fun mirroredAnchor(anchor: Anchor): Anchor = when (anchor) {
    Anchor.TOP_LEFT -> Anchor.TOP_RIGHT
    Anchor.TOP_RIGHT -> Anchor.TOP_LEFT
    else -> anchor
}

/** One size smaller, as the engine's small logo is of a regular one. */
private const val SMALLER_LOGO = 0.8

/** The distance between two boxes, 0 where they touch or overlap. */
private fun gapBetween(a: Box, b: Box): Double {
    val dx = max(0.0, max(a.x - (b.x + b.width), b.x - (a.x + a.width)))
    val dy = max(0.0, max(a.y - (b.y + b.height), b.y - (a.y + a.height)))

    return hypot(dx, dy)
}

/** The gap the plate of a logo keeps from the product in a story: what the words keep from the plate, the larger of [LOGO_GAP] of the short side and [LOGO_WORDS_GAP_FLOOR_PX]. */
private fun LayoutBuilder.productGap(): Double = max(LOGO_GAP * min(format.width, format.height), LOGO_WORDS_GAP_FLOOR_PX)

/** Whether the plate round [box], with all the padding it wants, stands nearer [product] than [productGap]. */
private fun LayoutBuilder.plateNearProduct(box: Box, product: Box): Boolean {
    val padX = plateReach(box)
    val padY = platePadY(box)

    return gapBetween(Box(box.x - padX, box.y - padY, box.width + 2 * padX, box.height + 2 * padY), product) < productGap()
}

/** [place] seated between the bands again with the padding of a plate, as the band seating does for a logo that takes one. */
private fun LayoutBuilder.seatedAgain(place: LogoPlace): LogoPlace = withBandRoom(if (options.plateRoom) withPlateRoom(place) else place, true)

/** [place] drawn at [scale] of its size, keeping the corner of its anchor. */
private fun smaller(place: LogoPlace, anchor: Anchor, scale: Double): LogoPlace {
    val box = place.box
    val width = box.width * scale
    val height = box.height * scale

    val x = when (anchor) {
        Anchor.TOP_LEFT, Anchor.LEFT, Anchor.BOTTOM_LEFT -> box.x
        Anchor.TOP_RIGHT, Anchor.RIGHT, Anchor.BOTTOM_RIGHT -> box.x + box.width - width
        else -> box.x + (box.width - width) / 2
    }

    return LogoPlace(place.variant, Box(x, box.y, width, height), place.widened, place.mirrored)
}

/**
 * [place], the seat of a logo that takes a plate in a story, where the plate stands nearer the located product than the words keep from the plate, moved by the logo's own means in this
 * order: to the other top corner of the box between the bands, then drawn one size smaller at a time down to its least height at its own corner, each seated between the bands with the padding of its
 * plate; the first seat where the plate keeps the gap is taken. Where none does, [place] stands and the plate's padding is cut back on the product's side ([plateBox]). The product is never moved
 * or covered for the logo.
 */
private fun LayoutBuilder.clearOfProduct(spec: BoxSpec, place: LogoPlace): LogoPlace {
    val product = productBox() ?: return place

    if (!plateNearProduct(place.box, product))
        return place

    if (spec.anchor == Anchor.TOP_LEFT || spec.anchor == Anchor.TOP_RIGHT) {
        val safe = frame.safe
        val across = Box(2 * safe.x + safe.width - place.box.x - place.box.width, place.box.y, place.box.width, place.box.height)
        val other = seatedAgain(LogoPlace(place.variant, across, place.widened, !place.mirrored))

        if (!plateNearProduct(other.box, product))
            return other
    }

    if (place.widened)
        return place

    var scale = SMALLER_LOGO

    while (place.box.height * scale >= MIN_LOGO_HEIGHT - FLOOR_TOLERANCE) {
        val reduced = seatedAgain(smaller(place, if (place.mirrored) mirroredAnchor(spec.anchor) else spec.anchor, scale))

        if (!plateNearProduct(reduced.box, product))
            return reduced

        scale *= SMALLER_LOGO
    }

    return place
}

/**
 * [place] seated inward from the frame's edges so that the plate round the logo keeps its whole padding (along the frame's width only its least padding where [BuildOptions.seatAcross] is not set) and the
 * [plateEdgeFloor] from each edge (as far as the frame leaves room): a logo that stands nearer an edge than that is moved by what is missing, and one that stands as far in already is not moved.
 */
private fun LayoutBuilder.withPlateRoom(place: LogoPlace): LogoPlace {
    val box = place.box
    val edge = if (inBands()) plateEdgeFloor(frame.u) else plateAirFloor(frame.u)
    val padX = if (options.seatAcross) plateReach(box) else leastPlateReach(box)
    val roomX = min(padX + edge, max(0.0, (frame.width - box.width) / 2))
    val roomY = min(platePadY(box) + edge, max(0.0, (frame.height - box.height) / 2))
    val area = Box(
        x = roomX,
        y = roomY,
        width = frame.width - 2 * roomX,
        height = frame.height - 2 * roomY
    )

    return place.copy(box = moveInside(box, area))
}

/**
 * [place], the logo of a design that will stand on a plate, drawn smaller where the plate round it would be wider than [plateWidthLimit] or would stand nearer an edge
 * than [plateAirFloor] (or taller than the frame leaves room for): the largest height at which the plate fits, never under the smallest height the logo's floor allows, so that
 * where even that does not fit the plate's padding is cut (the finishing build) before the logo is. A widened logo is already at its floor and is not drawn smaller. The logo keeps the
 * edge or the middle its anchor names.
 */
private fun LayoutBuilder.withPlateFit(spec: BoxSpec, place: LogoPlace): LogoPlace {
    val box = place.box

    if (box.height <= 0.0 || box.width >= frame.width - 2 * plateAirFloor(frame.u))
        return place

    val air = plateAirFloor(frame.u)
    val inside = Box(air, air, frame.width - 2 * air, frame.height - 2 * air)

    // A widened logo is already at its floor and is not drawn smaller, but it is seated inward like any other, so that its plate keeps its air from the frame's edges.
    if (place.widened)
        return LogoPlace(place.variant, moveInside(box, inside), true)

    val aspect = box.width / box.height
    val across = min(plateWidthLimit(frame.width), frame.width - 2 * air)
    val largest = min(across / (aspect + 2 * PLATE_PAD_X), inside.height / (1 + 2 * PLATE_PAD_Y))
    val height = max(largest, MIN_LOGO_HEIGHT)

    if (height >= box.height - FLOOR_TOLERANCE)
        return LogoPlace(place.variant, moveInside(box, inside), place.widened)

    val width = aspect * height

    val x = when (spec.anchor) {
        Anchor.TOP_LEFT, Anchor.LEFT, Anchor.BOTTOM_LEFT -> box.x
        Anchor.TOP_RIGHT, Anchor.RIGHT, Anchor.BOTTOM_RIGHT -> box.x + box.width - width
        else -> box.x + (box.width - width) / 2
    }

    val y = when (spec.anchor) {
        Anchor.TOP_LEFT, Anchor.TOP, Anchor.TOP_RIGHT -> box.y
        Anchor.BOTTOM_LEFT, Anchor.BOTTOM, Anchor.BOTTOM_RIGHT -> box.y + box.height - height
        else -> box.y + (box.height - height) / 2
    }

    return LogoPlace(place.variant, moveInside(Box(x, y, width, height), inside), place.widened)
}

/**
 * Whether this build is a directed story, a frame whose own safe area is the band-free zone between the heads of the apps' chrome at the top and at the foot: the logo with its
 * plate, and the badge, stand wholly inside it with the [plateEdgeFloor] to each band's line.
 */
internal fun LayoutBuilder.inBands(): Boolean = template.directed && format.safeArea != null

/** The area between the bands inset by the [plateEdgeFloor] and by [pad] px: the room the logo and its plate have, from the band at the head to the band at the foot. */
internal fun LayoutBuilder.betweenBands(pad: Double): Box {
    val safe = frame.safe
    val inset = plateEdgeFloor(frame.u) + pad

    return Box(safe.x, safe.y + inset, safe.width, safe.height - 2 * inset)
}

/**
 * [place] seated between the bands of a story with the padding of its plate (when it will have one) and the floor to each band's line to spare, as far as the frame leaves
 * room: the box of the logo and the plate round it stand wholly between the bands. A logo already that far in is not moved. The place is decided here, in the build every reader of
 * a story reads (the story's law reads the plate's box from it), and not in the finish.
 */
private fun LayoutBuilder.withBandRoom(place: LogoPlace, plated: Boolean): LogoPlace {
    val box = place.box
    val pad = if (plated) platePadY(box) else 0.0
    val room = min(plateEdgeFloor(frame.u) + pad, max(0.0, (frame.safe.height - box.height) / 2))
    val area = Box(frame.safe.x, frame.safe.y + room, frame.safe.width, frame.safe.height - 2 * room)

    return place.copy(box = moveInside(box, area))
}

/** The width over the height of the kit's [variant], falling back to the primary logo's, else square. */
private fun LayoutBuilder.aspectOf(variant: LogoVariant): Double {
    val own = tokens.logoAspects[variant]
    return own ?: tokens.logoAspects[LogoVariant.PRIMARY] ?: 1.0
}

/**
 * The box the template gives the logo of [variant]: its own shape inside the template's box, moved into the safe area.
 */
private fun LayoutBuilder.boxOf(spec: BoxSpec, variant: LogoVariant): Box {
    val aspect = aspectOf(variant)

    return moveInside(
        box = frame.box(spec, aspect),
        area = frame.safe,
        aspect = aspect,
        anchor = spec.anchor
    )
}

/**
 * The anchor of a box whose logo is raised: the middle row of anchors becomes the top row, so the logo sits against the
 * top of its box.
 */
private fun raised(anchor: Anchor): Anchor = when (anchor) {
    Anchor.LEFT -> Anchor.TOP_LEFT
    Anchor.CENTER -> Anchor.TOP
    Anchor.RIGHT -> Anchor.TOP_RIGHT
    else -> anchor
}

/**
 * The template's box grown, from the side its anchor names, until the logo of [variant] in it is [MIN_LOGO_HEIGHT]
 * tall, then moved into the safe area; null when the logo cannot be that tall inside the safe area. With
 * [raiseWidenedLogo] set it is grown from the top, so the copy beside a wide logo keeps the height under it.
 */
private fun LayoutBuilder.widenedBox(spec: BoxSpec, variant: LogoVariant): Box? {
    val anchor = if (raiseWidenedLogo) raised(spec.anchor) else spec.anchor
    val aspect = aspectOf(variant)
    val raw = frame.box(spec, aspect = null)

    val width = max(raw.width, MIN_LOGO_HEIGHT * aspect)
    val height = max(raw.height, MIN_LOGO_HEIGHT)

    val x = when (anchor) {
        Anchor.TOP_LEFT, Anchor.LEFT, Anchor.BOTTOM_LEFT -> raw.x
        Anchor.TOP, Anchor.CENTER, Anchor.BOTTOM -> raw.x + (raw.width - width) / 2
        Anchor.TOP_RIGHT, Anchor.RIGHT, Anchor.BOTTOM_RIGHT -> raw.x + raw.width - width
    }

    val y = when (anchor) {
        Anchor.TOP_LEFT, Anchor.TOP, Anchor.TOP_RIGHT -> raw.y
        Anchor.LEFT, Anchor.CENTER, Anchor.RIGHT -> raw.y + (raw.height - height) / 2
        Anchor.BOTTOM_LEFT, Anchor.BOTTOM, Anchor.BOTTOM_RIGHT -> raw.y + raw.height - height
    }

    val shrunk = shrinkToAspect(Box(x, y, width, height), aspect, anchor)
    val box = moveInside(
        box = shrunk,
        area = frame.safe,
        aspect = aspect,
        anchor = anchor
    )

    return box.takeIf { it.height >= MIN_LOGO_HEIGHT - FLOOR_TOLERANCE }
}

/** Rounding can leave a widened logo a hair under the floor. */
private const val FLOOR_TOLERANCE = 1e-6

/**
 * [variant] in the template's box, or in a wider one when the box is too small for the floor; null when it cannot be
 * given the floor.
 */
private fun LayoutBuilder.placeAboveFloor(spec: BoxSpec, variant: LogoVariant): LogoPlace? {
    val box = boxOf(spec, variant)
    val fitted = if (box.height >= MIN_LOGO_HEIGHT) box else widenedBox(spec, variant)

    return fitted?.let { LogoPlace(variant, it, widened = fitted !== box) }
}

/**
 * The primary logo as the template places it; when that is under the floor, the mark if the kit has one, else the
 * primary in a wider box; else the layout is refused.
 */
private fun LayoutBuilder.floorPlace(spec: BoxSpec): LogoPlace {
    val primary = boxOf(spec, LogoVariant.PRIMARY)

    if (primary.height >= MIN_LOGO_HEIGHT)
        return LogoPlace(LogoVariant.PRIMARY, primary)

    val fallbacks = if (LogoVariant.MARK in tokens.logos) {
        listOf(LogoVariant.MARK, LogoVariant.PRIMARY)
    } else {
        listOf(LogoVariant.PRIMARY)
    }

    fallbacks.firstNotNullOfOrNull { placeAboveFloor(spec, it) }?.let { return it }

    val tall = primary.height.roundToInt()
    val minimum = MIN_LOGO_HEIGHT.roundToInt()
    abort(
        slot = "logo",
        reason = "the logo would be $tall px tall; the minimum is $minimum px",
        needed = MIN_LOGO_HEIGHT,
        available = primary.height
    )
}

/** The flat grounds that lie under [box] as the layers stand, or null when a picture does: the one measure of the ground that the variant and the plate are both decided on ([flatGroundUnder]). */
private fun LayoutBuilder.groundsUnder(box: Box) = flatGroundUnder(box, layers)

/**
 * False only when the kit's ink for the logo is known, a flat ground lies under it, and the logo cannot be read on that
 * ground.
 */
private fun LayoutBuilder.readableOnGround(place: LogoPlace): Boolean {
    val ink = tokens.logoInks[place.variant] ?: return true
    val grounds = groundsUnder(place.box) ?: return true
    return isReadable(ink, grounds)
}

/**
 * The kit's other variant that can be read on the ground under it, the one most of whose ink is seen; null when there
 * is none.
 */
private fun LayoutBuilder.readableVariant(spec: BoxSpec, current: LogoPlace): LogoPlace? =
    contrastVariants
        .filter { it != current.variant && it in tokens.logos }
        .mapNotNull { variant ->
            tokens.logoInks[variant]?.let { ink ->
                placeAboveFloor(spec, variant)?.let { place -> Triple(place, ink, groundsUnder(place.box)) }
            }
        }
        .mapNotNull { (place, ink, grounds) -> grounds?.let { place to worstSeenShare(ink, it) } }
        .filter { (_, seen) -> seen >= MIN_SEEN_SHARE }
        .maxByOrNull { (_, seen) -> seen }
        ?.let { (place, _) -> place }

/**
 * Sets a plate directly under the logo when [logoLayer] found it cannot be read on its ground: the brand's surface or
 * ink color, whichever the logo is better seen on, with the corners of the template's button. The plate reaches round
 * the logo by a margin, cut back on any side where the copy or the badge is nearer, so it never changes where the copy
 * goes or whether it fits. In a directed plan a logo whose box lies over the picture window as drawn (any overlap) takes its plate
 * too: nothing here measures a photograph, and a logo on one cannot be read in either of its colors. The variant and the treatment are decided here on the ground as it is finally
 * drawn ([readableOnFinalGround]), since the wedge and the wash that lie under the logo are drawn after it is placed. A plate that was not decided when the logo was placed, because the logo can be read
 * on the ground it was placed on and not on the one drawn under it, is drawn cut back to the room the logo has: it keeps its edge air, lies under no word, and the plate's sentence says what was cut.
 */
internal fun LayoutBuilder.addLogoPlate(layout: ClassLayout) {
    val index = layers.indexOfFirst { it is Layer.Logo }
    val initial = layers.getOrNull(index) as? Layer.Logo ?: return
    val logoBounds = Box(
        x = initial.x,
        y = initial.y,
        width = initial.width,
        height = initial.height
    )
    val below = layers.subList(0, index).toList()
    // The layers under the logo are final here (the seam's wedge and the wash are in): the variant and the treatment are decided on them, as they are on a panel of the same color, and the
    // flags follow the decision, so that the sentences the origin carries and the plate's reach say what is drawn.
    val logo = readableOnFinalGround(initial, logoBounds, below, index)
    val treatment = treatmentOf(logo.variant, logoBounds, below)
    logoNeedsPlate = treatment == LogoTreatment.PLATE
    logoPlateLeftOut = template.directed && overPicture(logoBounds) && !logoNeedsPlate

    if (!logoNeedsPlate) {
        logoFitted = false

        return
    }

    val ink = tokens.logoInks[logo.variant] ?: return
    val color = plateFillOf(ink, flatGroundUnder(logoBounds, below)) ?: return

    val box = plateBox(logoBounds, neighborsOfLogo(), if (inBands()) productBox() else null)
    layers.add(
        index,
        Layer.Shape(
            id = PLATE_ID,
            name = "Logo plate",
            slot = PLATE_ID,
            x = box.x,
            y = box.y,
            width = box.width,
            height = box.height,
            shape = ShapeKind.RECT,
            cornerRadius = plateRadius(layout, box.width, box.height),
            fill = Fill.Solid(color)
        )
    )
}

/** How far the aspects of two variants may differ for one to stand in the other's box without a change of size. */
private const val ASPECT_TOLERANCE = 1e-3

/**
 * [logo], the layer at [index], in the kit's variant that can be read on the flat color that lies under its box among the layers [below] as they are finally drawn, where its own variant
 * cannot be read on that color: of the variants of the same shape as its own (so that the box the words were laid out against still holds it at the size it has), the first of [contrastVariants]
 * whose ink is best seen, as [readableVariant] chooses where the logo is placed. The layer is replaced in the layers; the logo as it was where its variant reads on the ground, where the ground is not
 * a flat color, or where no variant of that shape can be read on it.
 */
private fun LayoutBuilder.readableOnFinalGround(logo: Layer.Logo, box: Box, below: List<Layer>, index: Int): Layer.Logo {
    val grounds = flatGroundUnder(box, below) ?: return logo
    val own = tokens.logoInks[logo.variant] ?: return logo

    if (isReadable(own, grounds))
        return logo

    val shape = aspectOf(logo.variant)
    val best = contrastVariants
        .filter { it != logo.variant && it in tokens.logos && abs(aspectOf(it) - shape) <= ASPECT_TOLERANCE }
        .mapNotNull { variant -> tokens.logoInks[variant]?.let { ink -> variant to worstSeenShare(ink, grounds) } }
        .filter { (_, seen) -> seen >= MIN_SEEN_SHARE }
        .maxByOrNull { (_, seen) -> seen }
        ?: return logo
    val swapped = logo.copy(variant = best.first)
    layers[index] = swapped

    return swapped
}

/**
 * The flat colors under [box] given the layers [below] it: a panel and the page, and in a directed design a scrim where it hides the picture; null where a photograph lies under any part of
 * it. In a directed design the samples reach the edges of the box, so that a window that covers only its rim is seen (any overlap with the picture takes a plate there). In any other design they are the
 * grid inside the box, which is the ground the review measures the logo on, so that a gradient or a picture that touches only the rim of the box does not take the ground away from the decision.
 * The variant of the logo and its plate are both decided on this measure.
 */
private fun LayoutBuilder.flatGroundUnder(box: Box, below: List<Layer>): List<Color>? =
    flatGroundsUnder(below, box, tokens, gradients = template.directed, edges = template.directed)

/** How the logo of [variant] stands in [box] over the layers [below] it: the one decision [logoTreatment] makes, from the ink and the ground. */
private fun LayoutBuilder.treatmentOf(variant: LogoVariant, box: Box, below: List<Layer>): LogoTreatment =
    logoTreatment(tokens.logoInks[variant], flatGroundUnder(box, below), template.directed, overPicture(box))

/**
 * The color a plate takes, of [plateColors]: one the logo's ink can be read on and that can be told from the ground ([PLATE_APART_CONTRAST]) so that it needs no ring, then the one the ink is best
 * seen on; the first of equals. Where the ground is a photograph none is told from it, and the one the ink is best seen on is taken.
 */
private fun LayoutBuilder.plateFillOf(ink: LogoInk, grounds: List<Color>?): String? =
    plateColors.maxWithOrNull(
        compareBy<String>(
            { seenShare(ink, resolveColor(it, tokens)) >= MIN_SEEN_SHARE && grounds?.all { ground -> contrastRatio(resolveColor(it, tokens), ground) >= PLATE_APART_CONTRAST } != false },
            { seenShare(ink, resolveColor(it, tokens)) }
        )
    )

/** The least contrast ratio a plate's color has to the flat ground it lies on for the plate to be told from it, so that no ring is needed round it. */
private const val PLATE_APART_CONTRAST = 1.5

/** Whether [box] overlaps a picture window as it is drawn, the layers placed so far. */
private fun LayoutBuilder.overPicture(box: Box): Boolean = layers.any { layer ->
    layer is Layer.Image && layer.visible && layer.slot in PICTURE_WINDOW_SLOTS &&
        box.overlaps(Box(x = layer.x, y = layer.y, width = layer.width, height = layer.height))
}

/** What the plate must not cover: every text and button box placed, and the badge. */
private fun LayoutBuilder.neighborsOfLogo(): List<Box> {
    val badges = layers.filterIsInstance<Layer.Badge>().map { badge ->
        val box = Box(
            x = badge.x,
            y = badge.y,
            width = badge.width,
            height = badge.height
        )
        turned(box, badge.rotation)
    }

    return copyBoxes.filter { it !== logoBox } + badges
}

/**
 * The room a plate has round each side of the logo: the margin it wants, cut back to the artboard and to the nearest
 * neighbor on that side.
 */
private class PlateReach(
    var left: Double,
    var top: Double,
    var right: Double,
    var bottom: Double
)

/**
 * The box of the plate round [logo]: [PLATE_PAD_X] and [PLATE_PAD_Y] of the logo's height on each side, held inside the
 * artboard and off every one of [neighbors], and in a story off the located [product] by [productGap], on the one side that clears it for the least where it lies wholly beyond the logo.
 */
private fun LayoutBuilder.plateBox(logo: Box, neighbors: List<Box>, product: Box? = null): Box {
    val padX = plateReach(logo)
    val padY = platePadY(logo)

    val reach = PlateReach(
        left = min(padX, logo.x),
        top = min(padY, logo.y),
        right = min(padX, frame.width - logo.x - logo.width),
        bottom = min(padY, frame.height - logo.y - logo.height)
    )
    val gap = plateWordsGap(min(frame.width, frame.height).toDouble())

    for (other in neighbors)
        cutBack(reach, logo, other, max(PLATE_CLEARANCE, gap))

    if (product != null)
        cutBack(reach, logo, product, productGap())

    return Box(
        x = logo.x - reach.left,
        y = logo.y - reach.top,
        width = logo.width + reach.left + reach.right,
        height = logo.height + reach.top + reach.bottom
    )
}

/**
 * Cuts the reach on the one side that clears [neighbor] and [clearance] round it for the least, when the plate
 * as it stands covers that. A side can be cut only when the neighbor lies wholly beyond the logo on that side; a reach
 * is never cut below nothing, so the plate is never smaller than the logo.
 */
private fun cutBack(reach: PlateReach, logo: Box, neighbor: Box, clearance: Double) {
    val other = Box(
        x = neighbor.x - clearance,
        y = neighbor.y - clearance,
        width = neighbor.width + 2 * clearance,
        height = neighbor.height + 2 * clearance
    )
    val plate = Box(
        x = logo.x - reach.left,
        y = logo.y - reach.top,
        width = logo.width + reach.left + reach.right,
        height = logo.height + reach.top + reach.bottom
    )

    if (!plate.overlaps(other))
        return

    val cuts = listOf(
        // how far the plate's edge on each side goes past the clearance round the neighbor, whether the neighbor lies
        // beyond the logo on that side, and how to set the side back
        Triple(plate.x + plate.width - other.x, neighbor.x >= logo.x + logo.width) { by: Double ->
            reach.right = max(0.0, reach.right - by)
        },
        Triple(other.x + other.width - plate.x, neighbor.x + neighbor.width <= logo.x) { by: Double ->
            reach.left = max(0.0, reach.left - by)
        },
        Triple(plate.y + plate.height - other.y, neighbor.y >= logo.y + logo.height) { by: Double ->
            reach.bottom = max(0.0, reach.bottom - by)
        },
        Triple(other.y + other.height - plate.y, neighbor.y + neighbor.height <= logo.y) { by: Double ->
            reach.top = max(0.0, reach.top - by)
        }
    )
    val beyondLogo = cuts.filter { (_, lies, _) -> lies }
    val (by, _, cut) = beyondLogo.minByOrNull { (overshoot, _, _) -> overshoot } ?: return
    cut(by)
}

/**
 * The corner radius of a plate of [width] x [height]: the template's button's (a pill is as round as the plate allows),
 * else a small round.
 */
private fun LayoutBuilder.plateRadius(layout: ClassLayout, width: Double, height: Double): Double {
    val button = layout.stacks.firstNotNullOfOrNull { stack -> stack.items.firstNotNullOfOrNull { it.cta } }
    val roundest = min(width, height) / 2

    return when {
        button == null -> PLATE_FALLBACK_RADIUS * height
        button.radius == "pill" || button.radius == "circle" -> roundest
        else -> min(frame.length(button.radius), roundest)
    }
}
