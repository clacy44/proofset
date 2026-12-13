package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.layout.seam.OUTLINE_MIN_ACROSS
import kotlin.math.abs
import kotlin.math.min

/** The margins, as shares of the photograph's window's shorter side, at which a border is laid inside the window, tried in this order. */
internal val FRAME_INSET_MARGINS: List<Double> = listOf(0.04, 0.06)

/** The least a frame's margin may be, in strokes: a border closer to the window's edge than two strokes lies against the edge and does not read as a frame inset in it. */
internal const val FRAME_LEAST_MARGIN_STROKES = 2.0

/** The share of a located product's width and height that its box is grown by on every side before a frame is kept clear of it: a located box is approximate. */
internal const val FRAME_PRODUCT_PAD = 0.03

/** [box] grown by [share] of its width and height on every side. */
internal fun Box.padded(share: Double): Box = Box(x - share * width, y - share * height, width * (1 + 2 * share), height * (1 + 2 * share))

/** Whether the line of [frame], [stroke] wide and with [clearance] on each side of it, shares any area with [box]. */
internal fun frameLineMeets(frame: Box, stroke: Double, clearance: Double, box: Box): Boolean {
    val half = stroke / 2 + clearance
    val sides = listOf(
        Box(frame.x - half, frame.y - half, frame.width + 2 * half, 2 * half),
        Box(frame.x - half, frame.y + frame.height - half, frame.width + 2 * half, 2 * half),
        Box(frame.x - half, frame.y - half, 2 * half, frame.height + 2 * half),
        Box(frame.x + frame.width - half, frame.y - half, 2 * half, frame.height + 2 * half)
    )

    return sides.any { intersect(it, box) != null }
}

/**
 * Whether a side of [frame] would run along an edge of [box] and double it: the side is parallel to the edge, its line (the stroke's half width and [clearance] on each side) reaches the
 * edge, and it lies along more than half of the edge's length. A line that crosses an edge at a right angle, or passes over a corner, is no doubling: a plate or a badge lies over the frame and
 * the frame's line passes under it, which is how a designer sets one on the corner of a framed photograph.
 */
internal fun frameRunsAlong(frame: Box, stroke: Double, clearance: Double, box: Box): Boolean {
    val reach = stroke / 2 + clearance
    val across = min(frame.x + frame.width, box.x + box.width) - maxOf(frame.x, box.x)
    val down = min(frame.y + frame.height, box.y + box.height) - maxOf(frame.y, box.y)
    val horizontal = listOf(frame.y, frame.y + frame.height).any { side -> listOf(box.y, box.y + box.height).any { abs(side - it) <= reach } }
    val vertical = listOf(frame.x, frame.x + frame.width).any { side -> listOf(box.x, box.x + box.width).any { abs(side - it) <= reach } }

    return (horizontal && across > box.width / 2) || (vertical && down > box.height / 2)
}

/**
 * A border of [window] at one even margin, [stroke] wide, that covers none of [avoid] (the words and the button, and the located product's box grown by [FRAME_PRODUCT_PAD]) and that runs along no edge
 * of [edges] (the logo's plate and the badge, which are drawn over the frame: [frameRunsAlong]): the first of [FRAME_INSET_MARGINS] whose border is clear, as the box the stroke runs along. Null when none is
 * clear, when a margin is under [FRAME_LEAST_MARGIN_STROKES] strokes, or when the border would not read as a frame of the window ([readsAsFrame]) or its shorter side is under [OUTLINE_MIN_ACROSS] strokes,
 * which is the case of a window too small to hold one.
 */
internal fun insetFrameOf(window: Box, stroke: Double, clearance: Double, avoid: List<Box>, edges: List<Box> = emptyList()): Box? {
    val short = min(window.width, window.height)

    return FRAME_INSET_MARGINS.firstNotNullOfOrNull { share ->
        val margin = share * short
        val frame = Box(window.x + margin, window.y + margin, window.width - 2 * margin, window.height - 2 * margin)
        val usable = margin >= FRAME_LEAST_MARGIN_STROKES * stroke && frame.width > 0.0 && frame.height > 0.0 && min(frame.width, frame.height) >= OUTLINE_MIN_ACROSS * stroke && readsAsFrame(frame, window)

        frame.takeIf { usable && avoid.none { box -> frameLineMeets(frame, stroke, clearance, box) } && edges.none { box -> frameRunsAlong(frame, stroke, clearance, box) } }
    }
}
