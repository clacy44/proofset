package io.github.clacy44.creative.pipeline.template.product

import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.turnedAbout
import io.github.clacy44.creative.pipeline.template.layout.CLEARANCE
import io.github.clacy44.creative.pipeline.template.layout.LayoutBuilder
import io.github.clacy44.creative.pipeline.template.layout.intersect
import io.github.clacy44.creative.pipeline.template.layout.isBannerSlot
import io.github.clacy44.creative.pipeline.template.layout.outerPartOf
import io.github.clacy44.creative.pipeline.template.layout.overlaps
import io.github.clacy44.creative.pipeline.template.layout.plateEdgeFloor
import io.github.clacy44.creative.pipeline.template.layout.roomyWritten
import io.github.clacy44.creative.pipeline.template.layout.seam.isRiderLayer
import io.github.clacy44.creative.pipeline.template.layout.turned
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMarkSlot
import io.github.clacy44.creative.pipeline.template.plan.fit.PRODUCT_KEPT_SIZE
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MIN_MARGIN
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.sizeFloor
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_COVER_OPACITY
import java.awt.BasicStroke
import java.awt.Shape
import java.awt.geom.AffineTransform
import java.awt.geom.Area as OutlineArea
import java.awt.geom.Rectangle2D
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** The grid the room for the product is cut into, in cells each way. */
private const val ROOM_GRID = 48

/**
 * The product is at least this share of the shorter side of the part of its window that lies on the artboard, or it is
 * left where [placeProduct] puts it.
 */
private const val MIN_SHARE_OF_WINDOW = 0.40

/**
 * The room [productRoom] leaves is kept to this share about its center, so that a product as wide as its room still
 * lies more than the picture rules' margin from the window's edge.
 */
private const val CLEAR_ROOM_SHARE = 0.96

/**
 * A shape drawn over the picture at this opacity or more is an obstacle: the picture rules count a shape at
 * [MIN_COVER_OPACITY] or more as hiding the product, and a band that shows through at a quarter or more would tint it,
 * which a plan that lays a lighter second bar beside its first does not mean.
 */
private const val OBSTACLE_OPACITY = 0.25

/**
 * Sets the Product of a split creative in the clear part of its window, after the words, the badge and the logo are
 * placed (the creative is built, then the product goes where they and the shapes drawn over the picture leave room).
 * The room is the window inside its mask on the artboard ([productRoom]) less each obstacle grown by [CLEARANCE]: a
 * shape drawn over the picture at [OBSTACLE_OPACITY] or more, a line drawn over it, the box of each text and button,
 * the logo with its plate and the badge. On a [ROOM_GRID] by [ROOM_GRID] grid of the room the largest clear rectangle
 * is found (of those that hold the product at the largest height, the one of the most area) and the product, at the
 * largest whole height, is centered in it. When that is under [MIN_SHARE_OF_WINDOW] of the window's shorter side, or
 * under the size floor of the picture rules, the product stays where [placeProduct] put it. The devices a plan adds to
 * a banner are not obstacles: [LayoutBuilder.dropBannerDevices] takes out the ones that meet the product, and nor are
 * the marks of a plan, and nor is any layer of a seam's riders: they lie beneath the Product, which stands over them (the dots and
 * swath parts are still taken out by [dropMarksOnProduct] where they meet it). The seam's wedge is an obstacle, as the edge of the
 * seam itself: the product keeps the clearance from it, unless a loud style's product stands across the seam's edge ([acrossBox]); and in a banner of a made design the product keeps to the outer part of its window and the badge is not an obstacle but goes
 * when it meets the product. At the story of a directed plan the product is bottom-aligned in the clear part of its window and lies in
 * the rows the apps do not cover ([storyClearBox]).
 */
internal fun LayoutBuilder.placeProductClear() {
    val backdrop = layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "backdrop" } ?: return
    val product = layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "product" } ?: return
    val cut = content.product ?: return

    val window = Box(
        x = backdrop.x,
        y = backdrop.y,
        width = backdrop.width,
        height = backdrop.height
    )
    val artboard = Box(
        x = 0.0,
        y = 0.0,
        width = frame.width,
        height = frame.height
    )

    // In a banner of a made design (BannerShare.kt) the product stays in the outer part of the window, clear of the
    // band beside its inner edge where the devices ride, and the badge, which sits where the product does not, goes
    // when they meet instead of moving the product.
    val shape = aspectClassOf(format.width, format.height)
    val wideBanner = (shape == AspectClass.WIDE || shape == AspectClass.STRIP) && template.layouts[shape]?.bannerPicture != null
    // A banner the plan wrote that was given a larger picture keeps its product out of the band beside the picture's inner edge on either side of the frame, but is
    // not a banner of a made design in any other way: its badge stays where it is and the product keeps off it.
    val widenedWritten = bannerShare != null && roomyWritten()
    val madeBanner = (bannerShare != null && !widenedWritten) || wideBanner
    val room = if (widenedWritten || (madeBanner && window.x + window.width / 2 > frame.width / 2)) outerPartOf(window) else artboard

    val coveredTop = format.safeArea?.takeIf { template.directed }?.let { frame.safe.y }

    val clear = if (coveredTop != null) {
        storyClearBox(
            window = window,
            backdrop = backdrop,
            artboard = artboard,
            cut = cut,
            coveredTop = coveredTop,
            coveredBottom = format.height - checkNotNull(format.safeArea).bottom
        )
    } else {
        val usual = clearBox(
            window = window,
            backdrop = backdrop,
            artboard = artboard,
            room = room,
            cut = cut,
            keepOffBadge = !madeBanner
        )

        // A loud style's product may stand across the seam's edge, but only where that makes it no smaller than the window alone leaves it.
        val across = if (madeBanner) null else acrossBox(window, backdrop, artboard, room, cut, usual)

        across ?: usual
    }

    if (clear != null) {
        val aired = airedInBanner(clear)

        layers[layers.indexOf(product)] = product.copy(
            x = aired.x,
            y = aired.y,
            width = aired.width,
            height = aired.height
        )
        dropBadgeUnder(madeBanner, aired)
        return
    }

    val productBox = Box(
        x = product.x,
        y = product.y,
        width = product.width,
        height = product.height
    )
    val aired = airedInBanner(productBox)

    if (aired != productBox)
        layers[layers.indexOf(product)] = product.copy(
            x = aired.x,
            y = aired.y,
            width = aired.width,
            height = aired.height
        )

    dropBadgeUnder(madeBanner, aired)
}

/** In a banner of a made design a badge that meets the product [at] is left out, as a picture too small for both is. */
private fun LayoutBuilder.dropBadgeUnder(madeBanner: Boolean, at: Box) {
    if (!madeBanner)
        return

    val badge = layers.filterIsInstance<Layer.Badge>().firstOrNull() ?: return

    val badgeBox = Box(
        x = badge.x,
        y = badge.y,
        width = badge.width,
        height = badge.height
    )

    if (turned(badgeBox, badge.rotation).overlaps(at)) {
        layers.remove(badge)
        dropped += DroppedSlot("badge", "would cover the product", DropKind.NO_ROOM)
    }
}

/**
 * Where the product goes at the story of a directed plan, whose top [coveredTop] px and whose foot from [coveredBottom] the apps cover: bottom-aligned in the clear
 * part of its window, from the covered band's line plus the air ([plateEdgeFloor], the floor the logo's plate keeps from a band) to the window's foot less the picture rules' margin and to the foot band's line
 * less the air, when the window allows it with the product at [PRODUCT_KEPT_SIZE] or more of the
 * height it has where the covered band is not asked for ([clearBox]); else drawn at that share of its height, as low as it
 * goes, so that its center is in the rows the apps leave and as little of it as may be is under the band; but where that would stand a photograph at the top's product across the head band, it stands wholly below the band's line. Null when the window has no room.
 */
private fun LayoutBuilder.storyClearBox(
    window: Box,
    backdrop: Layer.Image,
    artboard: Box,
    cut: ProductCut,
    coveredTop: Double,
    coveredBottom: Double
): Box? {
    val usual = clearBox(window, backdrop, artboard, artboard, cut, keepOffBadge = true, until = coveredBottom, bottomAligned = true)
        ?: return null
    val least = usual.height * PRODUCT_KEPT_SIZE

    // The rows the product stands in run from the head band's line plus the air to the window's foot less the picture rules' margin (and to the foot band's line less the air): the room is not shrunk
    // again in height, so that the product is as large as the rows allow.
    val air = plateEdgeFloor(frame.u)
    val margin = PICTURE_MIN_MARGIN * window.height + 1.0
    val rows = { from: Double ->
        clearBox(
            window = window,
            backdrop = backdrop,
            artboard = artboard,
            room = artboard,
            cut = cut,
            keepOffBadge = true,
            from = max(from, window.y + margin),
            until = min(window.y + window.height - margin, coveredBottom - air),
            bottomAligned = true,
            shareY = false
        )
    }
    val below = rows(coveredTop + air)

    if (below != null && below.height >= least - EPSILON)
        return below

    // A photograph at the top, whose window begins over the band the apps cover at the head, stands its product wholly below that band, on the floor of its window: the rows
    // below the band are the room it has, as the rows above the foot band are at the foot.
    if (below != null && window.y < coveredTop)
        return below

    val drawn = clearBox(
        window = window,
        backdrop = backdrop,
        artboard = artboard,
        room = artboard,
        cut = cut,
        keepOffBadge = true,
        from = coveredTop - least / 2,
        until = coveredBottom,
        bottomAligned = true,
        tallest = least
    ) ?: usual

    // Where the air leaves the product of a narrow shape under the size floor ([clearBox] has no box for it), the share drawn above would stand across that band: the air gives way and the
    // product stands wholly below the band, on its line.
    if (window.y < coveredTop && drawn.y < coveredTop)
        return rows(coveredTop) ?: drawn

    return drawn
}

/**
 * The box of the product in the clear part of its window. With [from] set, only the part of the room from that y down is used, and
 * with [until] set only the part down to that y;
 * with [bottomAligned] the product stands on the floor of the rectangle it is set in and not at its center; with [tallest]
 * set it is not drawn taller than that. [sized] is the window the product's least share is read from, which is [window] unless the window was
 * grown to let the product cross the seam (the share is the picture's own, not the grown one's); with [ignoreWedge] the seam's wedge is no obstacle.
 */
private fun LayoutBuilder.clearBox(
    window: Box,
    backdrop: Layer.Image,
    artboard: Box,
    room: Box,
    cut: ProductCut,
    keepOffBadge: Boolean,
    from: Double? = null,
    until: Double? = null,
    bottomAligned: Boolean = false,
    tallest: Double? = null,
    sized: Box = window,
    ignoreWedge: Boolean = false,
    shareY: Boolean = true
): Box? {
    val wideRoom = productRoom(window, backdrop.mask, room, shareY) ?: return null

    val center = wideRoom.bounds2D
    val toCenter = AffineTransform.getTranslateInstance(center.centerX, center.centerY).apply {
        scale(CLEAR_ROOM_SHARE, if (shareY) CLEAR_ROOM_SHARE else 1.0)
        translate(-center.centerX, -center.centerY)
    }
    val allowed = wideRoom.createTransformedArea(toCenter)

    if (from != null || until != null) {
        val top = from ?: (center.y - 1.0)
        val bottom = until ?: (center.y + center.height + 1.0)

        allowed.intersect(OutlineArea(Rectangle2D.Double(center.x - 1.0, top, center.width + 2.0, bottom - top)))
    }

    val bounds = allowed.bounds2D
    val blocked = obstacles(layers.indexOf(backdrop), keepOffBadge, ignoreWedge)
    val cellWidth = bounds.width / ROOM_GRID
    val cellHeight = bounds.height / ROOM_GRID

    // counts[(row + 1) * (ROOM_GRID + 1) + column + 1]: the blocked cells above and left of the cell, so that a block
    // of cells is counted in four reads.
    val counts = IntArray((ROOM_GRID + 1) * (ROOM_GRID + 1))

    for (row in 0 until ROOM_GRID) {
        for (column in 0 until ROOM_GRID) {
            val cell = Rectangle2D.Double(bounds.x + column * cellWidth, bounds.y + row * cellHeight, cellWidth, cellHeight)
            val free = allowed.contains(cell) && blocked.none { it.intersects(cell) }
            val above = counts[row * (ROOM_GRID + 1) + column + 1]
            val left = counts[(row + 1) * (ROOM_GRID + 1) + column]
            val aboveLeft = counts[row * (ROOM_GRID + 1) + column]
            counts[(row + 1) * (ROOM_GRID + 1) + column + 1] = (if (free) 0 else 1) + above + left - aboveLeft
        }
    }

    fun blockedIn(row0: Int, row1: Int, column0: Int, column1: Int): Int =
        counts[(row1 + 1) * (ROOM_GRID + 1) + column1 + 1] -
            counts[row0 * (ROOM_GRID + 1) + column1 + 1] -
            counts[(row1 + 1) * (ROOM_GRID + 1) + column0] +
            counts[row0 * (ROOM_GRID + 1) + column0]

    val aspect = max(1, cut.width).toDouble() / max(1, cut.height)
    var best: Box? = null
    var bestHeight = 0.0
    var bestArea = 0.0

    for (row0 in 0 until ROOM_GRID) {
        for (row1 in row0 until ROOM_GRID) {
            for (column0 in 0 until ROOM_GRID) {
                for (column1 in column0 until ROOM_GRID) {
                    // a wider block of these rows from this column is blocked too
                    if (blockedIn(row0, row1, column0, column1) > 0)
                        break

                    val width = (column1 - column0 + 1) * cellWidth
                    val height = (row1 - row0 + 1) * cellHeight
                    val fits = min(width / aspect, height)

                    // Of the rectangles that hold the product at the same height the largest wins, so that the product
                    // is centered in the whole clear part and not set against its first corner.
                    val taller = fits > bestHeight + EPSILON
                    val tied = fits > bestHeight - EPSILON && width * height > bestArea + EPSILON

                    if (taller || tied) {
                        bestHeight = max(bestHeight, fits)
                        bestArea = width * height
                        best = Box(
                            x = bounds.x + column0 * cellWidth,
                            y = bounds.y + row0 * cellHeight,
                            width = width,
                            height = height
                        )
                    }
                }
            }
        }
    }

    val rect = best ?: return null
    val high = floor(if (tallest != null) min(bestHeight, tallest) else bestHeight)
    val wide = high * aspect

    if (high <= 0.0)
        return null

    val placed = Box(
        x = rect.x + (rect.width - wide) / 2,
        y = if (bottomAligned) rect.y + rect.height - high else rect.y + (rect.height - high) / 2,
        width = wide,
        height = high
    )
    val shortSide = min(
        min(sized.x + sized.width, artboard.x + artboard.width) - max(sized.x, artboard.x),
        min(sized.y + sized.height, artboard.y + artboard.height) - max(sized.y, artboard.y)
    )
    val shape = aspectClassOf(format.width, format.height)
    val size = max(placed.width, placed.height)
    val tooSmallInWindow = size < MIN_SHARE_OF_WINDOW * shortSide
    val tooSmallOnArtboard = max(placed.width / frame.width, placed.height / frame.height) < sizeFloor(shape)

    if (tooSmallInWindow || tooSmallOnArtboard)
        return null

    return placed
}

private const val EPSILON = 1e-9

/**
 * The box of a loud style's product where it stands across the seam's edge onto the ground, or null when it may not and the product stays where
 * [usual] puts it. It may when all of these hold: the template breaks out, the layout has a seam, the product fits the window grown past the seam's
 * edges by [PRODUCT_BREAKOUT] of the short side with the wedge no obstacle, it is no smaller than [usual], and on every seam side it either stands
 * across the edge by [PICTURE_MIN_MARGIN] of the window or is clear of it by as much (a nearer miss is never drawn, as the picture rules would report it).
 * Where it ends as a near-miss it is slid toward the ground until it clearly stands across ([slideAcross]), and kept there only if nothing is in its way. Where
 * it stands across it then goes on to the largest overhang that is free among a few steps of the short side ([standFurtherAcross]).
 * When it stands across, [LayoutBuilder.productReach] records the box it was let stand in, which the picture rules read it against.
 */
private fun LayoutBuilder.acrossBox(
    window: Box,
    backdrop: Layer.Image,
    artboard: Box,
    room: Box,
    cut: ProductCut,
    usual: Box?
): Box? {
    if (!template.productBreaksOut)
        return null

    val lines = productSeamLines()

    if (lines.isEmpty())
        return null

    val grown = acrossSeam(window, lines, PRODUCT_BREAKOUT * frame.u)
    val across = clearBox(
        window = grown,
        backdrop = backdrop,
        artboard = artboard,
        room = room,
        cut = cut,
        keepOffBadge = true,
        sized = window,
        ignoreWedge = true
    ) ?: return null

    if (usual != null && across.height < usual.height - EPSILON)
        return null

    val reach = intersect(grown, artboard) ?: return null
    val blocked = obstacles(layers.indexOf(backdrop), withBadge = true, ignoreWedge = true)
    val free = { box: Box ->
        val rect = Rectangle2D.Double(box.x, box.y, box.width, box.height)

        blocked.none { it.intersects(rect) }
    }
    val sides = lines.map { it.edge.side }
    val slid = slideAcross(across, window, sides, reach, frame.u, free) ?: return null
    val placed = standFurtherAcross(slid, window, sides, reach, frame.u, free)

    val gaps = seamGaps(placed, window, artboard, lines)

    if (gaps.any { abs(it) < PICTURE_MIN_MARGIN })
        return null

    if (gaps.any { it < 0.0 })
        productReach = reach

    return placed
}

/**
 * What the product keeps clear of, each grown by [CLEARANCE]: the layers after the picture at [pictureIndex] that are
 * drawn over it, and the copy.
 */
private fun LayoutBuilder.obstacles(pictureIndex: Int, withBadge: Boolean, ignoreWedge: Boolean): List<OutlineArea> {
    val grow = CLEARANCE * frame.u
    val boxes = buildList {
        addAll(this@obstacles.copyBoxes)
        this@obstacles.layers.filter { it is Layer.Text || it is Layer.Cta }.mapTo(this) { turnedAbout(layerBox(it), it) }
        this@obstacles.layers.mapNotNullTo(this) { layer ->
            when (layer) {
                is Layer.Badge -> if (withBadge) {
                    val badgeBox = Box(
                        x = layer.x,
                        y = layer.y,
                        width = layer.width,
                        height = layer.height
                    )
                    turned(badgeBox, layer.rotation)
                } else {
                    null
                }
                is Layer.Logo -> Box(
                    x = layer.x,
                    y = layer.y,
                    width = layer.width,
                    height = layer.height
                )
                else -> null
            }
        }
    }
    val areas = boxes
        .map { OutlineArea(Rectangle2D.Double(it.x - grow, it.y - grow, it.width + 2 * grow, it.height + 2 * grow)) }
        .toMutableList()

    for (layer in layers.drop(pictureIndex + 1)) {
        if (layer !is Layer.Shape || !layer.visible || isBannerSlot(layer.slot) || isMarkSlot(layer.slot) || isRiderLayer(layer.slot))
            continue

        // The wedge of a loud style's split is no obstacle: the product stands over the seam, as the reference designs stand it over the bands.
        if (ignoreWedge && layer.slot.orEmpty().startsWith("seam-wedge-"))
            continue

        val outline = outlineOf(layer)
        val fill = layer.fill
        val line = layer.stroke?.takeIf { fill == null && it.width > 0.0 && layer.opacity > 0.0 }

        when {
            fill is Fill.Solid && layer.opacity >= OBSTACLE_OPACITY -> {
                areas += grown(outline = outline, width = 2 * grow, filled = true)
            }
            line != null -> areas += grown(outline = outline, width = line.width + 2 * grow, filled = false)
        }
    }

    return areas
}

/** [outline] with a band of [width] along its edge added ([filled] keeps its inside; a line is only the band). */
private fun grown(outline: Shape, width: Double, filled: Boolean): OutlineArea {
    val band = OutlineArea(BasicStroke(width.toFloat()).createStrokedShape(outline))
    return if (filled) OutlineArea(outline).apply { add(band) } else band
}

/** The outline of [layer] as it is drawn, turned about its center. */
private fun outlineOf(layer: Layer.Shape): Shape {
    val box = Box(
        x = layer.x,
        y = layer.y,
        width = layer.width,
        height = layer.height
    )
    val shape = shapePath(
        kind = layer.shape,
        box = box,
        cornerRadius = layer.cornerRadius,
        points = layer.points
    )

    if (layer.rotation == 0.0)
        return shape

    return AffineTransform
        .getRotateInstance(Math.toRadians(layer.rotation), box.x + box.width / 2, box.y + box.height / 2)
        .createTransformedShape(shape)
}
