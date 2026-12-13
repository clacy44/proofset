package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.layout.seam.FrameCorner

/** What a device sentence says about the drawing. */
internal enum class ClaimKind {
    /** The device is drawn at exactly the corners named (and, with [DeviceClaim.onlyOne], at one corner). */
    CORNERS,

    /** The device is drawn, with no corner named. */
    DRAWN,

    /** The device is left out or taken out. */
    ABSENT,

    /** No stroke of the device is drawn at the corner named. */
    CORNER_ABSENT,

    /** The device is drawn by some creatives of the class and not by others. */
    SOMETIMES
}

/** One device sentence read: the [sentence] itself, the size [shape] class it speaks of, its [device] and what it says. */
internal data class DeviceClaim(
    val sentence: String,
    val shape: AspectClass,
    val device: DeviceWord,
    val kind: ClaimKind,
    val corners: Set<FrameCorner> = emptySet(),
    val onlyOne: Boolean = false,
    val sizes: Set<String> = emptySet(),
    val except: Set<String> = emptySet()
) {

    /** Whether the sentence speaks of [size] ("<width>x<height>"): of the sizes it names, or of all but the ones another part of it names. */
    fun speaksOf(size: String): Boolean = (sizes.isEmpty() || size in sizes) && size !in except
}
