package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.layout.CLEARANCE
import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import kotlin.math.max
import kotlin.math.min

/**
 * The reach below which the yielded seam gives up its lean and gives up the riders that reach into the photograph, as a
 * share of the window's extent along the edge's normal: while the reach that fits the product's gap is under it, and the
 * plan's is over it, the rider that adds the most to the band is thinned, shortened and at last taken out, and the seam yields again.
 */
internal const val SEAM_KEEP_LEAN = 0.10

/** The least a yielded reach is drawn at, in pixels; a smaller reach is drawn as none. */
internal const val SEAM_MIN_REACH_PX = 8.0

/** The least a yielded reach is drawn at, as a share of the window's extent along the normal; a smaller one is drawn as none. */
internal const val SEAM_MIN_REACH_SHARE = 0.02

/** How many times the reach is halved when the largest reach that fits is looked for. */
private const val YIELD_HALVINGS = 24

/**
 * What the seam of one line did to leave the product's box clear: the plan's reach ([planned]) and the reach drawn
 * ([drawn]), both in pixels, the product's gap to the edge ([gap]; null when the product does not face the edge's span
 * and the line is drawn as planned), the riders taken out ([dropped]) and the riders drawn thinner or shorter than the plan wrote
 * them ([thinned], as they are drawn).
 */
internal class LineYield(
    val planned: Double,
    val drawn: Double,
    val gap: Double?,
    val dropped: List<RiderSpec>,
    val thinned: List<RiderSpec> = emptyList()
)

/**
 * The seam as it is drawn once it has yielded to the product: [lines] with their drawn reach, the [riders] left on the
 * first line (the riders ride the first line only), and what each line did ([perLine], in the order of [lines]).
 */
internal class SeamYield(
    val lines: List<SeamLine>,
    val riders: List<RiderSpec>,
    val perLine: List<LineYield>
)

/** The four corners of [box]. */
private fun cornersOf(box: Box): List<Vec> = listOf(
    Vec(box.x, box.y),
    Vec(box.x + box.width, box.y),
    Vec(box.x, box.y + box.height),
    Vec(box.x + box.width, box.y + box.height)
)

/**
 * The part of [edge] that [box] faces, from 0 to 1 along the edge (the projection of the box on the edge, cut to the
 * edge), or null when the box lies beside the edge's span and faces none of it.
 */
internal fun facedSpan(box: Box, edge: SeamEdge): ClosedFloatingPointRange<Double>? {
    val along = cornersOf(box).map { ((it - edge.start) dot edge.direction) / edge.length }
    val from = max(0.0, along.min())
    val to = min(1.0, along.max())

    return if (from <= to) from..to else null
}

/** How far the nearest side of [box] lies from [edge] along the edge's normal; 0 when the box meets or crosses the edge. */
internal fun gapToEdge(box: Box, edge: SeamEdge): Double = max(0.0, cornersOf(box).minOf { (it - edge.start) dot edge.normal })

/** The smallest reach a yielded line is drawn at when it is not drawn straight: the larger of the pixels and the share. */
internal fun minimumReach(edge: SeamEdge): Double = max(SEAM_MIN_REACH_PX, SEAM_MIN_REACH_SHARE * edge.depth)

/**
 * The seam of [lines] and [riders] as it is drawn where the product (the subject of the single photograph) lies in
 * [subject], null when there is none. With no [subject] every line is drawn at its planned reach with its riders. With
 * one, each line yields (see [yieldLine]).
 */
internal fun seamYield(lines: List<SeamLine>, riders: List<RiderSpec>, subject: Box?, frame: Frame): SeamYield {
    if (subject == null || lines.isEmpty())
        return SeamYield(lines, riders, lines.map { LineYield(it.planned, it.reach, null, emptyList()) })

    val results = lines.mapIndexed { i, line -> yieldLine(line, if (i == 0) riders else emptyList(), subject, frame) }

    return SeamYield(
        lines = results.map { it.line },
        riders = results.first().riders,
        perLine = results.map { it.info }
    )
}

/** One line after it yielded: the line to draw, the riders left on it, and what it did. */
private class Yielded(val line: SeamLine, val riders: List<RiderSpec>, val info: LineYield)

/**
 * [line] drawn with the largest reach, from 0 to the plan's, at which the band over the part of the seam the [subject]
 * faces ([bandDepth] with the riders) and the clearance still lie within the subject's gap to the edge. The depth of the
 * band does not fall as the reach grows, so the reach is found by halving. When the subject faces none of the edge's span
 * the plan's reach is drawn. When the reach that fits is under [SEAM_KEEP_LEAN] of the window's depth while the plan's is
 * over it, the rider among the [riders] that adds the most to the band is drawn one weight thinner, then two, then shorter along
 * the seam from the end away from the product (RiderThinning.kt), and at last taken out, and the line yields again, until none is left. A
 * reach under [minimumReach] that was yielded is drawn as none, and the straight seam then keeps no rider whose band does
 * not fit the gap.
 */
private fun yieldLine(line: SeamLine, riders: List<RiderSpec>, subject: Box, frame: Frame): Yielded {
    val span = facedSpan(subject, line.edge) ?: return Yielded(line, riders, LineYield(line.planned, line.reach, null, emptyList()))

    val gap = gapToEdge(subject, line.edge)
    val room = CLEARANCE * frame.u
    val keep = SEAM_KEEP_LEAN * line.edge.depth
    val kept = RiderThinning(riders, line, frame)
    val dropped = mutableListOf<RiderSpec>()
    val away = (span.start + span.endInclusive) / 2

    fun fits(reach: Double): Boolean = bandDepth(line.drawnAt(reach), kept.riders, span.start, span.endInclusive, frame) + room <= gap

    while (true) {
        val found = when {
            fits(line.planned) -> line.planned
            !fits(0.0) -> 0.0
            else -> {
                var low = 0.0
                var high = line.planned
                repeat(YIELD_HALVINGS) {
                    val middle = (low + high) / 2

                    if (fits(middle))
                        low = middle
                    else
                        high = middle
                }

                low
            }
        }

        val drawn = if (found < line.planned && found < minimumReach(line.edge)) 0.0 else found
        val shed = (found < keep && line.planned > keep) || (drawn == 0.0 && !fits(0.0))
        val deepest = kept.deepest(span.start, span.endInclusive)

        if (shed && deepest != null) {
            if (!kept.thin(deepest, away))
                dropped += kept.remove(deepest)

            continue
        }

        val result = if (drawn == line.planned) line else line.drawnAt(drawn)

        return Yielded(result, kept.riders, LineYield(line.planned, drawn, gap, dropped.toList(), kept.thinned))
    }
}
