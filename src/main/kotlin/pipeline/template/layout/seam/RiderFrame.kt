package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.layout.OUTLINE_FRAME_ASPECT
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import io.github.clacy44.creative.pipeline.template.seam.SeamKind

/**
 * [riders] with each outline that lies on a straight [line] given the length of a frame: an outline reaches [OUTLINE_PHOTO_REACH] of the window's extent into the photograph, so
 * one that spans the whole seam of a wide or tall window is a strip as long as the window and a seventh as deep, which reads as a fault and not as a frame. Its span is cut to the length
 * at which its shorter side is [OUTLINE_FRAME_ASPECT] of its longer (the span stays centered where the rider was written), and a span that is already shorter is kept. The other riders, and
 * the outlines of a diagonal or an arc seam (a hairline that follows the seam, never a frame), are returned as they are.
 */
internal fun framedRiders(riders: List<RiderSpec>, line: SeamLine, frame: Frame): List<RiderSpec> {
    if (line.spec.shape != SeamKind.STRAIGHT || line.edge.length <= 0.0)
        return riders

    val across = OUTLINE_PHOTO_REACH * line.edge.depth - outlineStroke(frame)
    val longest = across / OUTLINE_FRAME_ASPECT / line.edge.length

    return riders.map { if (it.kind == RiderShape.OUTLINE && it.length > longest) it.copy(length = longest) else it }
}
