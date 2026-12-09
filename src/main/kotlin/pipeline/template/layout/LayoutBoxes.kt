package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.defaultSafeArea
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.Anchor
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.evaluateLength
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The artboard a layout is computed on: its size, the unit u (the shorter side) and the safe area as a box. */
internal class Frame(
    val width: Double,
    val height: Double,
    val safe: Box
) {

    val u: Double = min(width, height)

    fun length(expression: String): Double = evaluateLength(expression, width, height)

    /** A box spec in artboard pixels, shrunk to its aspect when it has one (C.3). */
    fun box(spec: BoxSpec, aspect: Double? = spec.aspect): Box {
        val raw = Box(
            x = length(spec.x),
            y = length(spec.y),
            width = length(spec.w),
            height = length(spec.h)
        )

        return if (aspect == null) raw else shrinkToAspect(raw, aspect, spec.anchor)
    }
}

internal fun frameOf(format: Format): Frame {
    val safeArea = format.safeArea ?: defaultSafeArea(format.width, format.height)
    val safe = Box(
        x = safeArea.left,
        y = safeArea.top,
        width = format.width - safeArea.left - safeArea.right,
        height = format.height - safeArea.top - safeArea.bottom
    )

    return Frame(format.width.toDouble(), format.height.toDouble(), safe)
}

/** The largest box of width / height = [aspect] inside [box], placed by [anchor]. */
internal fun shrinkToAspect(box: Box, aspect: Double, anchor: Anchor): Box {
    val w = min(box.width, box.height * aspect)
    val h = w / aspect
    val dx = box.width - w
    val dy = box.height - h

    val x = when (anchor) {
        Anchor.TOP_LEFT, Anchor.LEFT, Anchor.BOTTOM_LEFT -> 0.0
        Anchor.TOP, Anchor.CENTER, Anchor.BOTTOM -> dx / 2
        Anchor.TOP_RIGHT, Anchor.RIGHT, Anchor.BOTTOM_RIGHT -> dx
    }

    val y = when (anchor) {
        Anchor.TOP_LEFT, Anchor.TOP, Anchor.TOP_RIGHT -> 0.0
        Anchor.LEFT, Anchor.CENTER, Anchor.RIGHT -> dy / 2
        Anchor.BOTTOM_LEFT, Anchor.BOTTOM, Anchor.BOTTOM_RIGHT -> dy
    }

    return Box(x = box.x + x, y = box.y + y, width = w, height = h)
}

/** The overlap of two boxes, or null when it is empty. */
internal fun intersect(a: Box, b: Box): Box? {
    val x0 = max(a.x, b.x)
    val y0 = max(a.y, b.y)
    val x1 = min(a.x + a.width, b.x + b.width)
    val y1 = min(a.y + a.height, b.y + b.height)

    return if (x1 - x0 > 0.0 && y1 - y0 > 0.0) {
        Box(
            x = x0,
            y = y0,
            width = x1 - x0,
            height = y1 - y0
        )
    } else {
        null
    }
}

/**
 * [box] moved inside [area], and cut to it on an axis where it is larger (C.3). With an [aspect] the cut box is shrunk
 * back to that shape, kept at the side [anchor] names, so a logo is never stretched.
 */
internal fun moveInside(box: Box, area: Box, aspect: Double? = null, anchor: Anchor = Anchor.CENTER): Box {
    val w = min(box.width, area.width)
    val h = min(box.height, area.height)

    // When the box is as large as the area on an axis, rounding can leave the upper bound a hair below the lower one;
    // the bound is then the lower one.
    val moved = Box(
        x = box.x.coerceIn(area.x, max(area.x, area.x + area.width - w)),
        y = box.y.coerceIn(area.y, max(area.y, area.y + area.height - h)),
        width = w,
        height = h
    )

    return if (aspect != null && (w < box.width || h < box.height)) shrinkToAspect(moved, aspect, anchor) else moved
}

/** The axis-aligned box that holds [box] turned by [degrees] about its center. */
internal fun turned(box: Box, degrees: Double): Box {
    val radians = Math.toRadians(degrees)
    val w = abs(box.width * cos(radians)) + abs(box.height * sin(radians))
    val h = abs(box.width * sin(radians)) + abs(box.height * cos(radians))

    return Box(
        x = box.x + (box.width - w) / 2,
        y = box.y + (box.height - h) / 2,
        width = w,
        height = h
    )
}

internal fun Box.overlaps(other: Box, margin: Double = 0.0): Boolean {
    val overlapsX = x < other.x + other.width + margin && other.x < x + width + margin
    val overlapsY = y < other.y + other.height + margin && other.y < y + height + margin

    return overlapsX && overlapsY
}
