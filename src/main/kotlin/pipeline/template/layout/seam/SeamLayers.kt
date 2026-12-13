package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.HeroSpec
import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.layout.intersect
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import io.github.clacy44.creative.pipeline.template.seam.SeamSpec

/**
 * The seam line of each edge the seam of a layout lies on, from the final box of its hero at the size being built: the
 * hero box cut to the artboard, then its inner edges (SeamEdge.kt). Empty when there is no seam or no hero, when the
 * picture has a mask (a masked window's edge is its mask), or when the window has no edge for a seam.
 */
internal fun seamLines(seam: SeamSpec?, hero: HeroSpec?, frame: Frame): List<SeamLine> {
    if (seam == null || hero == null || hero.mask != null)
        return emptyList()

    val artboard = Box(
        x = 0.0,
        y = 0.0,
        width = frame.width,
        height = frame.height
    )
    val window = intersect(artboard, frame.box(hero.box)) ?: return emptyList()

    return seamEdges(window, frame.width, frame.height).map { SeamLine(it, seam) }
}

/**
 * The layers of the seam of a layout, drawn after the picture: those of the overload that takes the seam's lines, for the
 * lines [seamLines] finds, with no box for an outline to keep clear of.
 */
internal fun seamLayers(seam: SeamSpec?, hero: HeroSpec?, frame: Frame): List<Layer.Shape> =
    seamLayers(seam, seamLines(seam, hero, frame), frame, emptyList())

/**
 * The layers of [seam] on [lines] (see [seamLines]): the wedge of each inner edge, then the riders that are drawn
 * ([drawnRiders]) in the order the seam lists them, which ride the first inner edge. An outline keeps its stroke clear of
 * every box of [keepOff]. Each is a polygon on the artboard.
 */
internal fun seamLayers(seam: SeamSpec?, lines: List<SeamLine>, frame: Frame, keepOff: List<Box>): List<Layer.Shape> =
    if (seam == null || lines.isEmpty()) {
        emptyList()
    } else {
        seamLayers(seam, lines, drawnRiders(seam, lines.first(), frame), frame, keepOff)
    }

/**
 * The layers of [seam] on [lines], which may have yielded to the product (SeamYield.kt): the wedge of each inner edge,
 * then the [riders] given, in their order, on the first inner edge. An outline keeps its stroke clear of every box of
 * [keepOff]. Each is a polygon on the artboard.
 */
internal fun seamLayers(
    seam: SeamSpec?,
    lines: List<SeamLine>,
    riders: List<RiderSpec>,
    frame: Frame,
    keepOff: List<Box>
): List<Layer.Shape> {
    if (seam == null || lines.isEmpty())
        return emptyList()

    return buildList {
        for (line in lines)
            addAll(seamWedge(line, frame))

        for (rider in riders)
            addAll(riderLayers(rider, lines.first(), frame, keepOff))
    }
}

/** The layers of [rider] on [line]. */
private fun riderLayers(rider: RiderSpec, line: SeamLine, frame: Frame, keepOff: List<Box>): List<Layer.Shape> = when (rider.kind) {
    RiderShape.BAND, RiderShape.GHOST -> riderBand(rider, line, frame)
    RiderShape.OUTLINE -> riderOutline(rider, line, frame, keepOff)
    RiderShape.ECHO -> riderEcho(rider, line, frame)
    RiderShape.SWATH -> riderSwath(rider, line, frame)
    RiderShape.DOTS -> riderDots(rider, line, frame)
}
