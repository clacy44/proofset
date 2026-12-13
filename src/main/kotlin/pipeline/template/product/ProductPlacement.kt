package io.github.clacy44.creative.pipeline.template.product

import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.Mask
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.contained
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import java.awt.geom.AffineTransform
import java.awt.geom.Area
import java.awt.geom.Point2D
import java.awt.geom.Rectangle2D
import kotlin.math.max

/**
 * How much of the room a window leaves is used for the product: the product keeps this share of it clear of the
 * window's edge and of its frame.
 */
private const val ROOM_SHARE = 0.94

private const val FIT_STEPS = 24

/** The smallest share of its own size the product is shrunk to before another center is tried. */
private const val MIN_FIT_SCALE = 0.05

/**
 * Where the product alone is drawn when its picture is the one in [window] (the Backdrop layer's box, with its [crop]
 * and [mask]) on [artboard]. The cut-out stood at ([cut].x, [cut].y) in a canvas of [cut].canvasWidth x
 * [cut].canvasHeight; the window shows that canvas as a cover picture does (the renderer's coverSource), so the product
 * lands on the pixels where it stood in the photograph it was cut from. When that box is not inside the window's
 * outline and the artboard (shrunk to [ROOM_SHARE] about its center) the product is scaled down until it is: about its
 * own center moved into the room, else about the room's center.
 */
fun placeProduct(window: Box, crop: Crop, mask: Mask?, cut: ProductCut, artboard: Box): Box {
    val canvasWidth = max(1, cut.canvasWidth).toDouble()
    val canvasHeight = max(1, cut.canvasHeight).toDouble()
    val ratio = max(window.width / canvasWidth, window.height / canvasHeight) * max(crop.zoom, 1.0)
    val shownWidth = window.width / ratio
    val shownHeight = window.height / ratio
    val left = (crop.focusX * canvasWidth - shownWidth / 2).coerceIn(0.0, max(0.0, canvasWidth - shownWidth))
    val top = (crop.focusY * canvasHeight - shownHeight / 2).coerceIn(0.0, max(0.0, canvasHeight - shownHeight))
    val wanted = Box(
        x = window.x + (cut.x - left) * ratio,
        y = window.y + (cut.y - top) * ratio,
        width = max(1, cut.width) * ratio,
        height = max(1, cut.height) * ratio
    )

    // no room at all: nothing to keep the product inside of
    val allowed = productRoom(window, mask, artboard) ?: return wanted

    if (allowed.holds(wanted))
        return wanted

    val bounds = allowed.bounds2D
    val center = Point2D.Double(
        (wanted.x + wanted.width / 2).coerceIn(bounds.minX, bounds.maxX),
        (wanted.y + wanted.height / 2).coerceIn(bounds.minY, bounds.maxY)
    )
    val boundsBox = Box(
        x = bounds.x,
        y = bounds.y,
        width = bounds.width,
        height = bounds.height
    )

    return fitAbout(allowed, wanted, center)
        ?: fitAbout(allowed, wanted, Point2D.Double(bounds.centerX, bounds.centerY))
        ?: contained(wanted.width / wanted.height, boundsBox, HAlign.CENTER)
}

/**
 * Where the product may be drawn: the part of [window] inside its [mask] (the window's own box for none) that lies on
 * [artboard], shrunk to [ROOM_SHARE] about its center (across its width only where [shareY] is false: the rows a caller bounds itself are then used whole). Null when there is none.
 */
internal fun productRoom(window: Box, mask: Mask?, artboard: Box, shareY: Boolean = true): Area? {
    val windowBox = Rectangle2D.Double(window.x, window.y, window.width, window.height)
    val outline = mask?.let {
        shapePath(
            kind = it.shape,
            box = window,
            cornerRadius = it.cornerRadius,
            points = it.points
        )
    } ?: windowBox
    val artboardBox = Rectangle2D.Double(artboard.x, artboard.y, artboard.width, artboard.height)
    val room = Area(outline).apply { intersect(Area(artboardBox)) }

    val frame = room.bounds2D

    if (room.isEmpty || frame.width <= 0.0 || frame.height <= 0.0)
        return null

    val toCenter = AffineTransform.getTranslateInstance(frame.centerX, frame.centerY).apply {
        scale(ROOM_SHARE, if (shareY) ROOM_SHARE else 1.0)
        translate(-frame.centerX, -frame.centerY)
    }

    return room.createTransformedArea(toCenter)
}

private fun Area.holds(box: Box): Boolean = contains(box.x, box.y, box.width, box.height)

/**
 * [wanted] at the largest share of its size (by bisection) that [allowed] holds when centered on [center]; null when
 * even [MIN_FIT_SCALE] of it does not fit.
 */
private fun fitAbout(allowed: Area, wanted: Box, center: Point2D): Box? {
    fun at(share: Double) = Box(
        x = center.x - wanted.width * share / 2,
        y = center.y - wanted.height * share / 2,
        width = wanted.width * share,
        height = wanted.height * share
    )

    if (allowed.holds(at(1.0)))
        return at(1.0)

    var low = 0.0
    var high = 1.0
    repeat(FIT_STEPS) {
        val middle = (low + high) / 2

        if (allowed.holds(at(middle)))
            low = middle
        else
            high = middle
    }

    return if (low >= MIN_FIT_SCALE) at(low) else null
}
