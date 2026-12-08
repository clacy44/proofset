package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.BadgeLayer
import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.GroupLayer
import io.github.clacy44.creative.pipeline.document.ImageLayer
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.LinearFill
import io.github.clacy44.creative.pipeline.document.LogoLayer
import io.github.clacy44.creative.pipeline.document.ShapeKind
import io.github.clacy44.creative.pipeline.document.ShapeLayer
import io.github.clacy44.creative.pipeline.document.SolidFill
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.FontRegistry
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.template.BuildResult
import io.github.clacy44.creative.pipeline.template.Built
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Failed
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.buildDocument
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The virtual frame of a format that has a safe area of its own (among the presets, the story): the real frame with
 * only the covered top and bottom bands cut off, as a format of its own with no safe area, so the engine lays it out as
 * it lays out any size of its class (the story's 1080 by 1138 is a square-class size). Null for a format with no safe
 * area of its own.
 */
internal fun virtualFormatOf(format: Format): Format? {
    val s = format.safeArea ?: return null
    val height = (format.height - s.top - s.bottom).roundToInt()
    return if (height < MIN_VIRTUAL_HEIGHT) null else format.copy(height = height, safeArea = null)
}

/** The size a layout is built at: the virtual frame of [format] where it has one, else [format] itself. */
internal fun layoutFormatOf(format: Format): Format = virtualFormatOf(format) ?: format

/**
 * The class whose layout a plan's template draws at [format]: the class of its virtual frame where it has a safe area
 * of its own (the story is square), else [aspectClassOf] of the size.
 */
fun layoutClassOf(format: Format): AspectClass = aspectClassOf(layoutFormatOf(format))

/**
 * The class whose layout [template] draws at [format]: [layoutClassOf] for a template that takes the virtual frame,
 * [aspectClassOf] of the size for any other (a built-in family lays the story out as a tall size).
 */
fun layoutClassOf(template: Template, format: Format): AspectClass = if (template.virtualFrame) layoutClassOf(format) else aspectClassOf(format)

/**
 * The part of [format]'s artboard that [template]'s layout is built for: the virtual frame, set below the covered top
 * band, where the template takes one; else the whole artboard.
 */
internal fun layoutArtboardOf(template: Template, format: Format): Box {
    val virtual = if (template.virtualFrame) virtualFormatOf(format) else null
    return if (virtual == null) Box(0.0, 0.0, format.width.toDouble(), format.height.toDouble()) else Box(0.0, checkNotNull(format.safeArea).top, virtual.width.toDouble(), virtual.height.toDouble())
}

private const val MIN_VIRTUAL_HEIGHT = 16

/** How near the virtual frame's top or bottom, in pixels, a box's side is to count as on it. */
private const val EDGE_TOLERANCE = 0.5

/** How close to 0 or 1 a point of a polygon must be to lie on the top or bottom edge of its box. */
private const val EDGE_SHARE = 1e-3

/**
 * Builds [format] for a template that takes the virtual frame: the layout of [virtualFormatOf] is built by
 * [buildDocument] unchanged, then every layer is moved down by the top band, what touched the frame's top or bottom is
 * carried out to the real edge ([bled]), and the document's artboard is the real one.
 */
internal fun buildInVirtualFrame(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry
): BuildResult {
    val virtual = checkNotNull(virtualFormatOf(format)) { "a format with no safe area of its own has no virtual frame" }
    return when (val built = buildDocument(template, virtual, content, tokens, fonts)) {
        is Failed -> built
        is Built -> {
            val s = checkNotNull(format.safeArea)
            val layers = built.document.layers.flatMap { bled(it, s.top, virtual.height.toDouble(), format.height.toDouble()) }
            Built(built.document.copy(artboard = Artboard(format.width, format.height, built.document.artboard.background, Insets(s.top, s.right, s.bottom, s.left)), layers = layers))
        }
    }
}

/**
 * [layer] of the virtual frame moved down by [top] in the real frame of height [frame]; the ground covers the whole
 * frame. What bleeds goes out to the real edge it touched: a rectangle with a fill that is one color; and the backdrop
 * of a split picture (a backdrop layer with the product as a layer of its own), when it has no mask: its window grows
 * to the real edge and the renderer's cover crop takes a larger slice of the scenery, its tone kept, while the product
 * keeps the box the virtual build gave it, moved down. A single photograph ("hero") is NOT carried out: a window that
 * grows takes a cover crop of a taller shape, so a 540 by 1138 window that bleeds to 540 by 1920 shows a third less of
 * the photograph's width and cuts the product (measured: the example plan's story is cut 6% left, 5% right and 17% at
 * the bottom, drawn at 94% of the frame); it is only moved, and the ground shows in the covered bands. A polygon with a
 * straight edge on the virtual top or bottom gets a rectangle of the same fill, spanning that edge, out to the real
 * edge. A fade (a rectangle with a vertical linear fill) that ends on the virtual top or bottom gets a rectangle in its
 * end color (and the stop's opacity) from that edge to the real one, so no line shows at the old boundary. An ellipse,
 * a ring, an arch, a masked window, a single photograph and the product are only moved.
 */
private fun bled(layer: Layer, top: Double, virtualHeight: Double, frame: Double): List<Layer> {
    if (layer is ShapeLayer && layer.id == "background") return listOf(layer.copy(y = 0.0, height = frame))
    val moved = layer.movedDown(top)
    val onTop = layer.y <= EDGE_TOLERANCE
    val onBottom = layer.y + layer.height >= virtualHeight - EDGE_TOLERANCE
    val y0 = if (onTop) 0.0 else moved.y
    val y1 = if (onBottom) frame else moved.y + moved.height
    return when (moved) {
        is ImageLayer if moved.slot == "backdrop" && moved.mask == null -> listOf(moved.copy(y = y0, height = y1 - y0))
        is ShapeLayer if moved.shape == ShapeKind.RECT && moved.fill is SolidFill && moved.stroke == null -> listOf(moved.copy(y = y0, height = y1 - y0))
        is ShapeLayer if moved.shape == ShapeKind.RECT && moved.fill is LinearFill && moved.stroke == null -> listOf(moved) + fadeTails(moved, onTop, onBottom, frame)
        is ShapeLayer if moved.shape == ShapeKind.POLYGON && moved.fill is SolidFill && moved.points.isNotEmpty() -> polygonBleeds(moved, onTop, onBottom, frame) + moved
        else -> listOf(moved)
    }
}

/**
 * The rectangles that carry a fade (a rectangle with a linear fill that runs from top to bottom, 90 degrees, or from
 * bottom to top, 270) on to the frame's edge in its end color: from the virtual top (when [onTop]) up to the frame's
 * top, from the virtual bottom ([onBottom]) down to [frame]. A fill at another angle, or a stop with no opacity at that
 * end, adds nothing.
 */
private fun fadeTails(fade: ShapeLayer, onTop: Boolean, onBottom: Boolean, frame: Double): List<Layer> = buildList {
    val fill = fade.fill as LinearFill
    val down = abs(fill.angle - 90.0) < 1.0
    if (!down && abs(fill.angle - 270.0) >= 1.0) return@buildList
    val stops = fill.stops.sortedBy { it.offset }
    fun tail(atTop: Boolean) {
        val stop = if (atTop == down) stops.first() else stops.last()
        val from = if (atTop) 0.0 else fade.y + fade.height
        val to = if (atTop) fade.y else frame
        if (to - from <= EDGE_TOLERANCE || stop.opacity * fade.opacity <= 0.0) return
        val suffix = if (atTop) "-bleed-top" else "-bleed-bottom"
        add(ShapeLayer(
            id = fade.id + suffix, name = fade.name + (if (atTop) " (top bleed)" else " (bottom bleed)"), slot = fade.slot?.plus(suffix), x = fade.x, y = from, width = fade.width, height = to - from,
            opacity = fade.opacity * stop.opacity, shape = ShapeKind.RECT, fill = SolidFill(stop.color)
        ))
    }
    if (onTop) tail(true)
    if (onBottom) tail(false)
}

/**
 * The rectangles that carry a polygon's straight edge on the virtual top (when [onTop]) or bottom ([onBottom]) out to
 * the frame's edge, in the polygon's fill, before the polygon.
 */
private fun polygonBleeds(polygon: ShapeLayer, onTop: Boolean, onBottom: Boolean, frame: Double): List<Layer> = buildList {
    fun edge(atTop: Boolean): ShapeLayer? {
        val ends = polygon.points.filter { if (atTop) it.y <= EDGE_SHARE else it.y >= 1.0 - EDGE_SHARE }
        if (ends.size < 2) return null
        val left = polygon.x + ends.minOf { it.x } * polygon.width
        val right = polygon.x + ends.maxOf { it.x } * polygon.width
        if (right - left <= EDGE_TOLERANCE) return null
        val from = if (atTop) 0.0 else polygon.y + polygon.height
        val to = if (atTop) polygon.y else frame
        if (to - from <= EDGE_TOLERANCE) return null
        val suffix = if (atTop) "-bleed-top" else "-bleed-bottom"
        return ShapeLayer(
            id = polygon.id + suffix, name = polygon.name + (if (atTop) " (top bleed)" else " (bottom bleed)"), slot = polygon.slot?.plus(suffix), x = left, y = from, width = right - left, height = to - from,
            opacity = polygon.opacity, shape = ShapeKind.RECT, fill = polygon.fill
        )
    }
    if (onTop) edge(true)?.let { add(it) }
    if (onBottom) edge(false)?.let { add(it) }
}

private fun Layer.movedDown(dy: Double): Layer = when (this) {
    is TextLayer -> copy(y = y + dy)
    is ShapeLayer -> copy(y = y + dy)
    is ImageLayer -> copy(y = y + dy)
    is LogoLayer -> copy(y = y + dy)
    is CtaLayer -> copy(y = y + dy)
    is BadgeLayer -> copy(y = y + dy)
    is GroupLayer -> copy(y = y + dy)
}
