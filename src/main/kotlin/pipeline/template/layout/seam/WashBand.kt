package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Point
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.point
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

/**
 * How far the wash of a swath is moved from the ground's color toward the swath's own, as a share of the way. It is the
 * opacity of the swath's color over the ground, so the wash is no color the brand does not have. Reference 3's bands are a
 * lighter and a darker step of one blue; a step this small keeps the words that lie on it far above the contrast the checks
 * ask (the law measures it, [washOpacity]) and is still seen as a band on the sheets at the size of a thumbnail. Where the swath's
 * color is too near the ground's for that to be seen, the mix rises ([WASH_MIX_STEP], [WASH_MIX_MAX]) until the wash reaches
 * [LARGE_DEVICE_FLOOR] against the ground.
 */
internal const val WASH_MIX = 0.14

/** The steps by which the mix of a wash rises from [WASH_MIX] when the wash at that mix cannot be told from its ground. */
internal const val WASH_MIX_STEP = 0.02

/** The most the mix of a wash rises to: past it the wash is not a tone of the ground but the swath's own color. */
internal const val WASH_MIX_MAX = 0.50

/**
 * The width of the wide band of a wash, as a share of the short side. Under a quarter a band is a stripe, not a field of
 * paint; over a third two bands and the gap between them cover the whole of a small frame.
 */
internal const val WASH_WIDTH = 0.30

/** The width of the second band, as a share of the wide band's. */
internal const val WASH_SECOND = 0.55

/** The gap between the two bands, as a share of the short side. */
internal const val WASH_GAP = 0.07

/** How far the long edges of a band wander from a straight line, as a share of its width, at the most. */
private const val WASH_RAGGED = 0.12

/** The distance between the places along a band where its edges are set, as a share of the short side. */
private const val WASH_STOP = 0.22

/**
 * How many bands the wash of a swath has in [shape]: two where the class is roomy, one in the wide banner, none in the
 * strip and the skyscraper, whose frames are too narrow for a band to read as anything but a stripe.
 */
internal fun washBandCount(shape: AspectClass): Int = when (shape) {
    AspectClass.TALL, AspectClass.PORTRAIT, AspectClass.SQUARE, AspectClass.LANDSCAPE -> 2
    AspectClass.WIDE -> 1
    AspectClass.SKYSCRAPER, AspectClass.STRIP -> 0
}

/** One band of a wash: its [box] on the artboard and its [points] as shares of the box. */
internal class WashBand(
    val box: Box,
    val points: List<Point>
)

/**
 * The [count] bands of a wash at [frame], running at 45 degrees across the whole frame, edge to edge, on the diagonal that
 * runs from the top left to the bottom right when [backslash] is true and from the top right to the bottom left otherwise.
 * The first band is [WASH_WIDTH] of the short side wide and passes through the middle of the frame; the second, narrower,
 * lies beside it. The long edges are ragged, the same ones every time, and the bands are cut to the artboard.
 */
internal fun washBands(count: Int, backslash: Boolean, frame: Frame): List<WashBand> {
    val widths = listOf(WASH_WIDTH * frame.u, WASH_WIDTH * WASH_SECOND * frame.u).take(count)
    val offsets = widths.mapIndexed { i, wide -> if (i == 0) 0.0 else widths[0] / 2 + WASH_GAP * frame.u + wide / 2 }

    return widths.indices.mapNotNull { band(it, widths[it], offsets[it], backslash, frame) }
}

/** The band of [wide] across, its middle [offset] from the line through the middle of the frame, or null when nothing of it is drawn. */
private fun band(index: Int, wide: Double, offset: Double, backslash: Boolean, frame: Frame): WashBand? {
    val direction = if (backslash) Vec(1.0, 1.0) * (1 / sqrt(2.0)) else Vec(-1.0, 1.0) * (1 / sqrt(2.0))
    val normal = Vec(-direction.y, direction.x)
    val middle = Vec(frame.width / 2, frame.height / 2) + normal * offset
    val reach = (frame.width + frame.height) / 2
    val stops = max(2, ceil(2 * reach / (WASH_STOP * frame.u)).toInt())
    val seed = index * 17 + (if (backslash) 3 else 5)
    val along = (0..stops).map { -reach + it * 2 * reach / stops }
    val one = along.mapIndexed { i, s -> middle + direction * s + normal * (wide / 2 + WASH_RAGGED * wide * wobble(seed, i)) }
    val other = along.mapIndexed { i, s ->
        middle + direction * s + normal * (-wide / 2 + WASH_RAGGED * wide * wobble(seed, stops + 1 + i))
    }
    val points = clipToArtboard(one + other.reversed(), frame.width, frame.height)

    if (points.size < 3)
        return null

    val left = points.minOf { it.x }
    val top = points.minOf { it.y }
    val wideBox = points.maxOf { it.x } - left
    val highBox = points.maxOf { it.y } - top

    if (wideBox <= 0.0 || highBox <= 0.0)
        return null

    return WashBand(Box(left, top, wideBox, highBox), points.map { point((it.x - left) / wideBox, (it.y - top) / highBox) })
}
