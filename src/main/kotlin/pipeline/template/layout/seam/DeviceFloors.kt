package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.template.layout.Frame
import kotlin.math.max

/**
 * The width of a drawn line (an outline, its border, a seam hairline), as a share of the artboard's short side. An echo's line keeps its own share, [echoWidth] (0.012 of the short side, the width
 * of the rings the echo repeats), with the same least width of [DEVICE_LINE_MIN_PX].
 */
internal const val DEVICE_LINE_SHARE = 0.01

/** The narrowest a drawn line is, in pixels: under it a line reads as a scratch. */
internal const val DEVICE_LINE_MIN_PX = 3.0

/** The least a drawn shape (a corner stroke or a fan of dots) reaches, in pixels: under it a shape reads as a chip. */
internal const val DEVICE_SHAPE_MIN_PX = 16.0

/** The width of a drawn line on [frame]: [DEVICE_LINE_SHARE] of the short side, but at least [DEVICE_LINE_MIN_PX]. */
internal fun deviceLine(frame: Frame): Double = max(DEVICE_LINE_MIN_PX, DEVICE_LINE_SHARE * frame.u)
