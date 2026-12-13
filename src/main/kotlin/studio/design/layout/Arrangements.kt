package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.variety.SizePrint
import io.github.clacy44.creative.pipeline.template.plan.variety.isSameArrangement
import io.github.clacy44.creative.pipeline.template.plan.variety.sharedSizes

/** A design of a production that passed its proof: its place [index] in the request, its [name], and how it is arranged at each size ([prints]). */
internal class PrintedDesign(
    val index: Int,
    val name: String,
    val prints: Map<String, SizePrint>
)

/** Another design of the production that has the same arrangement as a design: [other], the sizes they [shared], and how many sizes were [compared]. */
internal class Alike(
    val other: PrintedDesign,
    val shared: List<String>,
    val compared: Int
)

/**
 * The prints of the designs of one production that have passed their proof, kept in memory for the production (a proof's prints are never stored): each design that
 * passes is compared with the designs already here, so that of two designs with the same arrangement the one that passes later is the one that is told so.
 */
internal class Arrangements {
    private val designs = mutableMapOf<Int, PrintedDesign>()

    /** The design here that [design] is the same arrangement as at the most sizes (the lowest place on a tie), or null when there is none. [design] is not kept. */
    @Synchronized
    fun peek(design: PrintedDesign): Alike? = alikeTo(design)

    /** Keeps [design] in place of any design of its place, and gives what [peek] gives, in one step, so that of two designs that pass together one sees the other. */
    @Synchronized
    fun join(design: PrintedDesign): Alike? {
        val alike = alikeTo(design)
        designs[design.index] = design

        return alike
    }

    private fun alikeTo(design: PrintedDesign): Alike? =
        designs.values
            .filter { it.index != design.index && isSameArrangement(design.prints, it.prints) }
            .map { Alike(it, sharedSizes(design.prints, it.prints), design.prints.keys.count { size -> size in it.prints }) }
            .sortedWith(compareByDescending<Alike> { it.shared.size }.thenBy { it.other.index })
            .firstOrNull()
}
