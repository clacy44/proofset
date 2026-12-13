package io.github.clacy44.creative.pipeline.template.plan.truth

import io.github.clacy44.creative.pipeline.template.layout.seam.FrameCorner
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind

/**
 * What a sentence about a device says, so that it can be held against what the built sizes of its class draw: the kind of
 * [device] (null for every device of the class), whether it is [drawn] or left out, the [corners] the sentence names (none
 * when it names none), whether it says that [onlyThisStroke] is drawn, and, for a class that is left with no device at all,
 * the [reason] the devices are left out.
 */
data class DeviceClaim(
    val device: RiderKind?,
    val drawn: Boolean,
    val corners: List<FrameCorner> = emptyList(),
    val onlyThisStroke: Boolean = false,
    val reason: String? = null
)
