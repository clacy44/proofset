package io.github.clacy44.creative.pipeline.template.plan.truth

import io.github.clacy44.creative.pipeline.template.layout.seam.FrameCorner
import io.github.clacy44.creative.pipeline.template.plan.direct.law.paintKinds
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind

/** What every creative of a size draws of one device. */
internal sealed interface Drawing {
    /** No creative draws the device. */
    data object None : Drawing

    /** Every creative draws the device, at the same [corners] (none for a device that has no corner of its own). */
    data class At(val corners: List<FrameCorner>) : Drawing

    /** Every creative draws the device, at corners that differ from one creative to the next. */
    data object Everywhere : Drawing

    /** Some creatives draw the device and some do not. */
    data object Somewhere : Drawing
}

/** The order a sentence names corners in: the top ones first, each from left to right. */
private val readingOrder = compareBy<FrameCorner>({ it.atBottom }, { it.atRight })

/** What the creatives of one size, whose readings are [readings], draw of [device]. */
internal fun drawingOf(device: RiderKind, readings: List<SizeReading>): Drawing {
    val drawn = readings.map { it.corners[device] }

    return when {
        drawn.all { it == null } -> Drawing.None
        drawn.any { it == null } -> Drawing.Somewhere
        device !in paintKinds -> Drawing.At(emptyList())
        drawn.distinct().size == 1 -> Drawing.At(drawn.first().orEmpty().sortedWith(readingOrder))
        else -> Drawing.Everywhere
    }
}
