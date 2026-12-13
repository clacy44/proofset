package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.seam.SeamKind

/**
 * How far, in pixels, the wedge reaches past the window's edge into the ground, which is its own color: the picture's
 * edge and the wedge's would otherwise each cover part of the edge's last pixel, and the ground would show through as a
 * hairline.
 */
internal const val WEDGE_BLEED = 1.0

/**
 * The wedge of [line]: the region between its edge and the seam on the photograph's side, filled with the seam's ground
 * color, as one polygon layer ("seam-wedge-<side>") drawn after the picture and cut to the artboard, with a bleed of
 * [WEDGE_BLEED] pixels past the edge into the ground. An arc is sampled as SeamLine.segments says (no chord more than
 * [ARC_CHORD_ERROR] from it), at most [ARC_MAX_SEGMENTS] + 3 points. A straight seam has no wedge, and neither has a line
 * drawn with no reach (SeamYield.kt).
 */
internal fun seamWedge(line: SeamLine, frame: Frame): List<Layer.Shape> {
    if (line.spec.shape == SeamKind.STRAIGHT || line.reach <= 0.0)
        return emptyList()

    val edge = line.edge
    val outline = buildList {
        add(edge.at(0.0) + edge.normal * -WEDGE_BLEED)
        addAll(line.curve(0.0, 1.0, line.segments(0.0, 1.0) + 1))
        add(edge.at(1.0) + edge.normal * -WEDGE_BLEED)
    }
    val side = edge.side.name.lowercase()

    return polygonLayers(
        slot = "seam-wedge-$side",
        name = "Seam wedge $side",
        points = outline,
        frame = frame,
        fill = Fill.Solid(line.spec.ground),
        stroke = null,
        opacity = 1.0
    )
}
