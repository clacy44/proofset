package io.github.clacy44.creative.pipeline.render

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Shadow
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.render.draw.shadowOf
import java.awt.AlphaComposite
import java.awt.Color
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.geom.Point2D
import java.awt.image.BufferedImage
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/** A shadow with its color resolved; [color] already carries the shadow's opacity. */
internal class ShadowSpec(
    val color: Color,
    val dx: Double,
    val dy: Double,
    val blur: Double
)

/**
 * One layer ready to draw: what it measured, and how to paint it unrotated at opacity 1. [paint] draws in artboard
 * pixels: the Graphics2D already maps them to device pixels, `scale` says how many device pixels one artboard pixel is.
 */
internal class LayerPlan(
    val metrics: LayerMetrics,
    val shadow: ShadowSpec?,
    val paint: (Graphics2D, Double) -> Unit
)

internal fun layerBox(layer: Layer) = Box(
    x = layer.x,
    y = layer.y,
    width = layer.width,
    height = layer.height
)

internal fun Box.union(other: Box): Box {
    val x0 = min(x, other.x)
    val y0 = min(y, other.y)
    val right = max(x + width, other.x + other.width)
    val bottom = max(y + height, other.y + other.height)

    return Box(
        x = x0,
        y = y0,
        width = right - x0,
        height = bottom - y0
    )
}

internal fun Box.grow(by: Double) = Box(
    x = x - by,
    y = y - by,
    width = width + 2 * by,
    height = height + 2 * by
)

private fun Box.roundedOut(): Box {
    val x0 = floor(x)
    val y0 = floor(y)

    return Box(
        x = x0,
        y = y0,
        width = ceil(x + width) - x0,
        height = ceil(y + height) - y0
    )
}

internal fun shadowSpec(shadow: Shadow?, renderContext: RenderContext): ShadowSpec? = shadow?.let {
    val base = resolveColor(it.color, renderContext.tokens)
    val alpha = (base.alpha * it.opacity.coerceIn(0.0, 1.0)).toInt()
    ShadowSpec(
        color = Color(base.red, base.green, base.blue, alpha),
        dx = it.dx,
        dy = it.dy,
        blur = it.blur.coerceAtLeast(0.0)
    )
}

/** Metrics for a layer whose drawn area is [bounds]; the sprite also covers the box and the shadow. */
internal fun metricsFor(layer: Layer, bounds: Box, shadow: ShadowSpec?, text: TextMetrics? = null): LayerMetrics {
    var area = bounds.union(layerBox(layer))

    if (shadow != null) {
        val shadowBox = Box(
            x = bounds.x + shadow.dx,
            y = bounds.y + shadow.dy,
            width = bounds.width,
            height = bounds.height
        )
        area = area.union(shadowBox.grow(shadow.blur))
    }

    return LayerMetrics(
        id = layer.id,
        bounds = bounds,
        sprite = area.roundedOut(),
        text = text
    )
}

internal fun createGraphics(image: BufferedImage): Graphics2D {
    val g = image.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)

    // grayscale, not LCD
    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
    g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
    g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
    g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
    g.setRenderingHint(RenderingHints.KEY_ALPHA_INTERPOLATION, RenderingHints.VALUE_ALPHA_INTERPOLATION_QUALITY)

    return g
}

/**
 * The layer alone, unrotated, at opacity 1 on transparent, covering [LayerMetrics.sprite]; the shadow is part of it.
 */
internal fun spriteImage(plan: LayerPlan, scale: Double): BufferedImage {
    val sprite = plan.metrics.sprite
    val width = max(1, ceil(sprite.width * scale - 1e-9).toInt())
    val height = max(1, ceil(sprite.height * scale - 1e-9).toInt())
    val content = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    val g = createGraphics(content)
    g.scale(scale, scale)
    g.translate(-sprite.x, -sprite.y)
    plan.paint(g, scale)
    g.dispose()

    val shadow = plan.shadow ?: return content

    val result = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    val rg = createGraphics(result)
    rg.drawImage(shadowOf(content, shadow, scale), 0, 0, null)
    rg.drawImage(content, 0, 0, null)
    rg.dispose()

    return result
}

/**
 * Draws [image], whose top-left corner is the user-space point (originX, originY) at [scale] device pixels per user
 * pixel, into a graphics already in user space.
 */
internal fun blit(
    g: Graphics2D,
    image: BufferedImage,
    originX: Double,
    originY: Double,
    scale: Double,
    opacity: Double = 1.0
) {
    val previous = g.composite

    if (opacity < 1.0)
        g.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, opacity.toFloat().coerceIn(0f, 1f))

    val hint = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION)
    val aligned = isPixelAligned(
        transform = g.transform,
        originX = originX,
        originY = originY,
        scale = scale
    )

    if (aligned)
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR)

    g.drawImage(image, AffineTransform(1.0 / scale, 0.0, 0.0, 1.0 / scale, originX, originY), null)
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, hint)
    g.composite = previous
}

/** True when the image would land on whole device pixels with no scaling, so a plain copy loses nothing. */
private fun isPixelAligned(transform: AffineTransform, originX: Double, originY: Double, scale: Double): Boolean {
    if (abs(transform.shearX) > 1e-9 || abs(transform.shearY) > 1e-9)
        return false

    if (abs(transform.scaleX - scale) > 1e-9 || abs(transform.scaleY - scale) > 1e-9)
        return false

    val device = transform.transform(Point2D.Double(originX, originY), null)

    return abs(device.x - round(device.x)) < 1e-6 && abs(device.y - round(device.y)) < 1e-6
}
