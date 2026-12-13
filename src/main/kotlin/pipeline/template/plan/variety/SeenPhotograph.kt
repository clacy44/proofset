package io.github.clacy44.creative.pipeline.template.plan.variety

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.PICTURE_WINDOW_SLOTS
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.artboardOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.boxOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.intersection
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.isRiderBand
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.maskOutline
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.opacityAt
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.outlineOf
import java.awt.Shape
import java.awt.geom.Point2D

/** How many cells a side the photograph's window is cut into to find what of it is seen; a person sees the answer to within one cell, a 48th of the window. */
internal const val SEEN_GRID = 48

/** How opaque a panel over the photograph must be, from 0 to 1, to hide the photograph for a person: half. A fade hides from the line where it reaches half, toward its solid side. */
internal const val SEEN_COVER_OPACITY = 0.5

/** A panel drawn over the photograph, with the fill that says how opaque it is where. */
private class Panel(
    val layer: Layer.Shape,
    val fill: Fill,
    val outline: Shape,
    val box: Box
) {

    /** Whether the panel hides what lies under [point]: the point is on the panel and the panel is at least [SEEN_COVER_OPACITY] opaque there. */
    fun hides(point: Point2D): Boolean = outline.contains(point) && layer.opacity * opacityAt(fill, box, point) >= SEEN_COVER_OPACITY
}

/**
 * The part of a document's photograph that a person sees: [box] is the smallest box that holds it (null when none is seen), [share] is
 * the seen area over the frame's area, and [cells] are the small boxes that make up what is seen.
 */
internal class SeenPhotograph(
    val box: Box?,
    val share: Double,
    private val cells: List<Box>
) {

    /** The part of [other], from 0 to 1, that lies on the seen photograph. */
    fun partUnder(other: Box): Double {
        val area = other.width * other.height

        if (area <= 0.0)
            return 0.0

        return cells.sumOf { cell -> intersection(cell, other)?.let { it.width * it.height } ?: 0.0 } / area
    }
}

/** What a document shows when it has no photograph, or none that a person sees. */
private val NO_PHOTOGRAPH = SeenPhotograph(box = null, share = 0.0, cells = emptyList())

/**
 * The photograph of [document] as a person sees it: the window of its hero (or backdrop) picture on the frame, inside the picture's own mask, without the
 * parts that a panel drawn over it hides ([SEEN_COVER_OPACITY]). The bands of a seam's rider are not panels. Words, the logo and the badge do not hide
 * the photograph either. The window is read as the picture rules read it ([boxOf], [maskOutline], [outlineOf], [opacityAt]), and no second geometry is made.
 */
internal fun seenPhotographOf(document: CreativeDocument): SeenPhotograph {
    val hero = document.layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot in PICTURE_WINDOW_SLOTS && it.visible } ?: return NO_PHOTOGRAPH
    val frame = artboardOf(document)
    val window = intersection(boxOf(hero), frame) ?: return NO_PHOTOGRAPH
    val mask = maskOutline(hero)
    val panels = document.layers
        .drop(document.layers.indexOf(hero) + 1)
        .filterIsInstance<Layer.Shape>()
        .filter { it.visible && !isRiderBand(it) }
        .mapNotNull { layer -> layer.fill?.let { Panel(layer, it, outlineOf(layer), boxOf(layer)) } }
    val cellWidth = window.width / SEEN_GRID
    val cellHeight = window.height / SEEN_GRID
    val cells = buildList {
        for (row in 0 until SEEN_GRID)
            for (column in 0 until SEEN_GRID) {
                val cell = Box(window.x + column * cellWidth, window.y + row * cellHeight, cellWidth, cellHeight)
                val center = Point2D.Double(cell.x + cellWidth / 2, cell.y + cellHeight / 2)

                if ((mask == null || mask.contains(center)) && panels.none { it.hides(center) })
                    add(cell)
            }
    }

    if (cells.isEmpty())
        return NO_PHOTOGRAPH

    val left = cells.minOf { it.x }
    val top = cells.minOf { it.y }
    val right = cells.maxOf { it.x + it.width }
    val bottom = cells.maxOf { it.y + it.height }

    return SeenPhotograph(
        box = Box(left, top, right - left, bottom - top),
        share = cells.size * cellWidth * cellHeight / (frame.width * frame.height),
        cells = cells
    )
}
