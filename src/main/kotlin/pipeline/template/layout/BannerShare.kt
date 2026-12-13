package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.BannerPicture
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.HeroSpec
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/** The step between the shares the engine tries for a banner's picture, as a fraction of the banner's width. */
internal const val BANNER_SHARE_STEP = 0.05

/**
 * The narrowest a strip's picture is drawn, as a share of the strip's width: the strip's headline is set in the set's case on one line where it can,
 * and that may cost the picture width, but never below this; a longer headline gives way (smaller, then two lines, as the strip's tries order) before the picture does.
 */
internal const val STRIP_PICTURE_FLOOR = 0.15

/**
 * The air the copy keeps from the picture's inner edge, and between the headline and the button of a strip, as
 * fractions of the banner's width.
 */
internal const val EDGE_AIR = 0.03
internal const val BUTTON_AIR = 0.02

/**
 * A picture whose window reaches within this share of the banner's width of the right edge is one the share rewrite can
 * widen.
 */
private const val RIGHT_EDGE_SHARE = 0.95

/**
 * The share of the banner's width that the family's own picture window takes in [frame], or null when the layout has no
 * picture on the right.
 */
internal fun ClassLayout.familyPictureShare(frame: Frame): Double? {
    val window = hero?.let { frame.box(it.box) } ?: return null

    if (window.x + window.width < RIGHT_EDGE_SHARE * frame.width)
        return null

    return window.width / frame.width
}

/**
 * The shares to try for [picture], widest first: from its largest down to its smallest, then below its smallest, always
 * more than the family's own share [family].
 */
internal fun bannerShares(picture: BannerPicture, family: Double): List<Double> {
    val first = generateSequence(picture.maxShare) { it - BANNER_SHARE_STEP }
        .takeWhile { it > picture.minShare - 0.001 }
    val below = generateSequence(picture.minShare - BANNER_SHARE_STEP) { it - BANNER_SHARE_STEP }
        .takeWhile { it > family + 0.001 }

    return (first + below).filter { it > family + 0.001 }.toList()
}

/**
 * This banner layout with its picture taking [share] of the width, on the right: the window runs from (1 - share) of
 * the width to the edge and from top to bottom, with no mask, aspect or outline (its tone, focus and zoom stay). What
 * the family set against the old edge moves to the new one: the devices a plan added and the family's own colored
 * decoration move by the same distance, a ground-colored shape that only covered the old window is left out, and the
 * copy is cut back so that it ends [EDGE_AIR] of the width before the picture. On a [AspectClass.STRIP] the button's
 * column ends there, keeping its width, and the headline's column ends [BUTTON_AIR] before the button itself, which
 * [buttonWidth] gives (the column's left edge when null); elsewhere each column that reaches past the picture is cut
 * back. The logo stays. Every length written is in px. Null when the layout has no picture on the right or a column
 * would have no room, so the engine keeps the layout as it is.
 */
internal fun ClassLayout.withBannerShare(
    share: Double,
    frame: Frame,
    shape: AspectClass,
    buttonWidth: Double? = null
): ClassLayout? {
    val picture = hero ?: return null

    if (familyPictureShare(frame) == null)
        return null

    val inner = (1.0 - share) * frame.width
    val edge = inner - EDGE_AIR * frame.width

    // The plan aligned its devices to the grid of the family's window as written, so the distance is taken from the box
    // before it is shrunk to an aspect (an orbit's round window).
    val moved = inner - frame.box(picture.box, aspect = null).x

    val button = if (shape == AspectClass.STRIP) {
        stacks.firstOrNull { stack -> stack.items.all { it.slot == "cta" } }
    } else {
        null
    }

    val buttonWas = button?.let { frame.box(it.box) }
    val buttonBox = buttonWas?.let { box -> if (box.x + box.width > edge) box.copy(x = edge - box.width) else box }

    // The button sits against the right of its column, so the headline needs to leave only the button's own width, not
    // the whole column.
    val buttonStart = buttonBox?.let { box ->
        if (buttonWidth != null) max(box.x, box.x + box.width - buttonWidth) else box.x
    }
    val buttonLeft = buttonStart ?: 0.0

    val stacked = stacks.map { stack ->
        val box = frame.box(stack.box)

        val placed = when {
            stack === button -> buttonBox
            buttonBox != null && buttonWas.x > box.x && stack.items.any { it.slot == "headline" } ->
                box.copy(width = min(box.width, buttonLeft - BUTTON_AIR * frame.width - box.x))
            box.x + box.width > edge -> box.copy(width = edge - box.x)
            else -> box
        } ?: return null

        if (placed.width <= 0.0 || placed.x >= edge)
            return null

        val stackBox = BoxSpec(
            x = px(placed.x),
            y = px(placed.y),
            w = px(placed.width),
            h = px(placed.height),
            anchor = stack.box.anchor
        )
        stack.copy(box = stackBox)
    }

    val shapes = shapes.mapNotNull { spec ->
        val ground = spec.aboveHero && spec.fill?.color == background && spec.stroke == null

        when {
            ground && !isBannerSlot(spec.slot) -> null
            spec.aboveHero || isBannerSlot(spec.slot) -> spec.copy(box = spec.box.movedBy(moved, frame))
            else -> spec
        }
    }

    val windowBox = BoxSpec(
        x = px(inner),
        y = px(value = 0.0),
        w = px(share * frame.width),
        h = px(frame.height)
    )
    val window = HeroSpec(
        box = windowBox,
        focusX = picture.focusX,
        focusY = picture.focusY,
        zoom = picture.zoom,
        tone = picture.tone
    )

    return copy(hero = window, stacks = stacked, shapes = shapes)
}

/**
 * This box moved right by [dx] px, written in px; its size, aspect and anchor stay, so a shape shrunk to an aspect is
 * shrunk the same way.
 */
private fun BoxSpec.movedBy(dx: Double, frame: Frame): BoxSpec = copy(
    x = px(frame.length(x) + dx),
    y = px(frame.length(y)),
    w = px(frame.length(w)),
    h = px(frame.length(h))
)

/** A length of [value] px, written so that the length grammar reads it back (three decimals, never an exponent). */
private fun px(value: Double): String = String.format(Locale.ROOT, "%.3fpx", value)
