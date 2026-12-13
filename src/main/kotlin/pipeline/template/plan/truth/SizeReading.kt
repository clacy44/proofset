package io.github.clacy44.creative.pipeline.template.plan.truth

import io.github.clacy44.creative.pipeline.template.layout.seam.FrameCorner
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind

/**
 * What one built size of a class draws of its devices: for each kind of rider that has a visible layer at [size] (width x
 * height in pixels), the corners its layers lie in, the builder's own sentences about a device it left out or moved
 * ([notes]), and the reasons it gave for each stroke it moved to another corner ([moves]).
 */
class SizeReading(
    val size: String,
    val corners: Map<RiderKind, Set<FrameCorner>>,
    val notes: List<String> = emptyList(),
    val moves: List<String> = emptyList()
)
