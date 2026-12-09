package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.document.BadgeLayer
import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.LogoLayer
import io.github.clacy44.creative.pipeline.document.ShapeLayer
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.document.style.BadgeShape
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.LinearFill
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.SolidFill
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.coverSource
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_COVER_OPACITY
import java.awt.Shape
import java.awt.geom.AffineTransform
import java.awt.geom.Ellipse2D
import java.awt.geom.Point2D
import java.awt.geom.Rectangle2D
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Where the drawn product lies for one crop, and the shares of its width and height that `view` leaves out on each
 * side.
 */
internal class Edges(
    val drawn: Box,
    val cuts: List<Double>
) {
    val cutHigh: Double = min(1.0, cuts[2] + cuts[3])
    val cutWide: Double = min(1.0, cuts[0] + cuts[1])

    /** Whether the cut is more than [PICTURE_MAX_CUT], as [heroFindings] reports it. */
    val reportedCut: Boolean = max(cutWide, cutHigh) > PICTURE_MAX_CUT
}

internal fun edgesOf(facts: PictureFacts, subject: Frac, window: Box, view: Box?, crop: Crop, product: Box?): Edges {
    val drawn = product ?: drawnSubject(facts, subject, window, coverSource(facts.width.toDouble(), facts.height.toDouble(), window, crop))
    val left = if (view == null) 1.0 else ((view.x - drawn.x) / drawn.width).coerceIn(0.0, 1.0)
    val right = if (view == null) 0.0 else ((drawn.x + drawn.width - (view.x + view.width)) / drawn.width).coerceIn(0.0, 1.0)
    val top = if (view == null) 1.0 else ((view.y - drawn.y) / drawn.height).coerceIn(0.0, 1.0)
    val bottom = if (view == null) 0.0 else ((drawn.y + drawn.height - (view.y + view.height)) / drawn.height).coerceIn(0.0, 1.0)
    return Edges(drawn, listOf(left, right, top, bottom))
}

/**
 * The gap from the product to each window edge that lies inside the artboard, as a share of the window's width or
 * height; negative when the product runs past the edge.
 */
internal fun gapsOf(drawn: Box, window: Box, artboard: Box): List<Triple<String, Double, Boolean>> = listOf(
    Triple("left", (drawn.x - window.x) / window.width, window.x > EDGE_TOLERANCE),
    Triple(
        "right",
        (window.x + window.width - drawn.x - drawn.width) / window.width,
        window.x + window.width < artboard.width - EDGE_TOLERANCE
    ),
    Triple("top", (drawn.y - window.y) / window.height, window.y > artboard.y + EDGE_TOLERANCE),
    Triple(
        "bottom",
        (window.y + window.height - drawn.y - drawn.height) / window.height,
        window.y + window.height < artboard.y + artboard.height - EDGE_TOLERANCE
    )
).filter { it.third }

internal fun maskWord(kind: ShapeKind): String = when (kind) {
    ShapeKind.ARCH -> "arch"
    ShapeKind.ELLIPSE -> "round"
    else -> "shaped"
}

internal fun intersection(a: Box, b: Box): Box? {
    val x0 = max(a.x, b.x)
    val y0 = max(a.y, b.y)
    val x1 = min(a.x + a.width, b.x + b.width)
    val y1 = min(a.y + a.height, b.y + b.height)
    return if (x1 > x0 && y1 > y0) Box(x0, y0, x1 - x0, y1 - y0) else null
}

internal fun Box.contains(point: Point2D): Boolean = point.x >= x && point.x <= x + width && point.y >= y && point.y <= y + height

internal fun samplePoints(rect: Box): List<Point2D> =
    (0 until PICTURE_SAMPLES).flatMap { i ->
        (0 until PICTURE_SAMPLES).map { j ->
            Point2D.Double(
                rect.x + (i + 0.5) / PICTURE_SAMPLES * rect.width,
                rect.y + (j + 0.5) / PICTURE_SAMPLES * rect.height
            )
        }
    }

internal fun covers(layer: Layer): Boolean = when (layer) {
    is ShapeLayer -> layer.fill != null && layer.opacity >= MIN_COVER_OPACITY / 100.0
    is BadgeLayer, is LogoLayer, is TextLayer, is CtaLayer -> true
    else -> false
}

/** The outline of what a layer draws, turned about its center as the renderer turns it. */
internal fun outlineOf(layer: Layer): Shape {
    val box = boxOf(layer)
    val shape: Shape = when (layer) {
        is ShapeLayer -> shapePath(layer.shape, box, layer.cornerRadius, layer.points)
        // A circle badge shows only its inscribed circle; every other badge fills its box.
        is BadgeLayer if layer.shape == BadgeShape.CIRCLE -> {
            val side = min(box.width, box.height)
            Ellipse2D.Double(box.x + (box.width - side) / 2, box.y + (box.height - side) / 2, side, side)
        }

        else -> Rectangle2D.Double(box.x, box.y, box.width, box.height)
    }
    if (layer.rotation == 0.0) return shape
    return AffineTransform
        .getRotateInstance(Math.toRadians(layer.rotation), box.x + box.width / 2, box.y + box.height / 2)
        .createTransformedShape(shape)
}

/**
 * How opaque [fill] is at the point, from 0 to 1: a flat color is opaque; a gradient has the opacity of its stops
 * along its line, laid as the renderer lays it.
 */
internal fun opacityAt(fill: Fill, box: Box, point: Point2D): Double = when (fill) {
    is SolidFill -> 1.0
    is LinearFill -> {
        val angle = Math.toRadians(fill.angle)
        val dx = cos(angle)
        val dy = sin(angle)
        val length = abs(box.width * dx) + abs(box.height * dy)
        val t = if (length == 0.0) 0.0 else (((point.x - (box.x + box.width / 2)) * dx + (point.y - (box.y + box.height / 2)) * dy) / length + 0.5).coerceIn(0.0, 1.0)
        val stops = fill.stops
        val after = stops.indexOfFirst { it.offset >= t }
        when {
            after == 0 -> stops.first().opacity
            after < 0 -> stops.last().opacity
            else -> {
                val a = stops[after - 1]
                val b = stops[after]
                if (b.offset <= a.offset) b.opacity else a.opacity + (b.opacity - a.opacity) * (t - a.offset) / (b.offset - a.offset)
            }
        }
    }
}

internal fun hides(layer: Layer, point: Point2D): Boolean {
    if (!outlineOf(layer).contains(point)) return false
    val fill = (layer as? ShapeLayer)?.fill ?: return true
    return opacityAt(fill, boxOf(layer), point) * layer.opacity >= MIN_COVER_OPACITY / 100.0
}

/**
 * The end of the slot of the second and third circle of an arcs panel ("panel-4-arc3"), which the plan wrote as one
 * panel.
 */
private val arcSlotSuffix = Regex("-arc\\d+$")

/**
 * What a layer is called in a sentence: "panel 1", "button", "badge", "logo", "headline"; a circle of an arcs panel is
 * called by the panel.
 */
internal fun nameOf(layer: Layer): String = when (layer) {
    is CtaLayer -> "button"
    is BadgeLayer -> "badge"
    is LogoLayer -> "logo"
    else -> (layer.slot ?: layer.id).replace(arcSlotSuffix, "").replace('-', ' ')
}

/**
 * The name as an object in a sentence: "panel 1" and "scrim" stand alone, "the button" and "the headline" take an
 * article.
 */
internal fun objectOf(name: String): String = if (name.any { it.isDigit() }) name else "the $name"

internal fun cellsOf(from: Double, to: Double, length: Double): String {
    val first = floor(from / length * GRID + 1e-9).toInt().coerceIn(0, GRID - 1)
    val last = (ceil(to / length * GRID - 1e-9).toInt() - 1).coerceIn(first, GRID - 1)
    return "$first to $last"
}

/** Where the product lies as a sentence says it: "which lies in columns 7 to 10 and rows 3 to 10 (counted from 0)". */
internal fun liesIn(measure: HeroMeasure): String =
    "which lies in columns ${cellsOf(measure.drawn.x, measure.drawn.x + measure.drawn.width, measure.artboard.width)} and rows " +
        "${cellsOf(measure.drawn.y - measure.artboard.y, measure.drawn.y - measure.artboard.y + measure.drawn.height, measure.artboard.height)} (counted from 0)"
