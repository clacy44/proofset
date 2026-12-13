package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.layout.CLEARANCE
import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.layout.turned
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec

/** True when [slot] is the slot of a seam's rider as the plan names it ("rider-N"), which a layout may leave out as a decoration. */
internal fun isRiderSlot(slot: String): Boolean = slot.matches(Regex("rider-\\d+"))

/** The kinds of rider that [bandsKeptOff] keeps clear of the boxes it is given. */
private val kept = setOf(RiderShape.BAND, RiderShape.GHOST)

/** The riders of a seam line once their bands and ghosts keep clear of some boxes ([riders]), and the ones taken out ([leftOut]). */
internal class BandsKept(val riders: List<RiderSpec>, val leftOut: List<RiderSpec>)

/**
 * The boxes of the badge and the logo among [layers], as built, which a band and a ghost keep clear of where they stand inside
 * the picture window. The proof judges a text and a button without a fill only, so a badge label under a band is never judged;
 * the drawing keeps it clear instead.
 */
internal fun badgeAndLogoBoxes(layers: List<Layer>): List<Box> = layers.mapNotNull { layer ->
    when (layer) {
        is Layer.Logo -> layerBox(layer)
        is Layer.Badge -> turned(layerBox(layer), layer.rotation)
        else -> null
    }
}

/**
 * [riders] with each band and ghost kept clear of every box of [boxes], each grown by the clearance: one that meets a box is
 * drawn one step thinner, then shorter along the seam (away from the box), as [RiderThinning] steps a rider, and taken out
 * when no step is left ([BandsKept.leftOut]). The other riders are passed on as they are. [meets] says whether a drawn layer shares
 * area with a box.
 */
internal fun bandsKeptOff(
    riders: List<RiderSpec>,
    line: SeamLine,
    frame: Frame,
    boxes: List<Box>,
    meets: (Layer.Shape, Box) -> Boolean
): BandsKept {
    if (boxes.isEmpty() || riders.none { it.kind in kept })
        return BandsKept(riders, emptyList())

    val room = CLEARANCE * frame.u
    val grown = boxes.map { Box(it.x - room, it.y - room, it.width + 2 * room, it.height + 2 * room) }
    val thinning = RiderThinning(riders, line, frame)
    val leftOut = mutableListOf<RiderSpec>()
    var index = 0

    while (index < thinning.riders.size) {
        val rider = thinning.riders[index]
        val hit = grown.firstOrNull { box -> rider.kind in kept && riderBand(rider, line, frame).any { meets(it, box) } }

        when {
            hit == null -> index++
            thinning.thin(index, facedSpan(hit, line.edge)?.let { (it.start + it.endInclusive) / 2 }) -> Unit
            else -> leftOut += thinning.remove(index)
        }
    }

    return BandsKept(thinning.riders, leftOut)
}
