package io.github.clacy44.creative.pipeline.render.logo

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import java.awt.Color
import java.awt.geom.AffineTransform
import java.awt.geom.Point2D
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Where under a logo's box the ground is looked at, as fractions of its width and of its height. */
private val sampleColumns = doubleArrayOf(0.1, 0.3, 0.5, 0.7, 0.9)
private val sampleRows = doubleArrayOf(0.2, 0.5, 0.8)

/** With [edges] the samples also lie at the very rim of the box, a half pixel in from it. */
private val EDGE_FRACTIONS = doubleArrayOf(0.0, 1.0)
private const val EDGE_INSET = 0.5

/** A layer this opaque (0..1) hides what is under it. */
private const val HIDES_BELOW = 0.999

/**
 * The flat colors that [below] (the layers drawn before the logo, in drawing order) leaves under [box], one for each
 * place of a grid of points in the box where the color differs, or null when a picture or a gradient lies under any of
 * the points: then there is no flat ground to judge the logo against. A panel and the page are flat; a shape with only
 * an outline does not change what is under it. With [gradients] a gradient counts as the color it has at the point, where it hides what is under it there
 * (a scrim that is solid where the logo stands is a flat ground there); where it lets the picture through there is still none. With [edges] the grid reaches the rim of the box, so that a picture
 * that covers only the outer tenth of its width or the outer fifth of its height is found.
 */
internal fun flatGroundsUnder(below: List<Layer>, box: Box, tokens: BrandTokens, gradients: Boolean = false, edges: Boolean = false): List<Color>? {
    val grounds = LinkedHashMap<Int, Color>()
    val rows = if (edges) sampleRows.toList() + EDGE_FRACTIONS.toList() else sampleRows.toList()
    val columns = if (edges) sampleColumns.toList() + EDGE_FRACTIONS.toList() else sampleColumns.toList()

    for (fy in rows) {
        for (fx in columns) {
            val sampled = groundAt(
                layers = below,
                x = box.x + (box.width * fx).coerceIn(EDGE_INSET, max(EDGE_INSET, box.width - EDGE_INSET)),
                y = box.y + (box.height * fy).coerceIn(EDGE_INSET, max(EDGE_INSET, box.height - EDGE_INSET)),
                tokens = tokens,
                gradients = gradients
            )
            val ground = sampled ?: return null
            grounds[ground.rgb] = ground
        }
    }

    return grounds.values.toList()
}

/** The color that shows at one point, or null when it is not a flat color. */
private fun groundAt(layers: List<Layer>, x: Double, y: Double, tokens: BrandTokens, gradients: Boolean): Color? {
    var ground: Color? = null

    for (layer in layers) {
        if (!layer.visible || layer.opacity <= 0.0)
            continue

        when (layer) {
            is Layer.Shape -> if (covers(layer, x, y)) ground = under(layer, ground, tokens, x, y, gradients)
            is Layer.Image -> {
                val inside = x >= layer.x && x <= layer.x + layer.width && y >= layer.y && y <= layer.y + layer.height

                if (inside)
                    ground = null
            }
            else -> {}
        }
    }

    return ground
}

/**
 * The color at a point after [layer]'s fill is drawn over [below]; null when the fill is a gradient, or lets through a
 * ground that is not known.
 */
private fun under(layer: Layer.Shape, below: Color?, tokens: BrandTokens, x: Double, y: Double, gradients: Boolean): Color? = when (val fill = layer.fill) {
    is Fill.Solid -> {
        val color = resolveColor(fill.color, tokens)
        val alpha = color.alpha / 255.0 * layer.opacity

        if (alpha >= HIDES_BELOW)
            Color(color.red, color.green, color.blue)
        else
            below?.let { mixed(color, it, alpha) }
    }
    is Fill.Linear -> if (gradients) gradientAt(layer, fill, below, tokens, x, y) else null
    null -> below
}

/**
 * The color at the point ([x], [y]) of [layer], a shape filled with the gradient [fill], drawn over [below]: the color of the gradient there where it hides what is under it,
 * else that color mixed over [below] when the ground there is known; null for a shape that is turned or a gradient with no stops.
 */
private fun gradientAt(layer: Layer.Shape, fill: Fill.Linear, below: Color?, tokens: BrandTokens, x: Double, y: Double): Color? {
    if (layer.rotation != 0.0 || fill.stops.isEmpty())
        return null

    val radians = Math.toRadians(fill.angle)
    val across = cos(radians)
    val down = sin(radians)
    val length = abs(layer.width * across) + abs(layer.height * down)

    if (length <= 0.0)
        return null

    val at = (((x - (layer.x + layer.width / 2)) * across + (y - (layer.y + layer.height / 2)) * down) / length + 0.5).coerceIn(0.0, 1.0)
    val stops = fill.stops.sortedBy { it.offset }
    val after = stops.firstOrNull { it.offset >= at } ?: stops.last()
    val before = stops.lastOrNull { it.offset <= at } ?: stops.first()
    val span = after.offset - before.offset
    val share = if (span <= 0.0) 0.0 else (at - before.offset) / span
    val from = resolveColor(before.color, tokens)
    val to = resolveColor(after.color, tokens)
    val alpha = ((from.alpha / 255.0 * before.opacity) * (1 - share) + (to.alpha / 255.0 * after.opacity) * share) * layer.opacity
    val color = Color(
        (from.red * (1 - share) + to.red * share).toInt().coerceIn(0, 255),
        (from.green * (1 - share) + to.green * share).toInt().coerceIn(0, 255),
        (from.blue * (1 - share) + to.blue * share).toInt().coerceIn(0, 255)
    )

    return if (alpha >= HIDES_BELOW) color else below?.let { mixed(color, it, alpha) }
}

private fun mixed(top: Color, bottom: Color, alpha: Double) = Color(
    (top.red * alpha + bottom.red * (1 - alpha)).toInt().coerceIn(0, 255),
    (top.green * alpha + bottom.green * (1 - alpha)).toInt().coerceIn(0, 255),
    (top.blue * alpha + bottom.blue * (1 - alpha)).toInt().coerceIn(0, 255)
)

/** Whether the point lies inside the shape, which may be turned about its center. */
private fun covers(layer: Layer.Shape, x: Double, y: Double): Boolean {
    val box = Box(
        x = layer.x,
        y = layer.y,
        width = layer.width,
        height = layer.height
    )
    val point = Point2D.Double(x, y)

    if (layer.rotation != 0.0)
        AffineTransform
            .getRotateInstance(Math.toRadians(-layer.rotation), box.x + box.width / 2, box.y + box.height / 2)
            .transform(point, point)

    val outline = shapePath(
        kind = layer.shape,
        box = box,
        cornerRadius = layer.cornerRadius,
        points = layer.points
    )

    return outline.contains(point.x, point.y)
}
