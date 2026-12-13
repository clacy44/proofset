package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.render.Box

/** The side of a seal (a round or a burst badge) of a directed design, as a share of the artboard's short side: one relative size at every size. */
internal const val SEAL_SHARE = 1.0 / 6

/**
 * The square a seal is drawn in: [SEAL_SHARE] of the short side of [frame] on a side, set in [area] at the corner nearest the frame's corner (the right edge of the area when
 * its center lies in the right half of the frame, else the left; the bottom when it lies in the lower half, else the top).
 */
internal fun sealBox(area: Box, frame: Frame): Box {
    val side = SEAL_SHARE * frame.u
    val x = if (area.x + area.width / 2 >= frame.width / 2) area.x + area.width - side else area.x
    val y = if (area.y + area.height / 2 >= frame.height / 2) area.y + area.height - side else area.y

    return Box(x, y, side, side)
}
