package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.plan.compiler.isThinBand
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import java.util.Locale
import kotlin.math.min

/** The shares of its thickness a band or a ghost is drawn at, in turn, before it is left out: one weight thinner, then two. */
private val THINNER_SHARES = listOf(0.5, 0.25)

/** The shares of its span along the seam a band or a ghost is drawn at once it is as thin as it goes, in turn, down to half. */
private val SHORTER_SHARES = listOf(0.75, 0.5)

/** The kinds of rider whose thickness is a weight that can be thinned: an outline is a hairline, and an echo has its own reach. */
private val thinnable = setOf(RiderShape.BAND, RiderShape.GHOST)

/** One rider of a [RiderThinning]: the rider as the plan wrote it, how many steps it has been thinned by, and the rider as it is now. */
private class Thinned(val written: RiderSpec, var steps: Int, var now: RiderSpec)

/**
 * The riders of one seam line while it is looked for how few of them must go to fit the band's cap or the product's gap. A band
 * or a ghost that reaches too far is first drawn one weight thinner, then two, then shorter along the seam (down to half of
 * its span, from the end of the seam away from the product, or away from the higher end of the wedge where there is no product
 * to go by), and only then taken out. A thinner or a shorter rider never reaches farther than the one before it.
 */
internal class RiderThinning(riders: List<RiderSpec>, private val line: SeamLine, private val frame: Frame) {
    private val entries = riders.map { Thinned(it, 0, it) }.toMutableList()

    /** The riders as they are drawn now, in plan order. */
    val riders: List<RiderSpec> get() = entries.map { it.now }

    /** The riders that were thinned or shortened and are still drawn, as they are drawn now. */
    val thinned: List<RiderSpec> get() = entries.filter { it.steps > 0 }.map { it.now }

    /**
     * The place in [riders] of the rider that reaches the farthest into the photograph over the part of the seam from [from] to
     * [to] (the last of equals), or null when none reaches into it.
     */
    fun deepest(from: Double, to: Double): Int? =
        entries.indices
            .filter { riderReach(entries[it].now, line, frame) > 0.0 }
            .maxWithOrNull(compareBy({ riderDepth(entries[it].now, line, from, to, frame) ?: 0.0 }, { it }))

    /**
     * Draws the rider at [index] one step thinner, or one step shorter once it is as thin as it goes; false when it has no step
     * left or the step would leave it spanning less than [RIDER_MIN_SPAN_PX]. [away] is where along the seam, from 0 to 1, the
     * product lies that the rider is thinned for: a shortened rider keeps the end of its span away from it.
     */
    fun thin(index: Int, away: Double?): Boolean {
        val entry = entries[index]
        val next = entry.steps + 1

        // A band of the thin weight is a rule line: whole or absent, so it is thinned but never shortened.
        val rule = entry.written.kind == RiderShape.BAND && isThinBand(entry.written.thickness)
        val steps = if (rule) THINNER_SHARES.size else THINNER_SHARES.size + SHORTER_SHARES.size

        if (entry.written.kind !in thinnable || next > steps)
            return false

        val thickness = frame.length(entry.written.thickness) * THINNER_SHARES[min(next, THINNER_SHARES.size) - 1]
        val shorter = if (next > THINNER_SHARES.size) SHORTER_SHARES[next - THINNER_SHARES.size - 1] else 1.0
        val whole = spanOf(entry.written)
        val span = (whole.to - whole.from) * shorter

        if (shorter < 1.0 && span * line.edge.length < RIDER_MIN_SPAN_PX)
            return false

        val fromStart = away?.let { it >= (whole.from + whole.to) / 2 } ?: (line.height(whole.from) <= line.height(whole.to))
        val at = if (fromStart) whole.from + span / 2 else whole.to - span / 2

        entry.steps = next
        entry.now = entry.written.copy(thickness = "%.4fu".format(Locale.ROOT, thickness / frame.u), at = at, length = span)

        return true
    }

    /** Takes the rider at [index] out and returns it as the plan wrote it. */
    fun remove(index: Int): RiderSpec = entries.removeAt(index).written

}
