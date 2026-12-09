package io.github.clacy44.creative.pipeline.render.draw

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.BadgeShape
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.LayerPlan
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.TextMetrics
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.render.grow
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.metricsFor
import io.github.clacy44.creative.pipeline.render.text.applyTransform
import java.awt.Shape
import java.awt.geom.Ellipse2D
import java.awt.geom.Point2D
import java.awt.geom.RoundRectangle2D
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private const val BURST_POINTS = 16
private const val BURST_DEPTH = 0.88 // inner radius over outer radius
private const val LINE_PITCH = 1.08
private const val SMALLEST_SIZE = 6.0

/** The outline of a badge shape in its box, and the inner box its label must fit (circle: the inscribed square). */
private class BadgeGeometry(
    val outline: Shape,
    val inner: Box
)

private fun geometry(shape: BadgeShape, box: Box): BadgeGeometry {
    val cx = box.x + box.width / 2
    val cy = box.y + box.height / 2
    val d = min(box.width, box.height)
    fun centered(w: Double, h: Double) = Box(
        x = cx - w / 2,
        y = cy - h / 2,
        width = w,
        height = h
    )

    return when (shape) {
        BadgeShape.CIRCLE -> {
            val side = d / sqrt(2.0) * 0.96
            BadgeGeometry(Ellipse2D.Double(cx - d / 2, cy - d / 2, d, d), centered(side, side))
        }
        BadgeShape.BURST -> {
            val outer = d / 2
            val corners = (0 until BURST_POINTS * 2).map { i ->
                val radius = if (i % 2 == 0) outer else outer * BURST_DEPTH
                val angle = -PI / 2 + i * PI / BURST_POINTS
                Point2D.Double(cx + radius * cos(angle), cy + radius * sin(angle))
            }
            val side = outer * BURST_DEPTH * sqrt(2.0) * 0.96
            BadgeGeometry(polygon(corners), centered(side, side))
        }
        BadgeShape.PILL -> BadgeGeometry(
            RoundRectangle2D.Double(box.x, box.y, box.width, box.height, box.height, box.height),
            centered(max(1.0, box.width - 0.55 * box.height), box.height * 0.62)
        )
        BadgeShape.RIBBON -> {
            // A banner with a swallowtail notch at each end.
            val notch = box.height * 0.22
            val corners = listOf(
                Point2D.Double(box.x, box.y),
                Point2D.Double(box.x + box.width, box.y),
                Point2D.Double(box.x + box.width - notch, cy),
                Point2D.Double(box.x + box.width, box.y + box.height),
                Point2D.Double(box.x, box.y + box.height),
                Point2D.Double(box.x + notch, cy)
            )
            BadgeGeometry(polygon(corners), centered(max(1.0, box.width - 2.4 * notch), box.height * 0.62))
        }
    }
}

internal fun planBadge(layer: Layer.Badge, renderContext: RenderContext): LayerPlan {
    val box = layerBox(layer)
    val resolved = renderContext.fonts.resolve(layer.font, renderContext.tokens)
    val font = resolved.font
    val lines = layer.lines.map { applyTransform(it, layer.transform, renderContext.locale) }
    val geometry = geometry(layer.shape, box)
    val inner = geometry.inner

    // The largest size, from fontSize down, at which every line fits the inner box's width and the block its height.
    fun fits(size: Double): Boolean {
        val widest = lines.maxOfOrNull { line ->
            oneLine(
                text = line,
                font = font,
                size = size,
                letterSpacing = 0.0
            ).width
        } ?: 0.0
        val block = (lines.size - 1) * size * LINE_PITCH + capHeight(font, size)

        return widest <= inner.width && block <= inner.height
    }

    var size = layer.fontSize

    if (!fits(size)) {
        var low = SMALLEST_SIZE.coerceAtMost(size)
        var high = size
        repeat(12) {
            val mid = floor((low + high) / 2 * 100) / 100

            if (fits(mid))
                low = mid
            else
                high = mid
        }
        size = low
    }

    val pitch = size * LINE_PITCH
    val cap = capHeight(font, size)
    val top = inner.y + inner.height / 2 - ((lines.size - 1) * pitch + cap) / 2 + cap
    val baselines = lines.indices.map { top + it * pitch }
    val laid = lines.map {
        oneLine(
            text = it,
            font = font,
            size = size,
            letterSpacing = 0.0
        )
    }

    val fill = paintOf(layer.fill, box, renderContext)
    val textColor = resolveColor(layer.textColor, renderContext.tokens)
    val textMetrics = TextMetrics(
        fontSize = size,
        lines = lines.size,
        contentHeight = (lines.size - 1) * pitch + cap,
        baselines = baselines,
        lineWidths = laid.map { it.width },
        overflow = !fits(size),
        missingGlyphs = lines.any { font.canDisplayUpTo(it) != -1 },
        fontFallback = resolved.fallback
    )
    val metrics = metricsFor(
        layer = layer,
        bounds = box.grow(strokeReach(layer.stroke)),
        shadow = null,
        text = textMetrics
    )

    return LayerPlan(metrics = metrics, shadow = null) { g, _ ->
        g.paint = fill
        g.fill(geometry.outline)
        layer.stroke?.let {
            drawStroke(
                g = g,
                path = geometry.outline,
                stroke = it,
                renderContext = renderContext
            )
        }
        g.color = textColor
        laid.forEachIndexed { i, line ->
            line.layout.draw(g, (inner.x + (inner.width - line.width) / 2).toFloat(), baselines[i].toFloat())
        }
    }
}
