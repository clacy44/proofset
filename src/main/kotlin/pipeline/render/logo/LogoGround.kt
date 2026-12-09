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

/** Where under a logo's box the ground is looked at, as fractions of its width and of its height. */
private val sampleColumns = doubleArrayOf(0.1, 0.3, 0.5, 0.7, 0.9)
private val sampleRows = doubleArrayOf(0.2, 0.5, 0.8)

/** A layer this opaque (0..1) hides what is under it. */
private const val HIDES_BELOW = 0.999

/**
 * The flat colors that [below] (the layers drawn before the logo, in drawing order) leaves under [box], one for each
 * place of a grid of points in the box where the color differs, or null when a picture or a gradient lies under any of
 * the points: then there is no flat ground to judge the logo against. A panel and the page are flat; a shape with only
 * an outline does not change what is under it.
 */
internal fun flatGroundsUnder(below: List<Layer>, box: Box, tokens: BrandTokens): List<Color>? {
    val grounds = LinkedHashMap<Int, Color>()

    for (fy in sampleRows) {
        for (fx in sampleColumns) {
            val sampled = groundAt(
                layers = below,
                x = box.x + box.width * fx,
                y = box.y + box.height * fy,
                tokens = tokens
            )
            val ground = sampled ?: return null
            grounds[ground.rgb] = ground
        }
    }

    return grounds.values.toList()
}

/** The color that shows at one point, or null when it is not a flat color. */
private fun groundAt(layers: List<Layer>, x: Double, y: Double, tokens: BrandTokens): Color? {
    var ground: Color? = null

    for (layer in layers) {
        if (!layer.visible || layer.opacity <= 0.0)
            continue

        when (layer) {
            is Layer.Shape -> if (covers(layer, x, y)) ground = under(layer, ground, tokens)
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
private fun under(layer: Layer.Shape, below: Color?, tokens: BrandTokens): Color? = when (val fill = layer.fill) {
    is Fill.Solid -> {
        val color = resolveColor(fill.color, tokens)
        val alpha = color.alpha / 255.0 * layer.opacity

        if (alpha >= HIDES_BELOW)
            Color(color.red, color.green, color.blue)
        else
            below?.let { mixed(color, it, alpha) }
    }
    is Fill.Linear -> null
    null -> below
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
