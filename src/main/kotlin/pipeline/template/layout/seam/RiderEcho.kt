package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import kotlin.math.max

/** How far each of an echo's three lines lies from the seam, on the rider's side, as shares of the short side. */
private val echoOffsets = listOf(0.10, 0.18, 0.26)

/** How many lines an echo has. */
internal val echoLineCount: Int = echoOffsets.size

/** The width of an echo's line, as a share of the short side (the ring's width, 0.012u). */
private const val ECHO_LINE_WIDTH = 0.012

/** The width of an echo's line on [frame]: [ECHO_LINE_WIDTH] of the short side, but at least [DEVICE_LINE_MIN_PX]. */
internal fun echoWidth(frame: Frame): Double = max(ECHO_LINE_WIDTH * frame.u, DEVICE_LINE_MIN_PX)

/** How far the farthest line of an echo reaches from the seam, in pixels: its offset and the width of the line. */
internal fun echoReach(frame: Frame): Double = echoOffsets.max() * frame.u + echoWidth(frame)

/**
 * An echo: three thin lines parallel to the seam over the rider's span, drawn as hairline strips so that each is a closed
 * polygon layer ("rider-N-echo-k"), on the ground side or, as reference 4 draws it, repeating the ground's rings into the
 * photograph. At the rider's opacity.
 */
internal fun riderEcho(rider: RiderSpec, line: SeamLine, frame: Frame): List<Layer.Shape> {
    val span = spanOf(rider)
    val width = echoWidth(frame)
    val sign = if (rider.side == RiderPlace.PHOTO) 1.0 else -1.0

    return echoOffsets.flatMapIndexed { i, offset ->
        polygonLayers(
            slot = "${rider.slot}-echo-${i + 1}",
            name = "Rider ${rider.slot.removePrefix("rider-")} echo ${i + 1}",
            points = strip(line, span, sign * offset * frame.u, sign * (offset * frame.u + width)),
            frame = frame,
            fill = Fill.Solid(rider.color),
            stroke = null,
            opacity = rider.opacity
        )
    }
}
