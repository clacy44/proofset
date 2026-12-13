package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.StackSpec
import io.github.clacy44.creative.pipeline.template.Template
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** The widest share of the width the photograph of a wide banner the plan wrote is tried at. */
internal const val WIDE_ROOM_SHARE = 0.50

/** The widest share of the width the photograph of a strip the plan wrote is tried at. */
internal const val STRIP_ROOM_SHARE = 0.40

/** How near the frame's edge, as a share of the width, a window must reach to count as standing at it. */
private const val EDGE_REACH = 0.05

/** px: how far from the frame's top and bottom a window's edges may lie and still count as running the full height. */
private const val HEIGHT_SLACK_PX = 1.0

/** px: the width a button's box is given beyond what the button hugs at its largest size, so that the rounding of a length never sets the button smaller. */
private const val BUTTON_SLACK_PX = 1.0

/** The smallest a share is raised above the photograph's own share for it to count as wider: the rounding of a share. */
private const val SHARE_TOLERANCE = 0.001

/**
 * Whether [format] is drawn from a wide banner that a directed plan wrote (not the family's own, which carries a picture share) and has the room to give
 * its photograph more than the plan's cells: [ROOMY_BANNER_WIDTH] px wide or more, with [BuildOptions.roomyBanners] on. The words of such a banner stand beside its
 * logo and its photograph is tried at a larger share ([writtenShares]); every other build is the template as it is, and a strip is drawn as its cells place it.
 */
internal fun Template.writesRoomyBanner(format: Format, options: BuildOptions): Boolean {
    val shape = aspectClassOf(format.width, format.height)
    val layout = layouts[shape]

    return options.roomyBanners && directed && shape == AspectClass.WIDE && format.width >= ROOMY_BANNER_WIDTH && layout != null && layout.bannerPicture == null
}

/** [writesRoomyBanner] for the build this builder runs. */
internal fun LayoutBuilder.roomyWritten(): Boolean = template.writesRoomyBanner(format, options)

/**
 * This wide banner layout with the columns of its words run to the frame's edge on the logo's side, where the plan kept the three columns before them for the logo that
 * the smallest size, 320 by 100, needs. The builder then puts the words beside the logo ([clearOfWideLogo]), so that a size whose logo is a tenth of its width gives the
 * words the room it does not need. A column on the photograph's own side of the frame is left as it is.
 */
internal fun ClassLayout.withWordsToLogoSide(frame: Frame): ClassLayout {
    val logoBox = frame.box(logo)
    val photograph = hero?.let { frame.box(it.box, aspect = null) }
    val photographAtStart = photograph != null && photograph.x + photograph.width / 2 <= frame.width / 2

    val moved = stacks.map { stack ->
        val box = frame.box(stack.box)
        val atStart = logoBox.x + logoBox.width / 2 <= box.x + box.width / 2

        val wider = when {
            photograph != null && photographAtStart == atStart -> box
            atStart -> box.copy(x = 0.0, width = box.x + box.width)
            else -> box.copy(width = frame.width - box.x)
        }

        if (wider == box) stack else stack.copy(box = specOf(wider, stack.box))
    }

    return copy(stacks = moved)
}

/**
 * The share of the width the photograph of this layout takes, when its window is one the plan wrote for a banner and it can be widened: it stands at one of the frame's
 * side edges (within [EDGE_REACH] of the width), runs the full height and has no mask and no aspect. Null for any other window.
 */
internal fun ClassLayout.ownPictureShare(frame: Frame): Double? {
    val spec = hero ?: return null

    if (spec.mask != null || spec.box.aspect != null)
        return null

    val window = frame.box(spec.box)
    val reach = EDGE_REACH * frame.width
    val atEnd = window.x + window.width >= frame.width - reach
    val atStart = window.x <= reach
    val fullHeight = window.y <= HEIGHT_SLACK_PX && window.y + window.height >= frame.height - HEIGHT_SLACK_PX

    return if (atEnd != atStart && fullHeight) window.width / frame.width else null
}

/**
 * The shares to try for the photograph of a banner the plan wrote, widest first: from [WIDE_ROOM_SHARE] (a strip: [STRIP_ROOM_SHARE]) down in steps of
 * [BANNER_SHARE_STEP], to the last one above the photograph's [own] share.
 */
internal fun writtenShares(own: Double, shape: AspectClass): List<Double> {
    val widest = if (shape == AspectClass.STRIP) STRIP_ROOM_SHARE else WIDE_ROOM_SHARE

    return generateSequence(widest) { it - BANNER_SHARE_STEP }.takeWhile { it > own + SHARE_TOLERANCE }.toList()
}

/**
 * This banner layout, one the plan wrote, with its photograph taking [share] of the width on the side it stands on: the window runs from the frame's edge to
 * [share] of the width and from top to bottom, and keeps its tone, focus, zoom, outline and exact crop. Each column of words, of the legal line and of the button that
 * reaches past [EDGE_AIR] of the width short of the window's inner edge is cut back to it. On a [AspectClass.STRIP] the button's column shrinks to [buttonWidth], the width its
 * button hugs at its largest size: against the photograph's edge where the button stands nearer the photograph (the photograph on the right), and where it was on the logo's
 * side where the words stand nearer (the photograph on the left); the columns of the words then end [BUTTON_AIR] of the width short of the button or begin that far after it.
 * Every length written is in px. Null when the layout's window cannot be widened ([ownPictureShare]), a shape drawn over the photograph meets the band the window's edge
 * sweeps across, the parts of a strip stand in an order its plot does not write, or a column would have no room, so that the engine keeps the layout as it is. The engine
 * widens a wide banner only; the strip's part is kept here, tested alone, and no build reaches it.
 */
internal fun ClassLayout.withWrittenShare(share: Double, frame: Frame, shape: AspectClass, buttonWidth: Double?): ClassLayout? {
    val picture = hero ?: return null

    if (ownPictureShare(frame) == null)
        return null

    val old = frame.box(picture.box)
    val atEnd = old.x + old.width / 2 > frame.width / 2
    val inner = if (atEnd) (1.0 - share) * frame.width else share * frame.width
    val oldInner = if (atEnd) old.x else old.x + old.width
    val edge = if (atEnd) inner - EDGE_AIR * frame.width else inner + EDGE_AIR * frame.width

    val band = Box(
        x = min(inner, oldInner),
        y = 0.0,
        width = abs(inner - oldInner),
        height = frame.height
    )

    if (shapes.any { it.aboveHero && intersect(frame.box(it.box), band) != null })
        return null

    val button = if (shape == AspectClass.STRIP) stacks.firstOrNull { stack -> stack.items.all { it.slot == "cta" } } else null

    val stacked = if (button == null) {
        stacks.map { stack -> cutBack(frame.box(stack.box), edge, atEnd)?.let { stack.copy(box = specOf(it, stack.box)) } ?: return null }
    } else {
        stripStacks(frame, button, atEnd, edge, buttonWidth) ?: return null
    }

    val window = BoxSpec(
        x = pxOf(if (atEnd) inner else 0.0),
        y = pxOf(0.0),
        w = pxOf(share * frame.width),
        h = pxOf(frame.height)
    )

    return copy(hero = picture.copy(box = window), stacks = stacked)
}

/**
 * The part of the photograph's [window] that a product stands in when the picture was widened: the whole height, and the window less the band of [PRODUCT_EDGE_BAND] of the
 * width beside its inner edge, where the devices of the seam ride. The inner edge is the one that is not at the frame's edge.
 */
internal fun LayoutBuilder.outerPartOf(window: Box): Box {
    val band = PRODUCT_EDGE_BAND * frame.width
    val atEnd = window.x + window.width / 2 > frame.width / 2

    return Box(
        x = if (atEnd) window.x + band else window.x,
        y = 0.0,
        width = window.width - band,
        height = frame.height
    )
}

/** [box] cut back so that it does not reach past [edge] on the photograph's side: the end of [box] when the photograph is at the end, else its start; null when nothing is left. */
private fun cutBack(box: Box, edge: Double, atEnd: Boolean): Box? {
    val cut = when {
        atEnd && box.x + box.width > edge -> box.copy(width = edge - box.x)
        !atEnd && box.x < edge -> box.copy(x = edge, width = box.x + box.width - edge)
        else -> box
    }

    return cut.takeIf { it.width > 0.0 }
}

/**
 * The stacks of a strip with its photograph widened to [edge]: the button's stack [button] shrunk to [buttonWidth], and the columns of the words and of the legal line
 * set against it (see [withWrittenShare]). Null for an order of the parts that the strip's plot does not write, and when a column has no room.
 */
private fun ClassLayout.stripStacks(frame: Frame, button: StackSpec, atEnd: Boolean, edge: Double, buttonWidth: Double?): List<StackSpec>? {
    val was = frame.box(button.box)
    val words = stacks.filter { it !== button }.map { frame.box(it.box) }
    val wordsCenter = words.map { it.x + it.width / 2 }.average()
    val wordsNearer = if (atEnd) wordsCenter > was.x + was.width / 2 else wordsCenter < was.x + was.width / 2

    if (atEnd == wordsNearer)
        return null

    val width = if (buttonWidth == null) was.width else min(was.width, buttonWidth + BUTTON_SLACK_PX)
    val end = if (atEnd) min(was.x + was.width, edge) else was.x + was.width
    val placed = was.copy(x = end - width, width = width)
    val gap = BUTTON_AIR * frame.width

    return stacks.map { stack ->
        val box = frame.box(stack.box)
        val start = max(box.x, edge)

        val next = when {
            stack === button -> placed
            atEnd -> box.copy(width = placed.x - gap - box.x)
            else -> box.copy(x = start, width = placed.x - gap - start)
        }

        if (next.width <= 0.0)
            return null

        stack.copy(box = specOf(next, stack.box))
    }
}

/** [box] written in px as the box of a stack: its size and anchor kept, the aspect of the stack it replaces dropped because [box] has it applied. */
internal fun specOf(box: Box, was: BoxSpec): BoxSpec = BoxSpec(
    x = pxOf(box.x),
    y = pxOf(box.y),
    w = pxOf(box.width),
    h = pxOf(box.height),
    anchor = was.anchor
)

/** A length of [value] px, written so that the length grammar reads it back (three decimals, never an exponent). */
internal fun pxOf(value: Double): String = String.format(Locale.ROOT, "%.3fpx", value)
