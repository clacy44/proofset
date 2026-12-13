package io.github.clacy44.creative.pipeline.template.plan.truth

import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.layout.seam.FrameCorner
import kotlin.math.max
import kotlin.math.min

/**
 * The corner of [frame] that [box] lies at: the quadrant of the center of the part of [box] inside the frame (so that a stroke that runs out
 * of the frame is read where it shows), or null when no part of it is inside.
 */
internal fun cornerOf(box: Box, frame: Box): FrameCorner? {
    val left = max(box.x, frame.x)
    val right = min(box.x + box.width, frame.x + frame.width)
    val top = max(box.y, frame.y)
    val bottom = min(box.y + box.height, frame.y + frame.height)

    if (right <= left || bottom <= top)
        return null

    val atRight = (left + right) / 2 >= frame.x + frame.width / 2
    val atBottom = (top + bottom) / 2 >= frame.y + frame.height / 2

    return FrameCorner.entries.first { it.atRight == atRight && it.atBottom == atBottom }
}
