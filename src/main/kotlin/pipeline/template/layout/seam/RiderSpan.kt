package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import kotlin.math.max
import kotlin.math.min

/** A rider that spans less than this many pixels of the seam is not drawn: it would be a speck. */
internal const val RIDER_MIN_SPAN_PX = 48.0

/** The slots of the parts of a dots or a swath rider: "rider-N-dots-k" and "rider-N-swath-k". */
private val riderPartPattern = Regex("rider-\\d+-(dots|swath)-\\d+")

/** The slot of any layer of a seam's rider: "rider-N-kind", with a part number for the kinds that are drawn in parts. */
private val riderLayerPattern = Regex("rider-\\d+-[a-z]+(-\\d+)?")

/** The part of the seam a rider spans, as shares of its length from [from] to [to]. */
internal class RiderSpan(
    val from: Double,
    val to: Double
)

/** The span of [rider]: [RiderSpec.length] of the seam centered on [RiderSpec.at], kept within the seam. */
internal fun spanOf(rider: RiderSpec): RiderSpan = RiderSpan(max(0.0, rider.at - rider.length / 2), min(1.0, rider.at + rider.length / 2))

/** How many pixels of [line] [rider] spans. */
internal fun spanLength(rider: RiderSpec, line: SeamLine): Double {
    val span = spanOf(rider)

    return (span.to - span.from) * line.edge.length
}

/**
 * True when [slot] is the slot of one part of a dots or a swath rider. These are small shapes that the layout builder
 * takes out where they meet the product, as it does the parts of a texture mark.
 */
internal fun isRiderPart(slot: String?): Boolean = slot != null && riderPartPattern.matches(slot)

/**
 * True when [slot] is the slot of a layer of a seam's rider (a band, a ghost, an outline, an echo ring, dots or a swath part),
 * which lies beneath the Product of a cut-out (the wedge is not one; the parts of a rider on the corner side have the same slots).
 */
internal fun isRiderLayer(slot: String?): Boolean = slot != null && riderLayerPattern.matches(slot)
