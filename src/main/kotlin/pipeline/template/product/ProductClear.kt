package io.github.clacy44.creative.pipeline.template.product

import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.template.layout.CLEARANCE
import io.github.clacy44.creative.pipeline.template.layout.LayoutBuilder
import io.github.clacy44.creative.pipeline.template.layout.PRODUCT_EDGE_BAND
import io.github.clacy44.creative.pipeline.template.layout.isBannerSlot
import io.github.clacy44.creative.pipeline.template.layout.overlaps
import io.github.clacy44.creative.pipeline.template.layout.turned
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.sizeFloor
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_COVER_OPACITY
import java.awt.BasicStroke
import java.awt.Shape
import java.awt.geom.AffineTransform
import java.awt.geom.Area as OutlineArea
import java.awt.geom.Rectangle2D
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
 * a banner are not obstacles: [LayoutBuilder.dropBannerDevices] takes out the ones that meet the product; and in a
 * banner of a made design the product keeps to the outer part of its window and the badge is not an obstacle but goes
 * when it meets the product.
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
    val wideBanner = (shape == AspectClass.WIDE || shape == AspectClass.STRIP) &&
        template.layouts[shape]?.bannerPicture != null
    val madeBanner = bannerShare != null || wideBanner
    val room = if (madeBanner && window.x + window.width / 2 > frame.width / 2) {
        Box(
            x = window.x + PRODUCT_EDGE_BAND * frame.width,
            y = 0.0,
            width = window.width - PRODUCT_EDGE_BAND * frame.width,
            height = frame.height
        )
    } else {
        artboard
    }

    val clear = clearBox(
        window = window,
        backdrop = backdrop,
        artboard = artboard,
        room = room,
        cut = cut,
        keepOffBadge = !madeBanner
    )
    if (clear != null) {
        layers[layers.indexOf(product)] = product.copy(
            x = clear.x,
            y = clear.y,
            width = clear.width,
            height = clear.height
        )
        dropBadgeUnder(madeBanner, clear)
        return
    }

    val productBox = Box(
        x = product.x,
        y = product.y,
        width = product.width,
        height = product.height
    )
    dropBadgeUnder(madeBanner, productBox)
}

/** In a banner of a made design a badge that meets the product [at] is left out, as a picture too small for both is. */
private fun LayoutBuilder.dropBadgeUnder(madeBanner: Boolean, at: Box) {
    if (!madeBanner) return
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

private fun LayoutBuilder.clearBox(
    window: Box,
    backdrop: Layer.Image,
    artboard: Box,
    room: Box,
    cut: ProductCut,
    keepOffBadge: Boolean
): Box? {
    val wideRoom = productRoom(window, backdrop.mask, room) ?: return null

    val center = wideRoom.bounds2D
    val toCenter = AffineTransform.getTranslateInstance(center.centerX, center.centerY).apply {
        scale(CLEAR_ROOM_SHARE, CLEAR_ROOM_SHARE)
        translate(-center.centerX, -center.centerY)
    }
    val allowed = wideRoom.createTransformedArea(toCenter)

    val bounds = allowed.bounds2D
    val blocked = obstacles(layers.indexOf(backdrop), keepOffBadge)
    val cellWidth = bounds.width / ROOM_GRID
    val cellHeight = bounds.height / ROOM_GRID

    // counts[(row + 1) * (ROOM_GRID + 1) + column + 1]: the blocked cells above and left of the cell, so that a block
    // of cells is counted in four reads.
    val counts = IntArray((ROOM_GRID + 1) * (ROOM_GRID + 1))
    for (row in 0 until ROOM_GRID) {
        for (column in 0 until ROOM_GRID) {
            val cell = Rectangle2D.Double(
                bounds.x + column * cellWidth,
                bounds.y + row * cellHeight,
                cellWidth,
                cellHeight
            )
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
                    if (blockedIn(row0, row1, column0, column1) > 0) break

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
    val high = floor(bestHeight)
    val wide = high * aspect
    if (high <= 0.0) return null

    val placed = Box(
        x = rect.x + (rect.width - wide) / 2,
        y = rect.y + (rect.height - high) / 2,
        width = wide,
        height = high
    )
    val shortSide = min(
        min(window.x + window.width, artboard.x + artboard.width) - max(window.x, artboard.x),
        min(window.y + window.height, artboard.y + artboard.height) - max(window.y, artboard.y)
    )
    val shape = aspectClassOf(format.width, format.height)
    val size = max(placed.width, placed.height)
    val tooSmallInWindow = size < MIN_SHARE_OF_WINDOW * shortSide
    val tooSmallOnArtboard = max(placed.width / frame.width, placed.height / frame.height) < sizeFloor(shape)
    if (tooSmallInWindow || tooSmallOnArtboard) return null

    return placed
}

private const val EPSILON = 1e-9

/**
 * What the product keeps clear of, each grown by [CLEARANCE]: the layers after the picture at [pictureIndex] that are
 * drawn over it, and the copy.
 */
private fun LayoutBuilder.obstacles(pictureIndex: Int, withBadge: Boolean): List<OutlineArea> {
    val grow = CLEARANCE * frame.u
    val boxes = buildList {
        addAll(this@obstacles.copyBoxes)
        this@obstacles.layers.filter { it is Layer.Text || it is Layer.Cta }.mapTo(this) {
            Box(
                x = it.x,
                y = it.y,
                width = it.width,
                height = it.height
            )
        }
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
        if (layer !is Layer.Shape || !layer.visible || isBannerSlot(layer.slot)) continue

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
    if (layer.rotation == 0.0) return shape

    return AffineTransform
        .getRotateInstance(Math.toRadians(layer.rotation), box.x + box.width / 2, box.y + box.height / 2)
        .createTransformedShape(shape)
}
