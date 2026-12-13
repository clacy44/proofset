package io.github.clacy44.creative.pipeline.render

import io.github.clacy44.creative.pipeline.document.Layer
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** A piece of a turned line is at most this share of the line's height taller than the line. */
private const val COVER_SHARE_OF_LINE = 8.0

/**
 * The axis-aligned box that holds [box] turned by the rotation of [layer] about the center of the layer's own box, which is what
 * the renderer turns every layer about (Renderer.kt). [box] is read unturned, as a layer box, a line box or the ink of a text are
 * (LayerMetrics.kt), and it turns about the layer's center, not its own: a line box of a text is not turned about its own center.
 * [box] itself, unchanged, when the layer is not turned.
 */
internal fun turnedAbout(box: Box, layer: Layer): Box {
    if (layer.rotation == 0.0)
        return box

    val cx = layer.x + layer.width / 2
    val cy = layer.y + layer.height / 2
    val angle = Math.toRadians(layer.rotation)
    val cos = cos(angle)
    val sin = sin(angle)
    val right = box.x + box.width
    val bottom = box.y + box.height
    val corners = listOf(box.x to box.y, right to box.y, box.x to bottom, right to bottom)
        .map { (x, y) -> (cx + (x - cx) * cos - (y - cy) * sin) to (cy + (x - cx) * sin + (y - cy) * cos) }
    val x0 = corners.minOf { (cornerX, _) -> cornerX }
    val y0 = corners.minOf { (_, cornerY) -> cornerY }
    val x1 = corners.maxOf { (cornerX, _) -> cornerX }
    val y1 = corners.maxOf { (_, cornerY) -> cornerY }

    return Box(
        x = x0,
        y = y0,
        width = x1 - x0,
        height = y1 - y0
    )
}

/**
 * The boxes that cover [lineBox], one line of the words of [layer], where the layer is turned: the line is cut along its length
 * into as many equal parts as it takes for each part to rise or fall by no more than an eighth of the line's height, and each part
 * is turned about the layer's center ([turnedAbout]) and held by its own axis-aligned box. Every point of the turned line lies in
 * one of the boxes, and each box is at most an eighth of a line taller than the line, so a keep-clear that reads the boxes does not
 * see the empty corners that one box around the whole turned line would have. [lineBox] alone, unchanged, when the layer is not
 * turned. A plated accent line has no line box of its own (WordsGround.kt), so these boxes do not cover a plate.
 */
internal fun turnedCover(lineBox: Box, layer: Layer): List<Box> {
    if (layer.rotation == 0.0)
        return listOf(lineBox)

    if (lineBox.width <= 0.0 || lineBox.height <= 0.0)
        return listOf(turnedAbout(lineBox, layer))

    val rise = abs(sin(Math.toRadians(layer.rotation)))
    val count = max(1, ceil(lineBox.width * rise / (lineBox.height / COVER_SHARE_OF_LINE)).toInt())
    val width = lineBox.width / count

    return List(count) { i -> turnedAbout(Box(lineBox.x + i * width, lineBox.y, width, lineBox.height), layer) }
}
