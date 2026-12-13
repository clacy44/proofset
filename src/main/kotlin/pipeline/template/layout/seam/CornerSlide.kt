package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.plan.rules.subject

/** How far a slide steps, as a share of the short side. */
internal const val SLIDE_STEP = 0.05

/** How far a slid stroke keeps from the frame's two edges across its slide, and from the seam's layers and the window it does not cross, as a share of the short side. */
internal const val SLIDE_EDGE_GAP = 0.06

/** A stroke that slid along an edge of its corner: the part, the edge, how far it slid and the reach it fits at, all in pixels. */
internal class SlidStroke(val part: CornerPart, val edge: SlideEdge, val slid: Double, val reach: Double)

/**
 * The stroke at [corner] slid along one of its own corner's two edges to where it fits at a reach of [reaches] at or above the floor: the largest
 * reach first, the frame's long side first, and of the slides that pass the middle one (so that the stroke does not hug what refused the smaller
 * ones). A slide passes when [refusedBy] has no cause for the part, the part keeps [SLIDE_EDGE_GAP] off both edges across its slide, does not meet a
 * stroke already [placed], and keeps off the seam's layers and the window ([seam]) or crosses each wholly ([clearOfSeam]). Null when none passes.
 */
internal fun slideStroke(
    corner: FrameCorner,
    frame: Frame,
    reaches: List<Double>,
    floor: Double,
    placed: List<CornerPart>,
    seam: List<Box>,
    refusedBy: (CornerPart) -> String?
): SlidStroke? {
    val step = SLIDE_STEP * frame.u
    val gap = SLIDE_EDGE_GAP * frame.u
    val edges = if (frame.width >= frame.height) listOf(SlideEdge.ALONG_HORIZONTAL, SlideEdge.ALONG_VERTICAL) else listOf(SlideEdge.ALONG_VERTICAL, SlideEdge.ALONG_HORIZONTAL)

    for (reach in reaches.filter { it >= floor })
        for (edge in edges) {
            val length = if (edge == SlideEdge.ALONG_HORIZONTAL) frame.width else frame.height
            val passing = generateSequence(1) { it + 1 }
                .map { it * step }
                .takeWhile { it + reach <= length }
                .mapNotNull { slid ->
                    val part = swathStroke(corner, reach, frame, FIT_STROKE_THICKNESS, Slide(edge, slid)) ?: return@mapNotNull null

                    val across = if (edge == SlideEdge.ALONG_HORIZONTAL) {
                        part.box.x >= gap && frame.width - (part.box.x + part.box.width) >= gap
                    } else {
                        part.box.y >= gap && frame.height - (part.box.y + part.box.height) >= gap
                    }

                    val ok = across && refusedBy(part) == null && placed.none { part.meets(it.box, 0.0) } && clearOfSeam(part.box, seam, gap)

                    if (ok) slid to part else null
                }
                .toList()

            if (passing.isNotEmpty()) {
                val (slid, part) = passing[passing.size / 2]

                return SlidStroke(part, edge, slid, reach)
            }
        }

    return null
}

/** What a stroke that slid at a reach under the floor adds to the edge it enters by, so that the sentence says it is smaller than it asks for. */
internal const val SMALLER_WORDS = " (smaller)"

/** The edge of the frame a stroke of [corner] slid along [edge] enters by, in words: "top edge", "bottom edge", "left edge" or "right edge". */
internal fun entryWords(corner: FrameCorner, edge: SlideEdge): String = when (edge) {
    SlideEdge.ALONG_HORIZONTAL -> if (corner.atBottom) "bottom edge" else "top edge"
    SlideEdge.ALONG_VERTICAL -> if (corner.atRight) "right edge" else "left edge"
}

/**
 * The sentence, in the form of the laws' notes about a corner mark, that says a swath of [shape] slid along an edge: the edges it enters by in [entered]
 * (from [entryWords], with [SMALLER_WORDS] for a stroke drawn under the floor of its class, which the sentence says of those edges alone); null when none slid.
 */
internal fun slideSentence(shape: AspectClass, entered: List<String>): String? {
    if (entered.isEmpty())
        return null

    val small = entered.filter { it.endsWith(SMALLER_WORDS) }.map { it.removeSuffix(SMALLER_WORDS) }.distinct()
    val full = entered.filter { !it.endsWith(SMALLER_WORDS) }.distinct()
    val along = { edges: List<String> -> "along the " + edges.joinToString(" and the ") }

    // The qualifier stands with the edges it is true of: a stroke at the floor or above and one under it are not both smaller.
    val where = when {
        small.isEmpty() -> " " + along(full)
        full.isEmpty() -> ", smaller than it asks for, ${along(small)}"
        else -> " ${along(full)} and, smaller than it asks for, ${along(small)}"
    }

    return "The ${shape.subject} draws the swath$where: the corner it asks for would meet the words, the button, the logo, the badge or the product."
}

/**
 * Whether [box], the bounds of a slid stroke, keeps [gap] off each box of [seam] (the window and the seam's own layers), or lies in it, or crosses
 * each edge of it that it meets wholly: with [gap] of the stroke on both sides of that edge, so that no sliver of ground or photograph is left between.
 */
internal fun clearOfSeam(box: Box, seam: List<Box>, gap: Double): Boolean = seam.all { other ->
    val meets = box.x < other.x + other.width && other.x < box.x + box.width && box.y < other.y + other.height && other.y < box.y + box.height

    if (!meets)
        box.x >= other.x + other.width + gap || box.x + box.width <= other.x - gap || box.y >= other.y + other.height + gap || box.y + box.height <= other.y - gap
    else {
        val vertical = listOf(other.x, other.x + other.width).filter { it > box.x && it < box.x + box.width }
        val horizontal = listOf(other.y, other.y + other.height).filter { it > box.y && it < box.y + box.height }

        vertical.all { it - box.x >= gap && box.x + box.width - it >= gap } && horizontal.all { it - box.y >= gap && box.y + box.height - it >= gap }
    }
}
