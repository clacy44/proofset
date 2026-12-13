package io.github.clacy44.creative.pipeline.template.product

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.template.layout.LayoutBuilder
import java.awt.geom.Area
import java.awt.geom.Rectangle2D
import kotlin.math.max
import kotlin.math.min

/** The least air, in px, a cut-out product keeps from every edge of the frame in a banner. */
private const val PRODUCT_AIR_FLOOR_PX = 4.0

/** The least air a cut-out product keeps from every edge of the frame in a banner, as a share of the frame's shorter side, where that is more than [PRODUCT_AIR_FLOOR_PX]. */
private const val PRODUCT_AIR_SHARE = 0.04

/** The air, in px, that a product keeps from every edge of a frame [width] by [height]: the larger of [PRODUCT_AIR_FLOOR_PX] and [PRODUCT_AIR_SHARE] of the shorter side. */
internal fun productAir(width: Double, height: Double): Double = max(PRODUCT_AIR_FLOOR_PX, PRODUCT_AIR_SHARE * min(width, height))

/**
 * [box], a cut-out product's box in a frame [width] by [height], drawn smaller about its foot (the middle of its lower side) until it keeps [air] from every edge of the frame, and moved
 * no further than that needs: the box itself when it already does. The product is never cropped or recolored, and keeps its proportions; where the frame has no room for any product
 * (it is not wider and higher than twice [air]) the box comes back as it was.
 */
internal fun keptInFrame(box: Box, width: Double, height: Double, air: Double): Box {
    val room = Box(air, air, width - 2 * air, height - 2 * air)

    if (room.width <= 0.0 || room.height <= 0.0 || box.width <= 0.0 || box.height <= 0.0)
        return box

    val share = min(1.0, min(room.width / box.width, room.height / box.height))
    val wide = box.width * share
    val high = box.height * share
    val foot = box.y + box.height
    val middle = box.x + box.width / 2
    val kept = Box(
        x = (middle - wide / 2).coerceIn(room.x, room.x + room.width - wide),
        y = (foot - high).coerceIn(room.y, room.y + room.height - high),
        width = wide,
        height = high
    )

    return if (inside(box, room)) box else kept
}

private fun inside(box: Box, room: Box): Boolean =
    box.x >= room.x && box.y >= room.y && box.x + box.width <= room.x + room.width && box.y + box.height <= room.y + room.height

/** The least share of its size a product keeps where the air is kept: where keeping it would cost more, the product keeps its size and is only set down as far as the frame allows. */
private const val PRODUCT_AIR_KEEP = 0.9

/** How far, in px, a box may lie outside the window's outline and still be taken to lie inside it (rounding). */
private const val OUTLINE_TOLERANCE_PX = 0.5

/**
 * [box] moved, and not drawn smaller, to keep [air] from every edge of a frame [width] by [height]; the box as it was where it does not fit the frame's room at its size.
 */
internal fun setDownInFrame(box: Box, width: Double, height: Double, air: Double): Box {
    if (box.width > width - 2 * air || box.height > height - 2 * air)
        return box

    return box.copy(x = box.x.coerceIn(air, width - air - box.width), y = box.y.coerceIn(air, height - air - box.height))
}

/** The part of the product's window, inside its mask, that lies on the artboard; null where the build has no backdrop. */
private fun LayoutBuilder.windowRoom(): Area? {
    val backdrop = layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "backdrop" } ?: return null
    val box = Box(backdrop.x, backdrop.y, backdrop.width, backdrop.height)
    val outline = backdrop.mask?.let { shapePath(it.shape, box, it.cornerRadius, it.points) } ?: Rectangle2D.Double(box.x, box.y, box.width, box.height)

    return Area(outline).apply { intersect(Area(Rectangle2D.Double(0.0, 0.0, frame.width, frame.height))) }
}

/**
 * [box], a product's box in a frame [width] by [height], kept in the frame with its [air] where that costs the product no more than a tenth of its size and takes it out of no outline ([holds] says whether
 * a box lies inside the product's window's outline). Else the box is only set down in the frame ([setDownInFrame]) at its own size, which keeps the air where the product is smaller than the frame's room.
 * Where the product is larger than that room, the air is given up: the product keeps its size and its place and stands nearer than its air to the frame's edge, possibly against it, and nothing
 * records that. It is never cut by the frame where it fits the frame: a box that is not inside the frame is moved inside it, with no air, where that takes it out of no outline, and a product taller or wider
 * than the frame, which no placement gives, stays as it was.
 */
internal fun airedInFrame(box: Box, width: Double, height: Double, air: Double, holds: (Box) -> Boolean): Box {
    val kept = keptInFrame(box, width, height, air)

    if (kept.width >= PRODUCT_AIR_KEEP * box.width && kept.height >= PRODUCT_AIR_KEEP * box.height && holds(kept))
        return kept

    val moved = setDownInFrame(box, width, height, air)

    if (moved != box && holds(moved))
        return moved

    val inFrame = box.x >= 0.0 && box.y >= 0.0 && box.x + box.width <= width && box.y + box.height <= height

    if (inFrame)
        return box

    val inside = setDownInFrame(box, width, height, 0.0)

    return if (holds(inside)) inside else box
}

/**
 * [box], the box of the product of a banner (the wide and strip classes) as [placeProductClear] decided it, kept in the frame with air ([airedInFrame], [productAir]). The air never draws a product smaller
 * than [PRODUCT_AIR_KEEP] of what it was and never takes it out of its window's outline; where the product is larger than the frame's room it stands nearer the edge than its air, and is never cut by the
 * frame where it fits it. The box in any other class, and in a build with [BuildOptions.productAir] off, comes back as it is. A break-out across the edge of the product's window is no concern of this:
 * the frame's edge is the only edge it reads.
 */
internal fun LayoutBuilder.airedInBanner(box: Box): Box {
    val shape = aspectClassOf(format.width, format.height)

    if (!options.productAir || (shape != AspectClass.WIDE && shape != AspectClass.STRIP))
        return box

    val room = windowRoom()
    val holds = { candidate: Box ->
        room == null || room.contains(candidate.x + OUTLINE_TOLERANCE_PX, candidate.y + OUTLINE_TOLERANCE_PX, candidate.width - 2 * OUTLINE_TOLERANCE_PX, candidate.height - 2 * OUTLINE_TOLERANCE_PX)
    }

    return airedInFrame(box, frame.width, frame.height, productAir(frame.width, frame.height), holds)
}
