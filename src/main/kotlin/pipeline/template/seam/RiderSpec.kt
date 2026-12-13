package io.github.clacy44.creative.pipeline.template.seam

import io.github.clacy44.creative.pipeline.document.style.ColorRef
import kotlinx.serialization.Serializable

/**
 * One rider on a seam: a band, an outline, a disc or another device placed along the seam when the layout is built.
 * [slot] is "rider-1" to "rider-3" and names its layers ("rider-N-<kind>", and "rider-N-<kind>-k" for each part when it
 * has several). [at] is where along the seam it is centered and [length] how much of the seam it spans, both as shares
 * from 0 to 1 (length from 0.2). [thickness] is a length (Length.kt) and [opacity] runs from 0.2 to 1. An outline ignores
 * [thickness]: it is drawn as a hairline whatever it says. A rider that spans less than RIDER_MIN_SPAN_PX of the seam, or
 * would take the seam's band past SEAM_BAND_MAX of the window's depth on the photograph's side, is not drawn. On the corner
 * side (swath and dots only) the rider lies at the artboard's corners instead of along the seam: [at] chooses the corner
 * (below 0.5 the diagonal that starts at the top left, else the one that starts at the top right) and [length] the size.
 */
@Serializable
data class RiderSpec(
    val slot: String,
    val kind: RiderShape,
    val side: RiderPlace,
    val at: Double,
    val length: Double,
    val thickness: String,
    val color: ColorRef,
    val opacity: Double
)
