package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.LinkField
import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.render.logo.MIN_SEEN_SHARE
import io.github.clacy44.creative.pipeline.render.logo.flatGroundsUnder
import io.github.clacy44.creative.pipeline.render.logo.isReadable
import io.github.clacy44.creative.pipeline.render.logo.seenShare
import io.github.clacy44.creative.pipeline.render.logo.worstSeenShare
import io.github.clacy44.creative.pipeline.template.Anchor
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.ClassLayout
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
private const val PLATE_PAD_Y = 0.3
private const val PLATE_MIN_PAD = 2.0

/** The plate's corner radius as a share of its height, for a template that has no button to take its corners from. */
private const val PLATE_FALLBACK_RADIUS = 0.2

/** How far, in pixels, a plate stays from the copy beside it when it can. */
private const val PLATE_CLEARANCE = 2.0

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
private class LogoPlace(
    val variant: LogoVariant,
    val box: Box,
    val widened: Boolean = false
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
    val place = if (readableOnGround(first)) first else readableVariant(spec, first) ?: first
    logoNeedsPlate = !readableOnGround(place)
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

    val align = when (spec.anchor) {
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

/** The flat grounds (panels and the page) that lie under [box], or null when a picture does. */
private fun LayoutBuilder.groundsUnder(box: Box) = flatGroundsUnder(layers, box, tokens)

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
 * goes or whether it fits.
 */
internal fun LayoutBuilder.addLogoPlate(layout: ClassLayout) {
    if (!logoNeedsPlate)
        return

    val index = layers.indexOfFirst { it is Layer.Logo }
    val logo = layers.getOrNull(index) as? Layer.Logo ?: return
    val ink = tokens.logoInks[logo.variant] ?: return
    val color = plateColors.maxByOrNull { seenShare(ink, resolveColor(it, tokens)) } ?: return

    val logoBounds = Box(
        x = logo.x,
        y = logo.y,
        width = logo.width,
        height = logo.height
    )
    val box = plateBox(logoBounds, neighborsOfLogo())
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
 * artboard and off every one of [neighbors].
 */
private fun LayoutBuilder.plateBox(logo: Box, neighbors: List<Box>): Box {
    val padX = max(PLATE_MIN_PAD, PLATE_PAD_X * logo.height)
    val padY = max(PLATE_MIN_PAD, PLATE_PAD_Y * logo.height)

    val reach = PlateReach(
        left = min(padX, logo.x),
        top = min(padY, logo.y),
        right = min(padX, frame.width - logo.x - logo.width),
        bottom = min(padY, frame.height - logo.y - logo.height)
    )

    for (other in neighbors)
        cutBack(reach, logo, other)

    return Box(
        x = logo.x - reach.left,
        y = logo.y - reach.top,
        width = logo.width + reach.left + reach.right,
        height = logo.height + reach.top + reach.bottom
    )
}

/**
 * Cuts the reach on the one side that clears [neighbor] and [PLATE_CLEARANCE] round it for the least, when the plate
 * as it stands covers that. A side can be cut only when the neighbor lies wholly beyond the logo on that side; a reach
 * is never cut below nothing, so the plate is never smaller than the logo.
 */
private fun cutBack(reach: PlateReach, logo: Box, neighbor: Box) {
    val other = Box(
        x = neighbor.x - PLATE_CLEARANCE,
        y = neighbor.y - PLATE_CLEARANCE,
        width = neighbor.width + 2 * PLATE_CLEARANCE,
        height = neighbor.height + 2 * PLATE_CLEARANCE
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
