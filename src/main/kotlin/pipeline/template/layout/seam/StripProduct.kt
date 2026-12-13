package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.HeroSubject
import io.github.clacy44.creative.pipeline.template.plan.fit.PICTURE_FIT_MARGIN
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MIN_MARGIN

/** The step the zoom goes down by when the product does not stand whole at the template's own zoom. */
private const val STRIP_ZOOM_STEP = 0.05

/** The gaps the product keeps from every edge of the strip's picture window, as shares of the window's width and height, tried in turn: the fit's, the rules' and none. */
private val stripMargins = listOf(PICTURE_FIT_MARGIN, PICTURE_MIN_MARGIN, 0.0)

/** How far a drawn product may lie outside its window and still be taken to lie inside it (rounding). */
private const val STRIP_EDGE_TOLERANCE = 1e-6

/** Whether the drawn product [box] lies inside [window] with the share [margin] of the window's width and height left on every side. */
private fun standsWhole(box: Box, window: Box, margin: Double): Boolean {
    val across = margin * window.width
    val down = margin * window.height

    return box.x >= window.x + across - STRIP_EDGE_TOLERANCE &&
        box.y >= window.y + down - STRIP_EDGE_TOLERANCE &&
        box.x + box.width <= window.x + window.width - across + STRIP_EDGE_TOLERANCE &&
        box.y + box.height <= window.y + window.height - down + STRIP_EDGE_TOLERANCE
}

/**
 * The crop of a strip's single photograph in [window] that draws the located [subject] whole: the focus is the middle of the product, so that the product is
 * centered along the axis the window crops where it fits, and the zoom is the template's own ([base]) or, where the window is too low for the product at that zoom, the
 * largest below it at which the product fits, down to the least the engine draws (1.0: it draws no picture smaller than its window). The gap kept from the edges is the
 * fit's first, then the rules', then none. Null when even the least zoom cannot hold the product (a window lower than the product is tall), which leaves the template's own crop.
 */
internal fun stripWholeCrop(window: Box, base: Crop, subject: HeroSubject): Crop? {
    val middleX = subject.x + subject.w / 2
    val middleY = subject.y + subject.h / 2
    val top = base.zoom.coerceAtLeast(1.0)
    val zooms = generateSequence(top) { it - STRIP_ZOOM_STEP }.takeWhile { it > 1.0 + STRIP_EDGE_TOLERANCE }.toList() + 1.0

    return stripMargins.firstNotNullOfOrNull { margin ->
        zooms.firstNotNullOfOrNull { zoom ->
            val crop = Crop(middleX, middleY, zoom)

            crop.takeIf { standsWhole(subjectBox(subject, window, it), window, margin) }
        }
    }
}
