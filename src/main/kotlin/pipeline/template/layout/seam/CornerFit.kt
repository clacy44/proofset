package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.layout.PRODUCT_EDGE_BAND
import io.github.clacy44.creative.pipeline.template.layout.overlaps
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import java.util.Locale

/** What refuses [this] part: the label of the first box of [avoided] its outline meets (the labels run with the boxes), or the product's edge band; null when none. */
private fun CornerPart.refusedBy(avoided: List<Box>, labels: List<String>, product: Box?, frame: Frame): String? {
    val at = avoided.indexOfFirst { meets(it, 0.0) }

    return when {
        at >= 0 -> labels.getOrElse(at) { "box" }
        product != null && meets(product, PRODUCT_EDGE_BAND * frame.u) -> "product-band"
        else -> null
    }
}

/**
 * Whether the outline of [this] part keeps off every box of [avoided] (already grown by the clearance) and off [product] by the band the
 * builder keeps a part off it by, [PRODUCT_EDGE_BAND] of the short side: a diagonal stroke's own box is mostly empty corner, so the outline
 * is what is measured, and the band is a share of the short side, which a banner's width is not.
 */
internal fun CornerPart.keepsClear(avoided: List<Box>, product: Box?, frame: Frame): Boolean =
    avoided.none { meets(it, 0.0) } && (product == null || !meets(product, PRODUCT_EDGE_BAND * frame.u))

/**
 * The parts of the corner mark [rider] at [frame], a size of [shape], fitted to what is built there: each stroke of a swath, and the
 * fan of dots, at the largest reach of [cornerReaches] whose outline keeps off every box of [avoided] and whose box keeps off
 * [product]. A stroke with no such reach is left out; one that fits only under the floor at its own corner moves to a free corner (said in [moved]): a corner
 * that no stroke of [earlier] riders stands in and that none of [askedByOthers] (the corners the other riders' strokes ask for) names, so that a moved stroke never
 * lies on another rider's and hides it; one that has no place at any reach there, and none along its corner's edges from the floor up, slides along them at the reaches under the floor, the least the laws tested and no less, when [smaller] (said in [slidAlong] with [SMALLER_WORDS]). A fan is whole or it is not drawn: it takes the largest reach at which every dot keeps clear, and where
 * none does it is not drawn here (the caller tries the other corners). A stroke that slid says the edge
 * it enters by in [slidAlong] ([entryWords]), and keeps off the parts [earlier] riders drew as well as its rider's other stroke where that stands (moved or slid) or, if it is not yet placed, where it asks to stand. [trace] is where it
 * writes why each reach of each part was refused, and where it fitted; null writes nothing.
 */
internal fun fittedParts(
    rider: RiderSpec,
    frame: Frame,
    shape: AspectClass,
    avoided: List<Box>,
    product: Box?,
    labels: List<String> = emptyList(),
    moved: MutableList<String>? = null,
    seam: List<Box> = emptyList(),
    slides: Boolean = true,
    smaller: Boolean = true,
    earlier: List<CornerPart> = emptyList(),
    slidAlong: MutableList<String>? = null,
    trace: MutableList<String>? = null,
    askedByOthers: Set<FrameCorner> = emptySet()
): List<CornerPart> {
    val corner = cornerAt(rider.at)
    val reaches = cornerReaches(shape, rider.length, frame)

    fun share(reach: Double) = "%.3f".format(Locale.ROOT, reach / frame.u)

    if (rider.kind == RiderShape.SWATH) {
        val fits = { at: FrameCorner, from: List<Double> ->
            from.firstNotNullOfOrNull { reach ->
                val stroke = swathStroke(at, reach, frame, FIT_STROKE_THICKNESS)
                val cause = if (stroke == null) "sliver" else stroke.refusedBy(avoided, labels, product, frame)

                if (cause == null)
                    trace?.add("${rider.slot} stroke $at fits at ${share(reach)}")
                else
                    trace?.add("${rider.slot} stroke $at at ${share(reach)} refused by $cause")

                stroke?.takeIf { cause == null }?.let { it to reach }
            }
        }
        val floor = cornerFloor(shape) * frame.u - 1e-6
        val own = listOf(corner, corner.opposite).associateWith { at -> fits(at, reaches) }
        val used = own.filter { it.value != null }.keys.toMutableSet()

        // A stroke that only fits under the floor at its own corner (a logo or a badge stands there) moves to a free corner where it reaches the floor.
        val stood = mutableListOf<CornerPart>()
        val settled = mutableSetOf<FrameCorner>()

        return own.map { (at, found) ->
            val belowFloor = found == null || found.second < floor

            val moved = if (belowFloor)
                (FrameCorner.entries - listOf(corner, corner.opposite).toSet() - used - askedByOthers - earlier.map { it.corner }.toSet()).firstNotNullOfOrNull { other ->
                    fits(other, reaches.filter { it >= floor })?.also {
                        used += other
                        moved?.add("${at.words} corner to the ${other.words} corner")
                    }
                }
            else null

            // Nothing at or above the floor at its own corner or a free one: the stroke slides along an edge of its own corner (written to the trace only,
            // never as a left-out entry: a slide is not a loss, and the proof, the choice of the design and the guards count what is left out).
            val slid = if (belowFloor && moved == null && slides) {
                // The strokes to keep off: those of earlier riders, the stroke of this rider that already stands where it was drawn (it may have moved or slid), and the corner
                // the stroke still to be placed asks for.
                val others = own.filterKeys { it != at && it !in settled }.values.mapNotNull { it?.first } + stood + earlier
                val refusal = { part: CornerPart -> part.refusedBy(avoided, labels, product, frame) }
                val slidAt = { from: List<Double>, least: Double, small: Boolean ->
                    slideStroke(at, frame, from, least, others, seam, refusal)
                        ?.also {
                            trace?.add("${rider.slot} stroke $at slid ${it.edge.name.removePrefix("ALONG_").lowercase()} ${share(it.slid)} fits at ${share(it.reach)}")
                            slidAlong?.add(entryWords(at, it.edge) + if (small) SMALLER_WORDS else "")
                        }
                        ?.part
                }

                // A stroke that has no place at any reach at its corner, and none along its edges at a reach from the floor up, is tried along them at the
                // reaches under the floor, the least the laws test and no less: a smaller stroke in the room the words and the product leave, instead of none.
                slidAt(reaches, floor, false) ?: if (smaller && found == null) slidAt(reaches.filter { it < floor }, 0.0, true) else null
            } else null

            val drawn = slid ?: (moved ?: found)?.first
            drawn?.let { stood += it }
            settled += at

            drawn
        }.filterNotNull()
    }

    // A fan is whole or it is not drawn: it fits at the largest reach where every dot keeps clear, and where it fits at none it is not drawn here.
    return reaches.firstNotNullOfOrNull { reach ->
        val fan = dotsFanAt(corner, reach, frame)
        val cause = fan.firstNotNullOfOrNull { it.refusedBy(avoided, labels, product, frame) }

        trace?.add(if (cause == null) "${rider.slot} fan $corner fits at ${share(reach)}" else "${rider.slot} fan $corner at ${share(reach)} refused by $cause")

        fan.takeIf { cause == null }
    }.orEmpty()
}
