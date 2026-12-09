package io.github.clacy44.creative.pipeline.render.draw

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.Point
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.Stroke
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.LayerPlan
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.render.grow
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.metricsFor
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.Paint
import java.awt.Shape
import java.awt.geom.Arc2D
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.geom.Point2D
import java.awt.geom.Rectangle2D
import java.awt.geom.RoundRectangle2D
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Stroke corners are mitered, so a stroked corner reaches half the width times this far from the edge. */
private const val MITER_REACH = 1.42

/**
 * The outline of [kind] in the box. ARCH is the box with its top edge replaced by a semicircle whose diameter is the
 * box width; when the box is shorter than half its width it is the top half-ellipse of the box.
 */
internal fun shapePath(kind: ShapeKind, box: Box, cornerRadius: Double, points: List<Point>): Shape = when (kind) {
    ShapeKind.RECT -> {
        val radius = min(cornerRadius, min(box.width, box.height) / 2)

        if (radius <= 0.0)
            Rectangle2D.Double(box.x, box.y, box.width, box.height)
        else
            RoundRectangle2D.Double(box.x, box.y, box.width, box.height, 2 * radius, 2 * radius)
    }
    ShapeKind.ELLIPSE -> Ellipse2D.Double(box.x, box.y, box.width, box.height)
    ShapeKind.POLYGON -> polygon(points.map { Point2D.Double(box.x + it.x * box.width, box.y + it.y * box.height) })
    ShapeKind.ARCH -> archPath(box)
}

internal fun polygon(corners: List<Point2D>): Path2D.Double {
    val path = Path2D.Double()
    corners.forEachIndexed { index, corner ->
        if (index == 0) path.moveTo(corner.x, corner.y) else path.lineTo(corner.x, corner.y)
    }
    path.closePath()

    return path
}

private fun archPath(box: Box): Shape {
    val radius = box.width / 2
    val rise = min(radius, box.height) // a box shorter than half its width gets the top half-ellipse of the box
    val path = Path2D.Double()
    path.moveTo(box.x, box.y + box.height)
    path.lineTo(box.x, box.y + rise)

    // Arc2D angles run counter-clockwise on screen: from 180 (left) to 0 (right) through 90 (top).
    path.append(Arc2D.Double(box.x, box.y, box.width, 2 * rise, 180.0, -180.0, Arc2D.OPEN), true)
    path.lineTo(box.x + box.width, box.y + box.height)
    path.closePath()

    return path
}

/**
 * The paint for [fill] over [box]: a flat color, or a linear gradient laid across the box at the fill's angle (0 =
 * left to right, 90 = top to bottom).
 */
internal fun paintOf(fill: Fill, box: Box, renderContext: RenderContext): Paint = when (fill) {
    is Fill.Solid -> resolveColor(fill.color, renderContext.tokens)
    is Fill.Linear -> {
        val angle = Math.toRadians(fill.angle)
        val dx = cos(angle)
        val dy = sin(angle)
        // CSS rule: the gradient line is as long as the box is deep along the direction, so the corners get the end
        // colors.
        val length = abs(box.width * dx) + abs(box.height * dy)
        val cx = box.x + box.width / 2
        val cy = box.y + box.height / 2
        val stops = fill.stops
        val start = Point2D.Double(cx - dx * length / 2, cy - dy * length / 2)
        val end = Point2D.Double(cx + dx * length / 2, cy + dy * length / 2)
        val fractions = increasing(stops.map { it.offset })
        val colors = stops.map { stop ->
            val base = resolveColor(stop.color, renderContext.tokens)
            Color(base.red, base.green, base.blue, (base.alpha * stop.opacity.coerceIn(0.0, 1.0)).toInt())
        }.toTypedArray()

        LinearGradientPaint(start, end, fractions, colors)
    }
}

/** LinearGradientPaint needs strictly increasing fractions in 0..1; equal offsets (a hard stop) are nudged apart. */
private fun increasing(offsets: List<Double>): FloatArray {
    val out = FloatArray(offsets.size)
    offsets.forEachIndexed { i, o ->
        val floor = if (i == 0) 0f else out[i - 1] + 1e-4f
        out[i] = max(o.toFloat().coerceIn(0f, 1f), floor)
    }

    val top = out.last()

    if (top > 1f)
        for (i in out.indices)
            out[i] = out[i] / top

    return out
}

internal fun strokeOf(stroke: Stroke) = BasicStroke(
    stroke.width.toFloat(),
    BasicStroke.CAP_BUTT,
    BasicStroke.JOIN_MITER,
    10f
)

/** Strokes [path] with [stroke] (centered on the edge). */
internal fun drawStroke(g: Graphics2D, path: Shape, stroke: Stroke, renderContext: RenderContext) {
    if (stroke.width <= 0.0)
        return

    g.color = resolveColor(stroke.color, renderContext.tokens)
    g.stroke = strokeOf(stroke)
    g.draw(path)
}

internal fun strokeReach(stroke: Stroke?): Double =
    if (stroke == null || stroke.width <= 0.0) 0.0 else stroke.width / 2 * MITER_REACH

internal fun planShape(layer: Layer.Shape, renderContext: RenderContext): LayerPlan {
    val box = layerBox(layer)
    val path = shapePath(
        kind = layer.shape,
        box = box,
        cornerRadius = layer.cornerRadius,
        points = layer.points
    )

    // A layer with neither fill nor stroke draws nothing; its box still selects it in the editor.
    val paint = layer.fill?.let { paintOf(it, box, renderContext) }
    val metrics = metricsFor(layer = layer, bounds = box.grow(strokeReach(layer.stroke)), shadow = null)

    return LayerPlan(metrics = metrics, shadow = null) { g, _ ->
        if (paint != null) {
            g.paint = paint
            g.fill(path)
        }

        layer.stroke?.let { stroke -> drawStroke(g, path, stroke, renderContext) }
    }
}
