package io.github.clacy44.creative.pipeline.template.plan.compiler.decor

import io.github.clacy44.creative.pipeline.document.Point
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.GradientStop
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.FillSpec
import io.github.clacy44.creative.pipeline.template.ShapeSpec
import io.github.clacy44.creative.pipeline.template.StrokeSpec
import io.github.clacy44.creative.pipeline.template.plan.compiler.RING_WIDTH
import io.github.clacy44.creative.pipeline.template.plan.compiler.box
import io.github.clacy44.creative.pipeline.template.plan.compiler.brand
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.MAX_LAYOUT_SHAPES
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.bannerMarkShapes
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMark
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.markShapes
import io.github.clacy44.creative.pipeline.template.plan.compiler.number
import io.github.clacy44.creative.pipeline.template.plan.compiler.panelShape
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.DIAGONAL_DEGREES
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.shares
import kotlin.math.min
import kotlin.math.roundToInt

/** Four decimals, as every point of a decoration shape is written. */
internal fun round4(value: Double): Double = (value * 10_000).roundToInt() / 10_000.0

/** A point of a decoration shape, relative to its box, to four decimals. */
internal fun point(x: Double, y: Double) = Point(round4(x), round4(y))

/**
 * The scales of the three circles of arcs, from the largest that fits the area: the others are 72 and 44 percent of it.
 */
private val arcScales = listOf(1.0, 0.72, 0.44)

/**
 * The shapes of a panel whose word is a decoration word; [shape] is the artboard shape the panel is in, which sets the
 * angle's rise. [layout] and [type] are the shape's whole layout and the plan's family, which a texture mark reads to
 * keep off the words, the button, the badge, the logo and the product ([markShapes]); [line] is the width of a line in
 * the plan's type set; [angle] is the plan's angle in degrees. A texture mark gives its own shapes, and a lean gives one
 * parallelogram with a level top and bottom.
 */
internal fun decorShapes(
    number: Int,
    panel: Panel,
    shape: AspectClass,
    layout: ShapeLayout,
    type: PlanType,
    line: String = RING_WIDTH,
    angle: Int = DIAGONAL_DEGREES
): List<ShapeSpec> {
    if (panel.shape.isMark)
        return markShapes(number, panel, shape, layout, type, line, angle)

    val shapes = plainDecorShapes(number, panel, shape, line, angle)

    if (!panel.shape.isFade || !(panel.solidEdgeOnWindow(layout.picture?.area) || panel.solidEndAbutsPlain(layout.panels)))
        return shapes

    return shapes.map { it.copy(box = outsetAtSolidEdge(it.box, panel.shape)) }
}

/**
 * True when the solid end of this fade, which is over the picture, meets the edge of a plain panel of the same color over the picture in the same cell columns or rows, both panels at full opacity ([MAX_OPACITY]): the shortened scrim
 * (ShortScrim.kt) is such a pair, the plain panel that holds the words and the fade that ends it. Where that edge falls between two pixels, each of the two shapes covers the row by half and the picture shows through it as
 * a faint line, so the fade's solid end is outset by [FADE_OUTSET] over the plain panel, as it is on a window's edge ([solidEdgeOnWindow]). Only a pair at full opacity is outset: where a panel is see-through the row the outset overlaps
 * is painted twice and draws a darker line, also at a joint that falls on whole pixels and showed none.
 */
private fun Panel.solidEndAbutsPlain(panels: List<Panel>): Boolean {
    if (!overPicture || opacity != MAX_OPACITY)
        return false

    return panels.any { plain ->
        plain.shape == PanelShape.RECT && plain.overPicture && plain.opacity == MAX_OPACITY && plain.color == color && when (shape) {
            PanelShape.FADE_FROM_TOP -> plain.area.x == area.x && plain.area.w == area.w && plain.area.y + plain.area.h == area.y
            PanelShape.FADE_FROM_BOTTOM -> plain.area.x == area.x && plain.area.w == area.w && plain.area.y == area.y + area.h
            PanelShape.FADE_FROM_LEFT -> plain.area.y == area.y && plain.area.h == area.h && plain.area.x + plain.area.w == area.x
            else -> plain.area.y == area.y && plain.area.h == area.h && plain.area.x == area.x + area.w
        }
    }
}

/** How far, in pixels, the solid end of a fade that stands on the edge of the picture's window reaches out over the ground beyond it. */
private const val FADE_OUTSET = "1px"

/**
 * True when the solid end of this fade, which is over the picture, lies on an edge of the picture's [window] that is not an edge of
 * the artboard, whoever wrote the fade: the soft edge of a photo-led design (SoftEdge.kt) or a fade of the model's own or of a worked
 * plan. A window's edge that falls between two pixels leaves a row the picture covers by half, and the fade's own edge covers that row by
 * half again, so the picture shows through it as a faint line. That is a fault of the drawing at a half pixel, not of the soft edge, so
 * every fade that stands on a window's edge is outset by [FADE_OUTSET] there, so that the row is covered whole; a plan with such a fade
 * therefore compiles to another template than it did before, and a stored design of that shape is proved again (LayoutStore.kt).
 */
private fun Panel.solidEdgeOnWindow(window: Area?): Boolean {
    if (window == null || !overPicture)
        return false

    return when (shape) {
        PanelShape.FADE_FROM_TOP -> area.y == window.y && window.y > 0
        PanelShape.FADE_FROM_BOTTOM -> area.y + area.h == window.y + window.h && window.y + window.h < GRID
        PanelShape.FADE_FROM_LEFT -> area.x == window.x && window.x > 0
        else -> area.x + area.w == window.x + window.w && window.x + window.w < GRID
    }
}

/** [box] with the solid end of the fade [shape] moved out by [FADE_OUTSET], the far end where it was. */
private fun outsetAtSolidEdge(box: BoxSpec, shape: PanelShape): BoxSpec = when (shape) {
    PanelShape.FADE_FROM_TOP -> box.copy(y = "${box.y} - $FADE_OUTSET", h = "${box.h} + $FADE_OUTSET")
    PanelShape.FADE_FROM_BOTTOM -> box.copy(h = "${box.h} + $FADE_OUTSET")
    PanelShape.FADE_FROM_LEFT -> box.copy(x = "${box.x} - $FADE_OUTSET", w = "${box.w} + $FADE_OUTSET")
    else -> box.copy(w = "${box.w} + $FADE_OUTSET")
}

/**
 * The devices a plan adds to a banner of [shape] (PlanBanner.kt), compiled as the plan's own panels are but with the
 * slots "banner-[number]" (and "-arc2", "-arc3" of arcs): a plain word or a decoration word is one shape or the few it
 * is made of. A texture mark is compiled by [bannerMarkShapes], [marks] of its small shapes at most. [angle] is the
 * plan's angle in degrees.
 */
internal fun bannerDecorShapes(
    number: Int,
    panel: Panel,
    shape: AspectClass,
    angle: Int,
    line: String = RING_WIDTH,
    marks: Int = MAX_LAYOUT_SHAPES
): List<ShapeSpec> {
    if (panel.shape.isMark)
        return bannerMarkShapes(
            number = number,
            panel = panel,
            shape = shape,
            line = line,
            angle = angle,
            count = marks
        )

    val plain = if (panel.shape.isDecor) {
        plainDecorShapes(number, panel, shape, line, angle)
    } else {
        listOf(panelShape(number, panel, line))
    }

    return plain.map {
        it.copy(
            slot = "banner-" + it.slot.removePrefix("panel-"),
            name = "Banner " + it.name.replaceFirstChar { c -> c.lowercase() }
        )
    }
}

/** The shapes of a decoration word that is not a mark. */
private fun plainDecorShapes(number: Int, panel: Panel, shape: AspectClass, line: String, angle: Int): List<ShapeSpec> {
    val spec = ShapeSpec(
        slot = "panel-$number",
        name = "Panel $number",
        shape = ShapeKind.POLYGON,
        box = box(panel.area),
        fill = FillSpec(color = brand(panel.color)),
        aboveHero = panel.overPicture,
        opacity = panel.opacity / 100.0
    )
    val stroke = StrokeSpec(brand(panel.color), line)

    return when {
        panel.shape.isFade -> listOf(spec.copy(shape = ShapeKind.RECT, fill = fade(panel)))
        panel.shape == PanelShape.ARCS -> arcScales.mapIndexed { i, scale ->
            // The engine shrinks a box with an aspect of 1 to the largest square in it, centered: scaling both sides of
            // the same area by one factor about its center keeps the center.
            val side = if (i == 0) "" else " arc ${i + 1}"
            spec.copy(
                slot = "panel-$number" + if (i == 0) "" else "-arc${i + 1}",
                name = "Panel $number$side",
                shape = ShapeKind.ELLIPSE,
                box = scaledBox(panel.area, scale),
                fill = null,
                stroke = stroke
            )
        }
        panel.shape == PanelShape.ROUNDED_OUTLINE -> listOf(
            spec.copy(
                shape = ShapeKind.RECT,
                cornerRadius = "0.03u",
                fill = null,
                stroke = stroke
            )
        )
        panel.shape == PanelShape.RECT_OUTLINE -> {
            listOf(spec.copy(shape = ShapeKind.RECT, fill = null, stroke = stroke))
        }
        panel.shape.isOutline -> listOf(spec.copy(points = decorPoints(panel, shape, angle), fill = null, stroke = stroke))
        else -> listOf(spec.copy(points = decorPoints(panel, shape, angle)))
    }
}

/**
 * The box of one circle of arcs: [area] scaled by [scale] about its center, in twelfths with fractions, a square at the
 * center of the area.
 */
private fun scaledBox(area: Area, scale: Double): BoxSpec {
    fun twelfths(value: Double, unit: String) = "${number(value / GRID)}$unit"

    return BoxSpec(
        x = twelfths(area.x + area.w * (1 - scale) / 2, "w"),
        y = twelfths(area.y + area.h * (1 - scale) / 2, "h"),
        w = twelfths(area.w * scale, "w"),
        h = twelfths(area.h * scale, "h"),
        aspect = 1.0
    )
}

/**
 * The fill of a fade: the color, solid at the named edge and to the middle of the area, then fading to nothing at the
 * opposite edge. The angle of a linear fill runs from its first stop.
 */
private fun fade(panel: Panel): FillSpec {
    val angle = when (panel.shape) {
        PanelShape.FADE_FROM_LEFT -> 0.0
        PanelShape.FADE_FROM_TOP -> 90.0
        PanelShape.FADE_FROM_RIGHT -> 180.0
        else -> 270.0
    }

    val color = brand(panel.color)
    val stops = listOf(
        GradientStop(offset = 0.0, color = color, opacity = 1.0),
        GradientStop(offset = 0.5, color = color, opacity = 1.0),
        GradientStop(offset = 1.0, color = color, opacity = 0.0)
    )

    return FillSpec(gradient = Fill.Linear(angle, stops))
}

/**
 * Whether [cell] (one cell of the grid) counts as covered by this panel when it is over the picture: any cell of its
 * area, and for a fade only the cells whose center lies within [FADE_COVER_SHARE] of the fade's length from its solid
 * edge.
 */
internal fun Panel.coversCell(cell: Area): Boolean {
    if (!area.shares(cell))
        return false

    return when (shape) {
        PanelShape.FADE_FROM_LEFT -> cell.x + 0.5 - area.x <= FADE_COVER_SHARE * area.w
        PanelShape.FADE_FROM_RIGHT -> area.x + area.w - (cell.x + 0.5) <= FADE_COVER_SHARE * area.w
        PanelShape.FADE_FROM_TOP -> cell.y + 0.5 - area.y <= FADE_COVER_SHARE * area.h
        PanelShape.FADE_FROM_BOTTOM -> area.y + area.h - (cell.y + 0.5) <= FADE_COVER_SHARE * area.h
        else -> true
    }
}

/**
 * Whether [area], which lies within a fade panel, lies in the half of it that is solid: exact in whole cells, with no
 * rounding.
 */
internal fun Panel.holdsInSolidHalf(area: Area): Boolean = when (shape) {
    PanelShape.FADE_FROM_LEFT -> 2 * (area.x + area.w - this.area.x) <= this.area.w
    PanelShape.FADE_FROM_RIGHT -> 2 * (this.area.x + this.area.w - area.x) <= this.area.w
    PanelShape.FADE_FROM_TOP -> 2 * (area.y + area.h - this.area.y) <= this.area.h
    PanelShape.FADE_FROM_BOTTOM -> 2 * (this.area.y + this.area.h - area.y) <= this.area.h
    else -> true
}

private fun decorPoints(panel: Panel, shape: AspectClass, angle: Int): List<Point> {
    val r = rise(panel.area, shape, angle)

    // The corner words' long edge: the side of the area it runs along is cut short when the area is too thin for the
    // angle.
    val along = min(1.0, 1 / r)
    val across = min(1.0, r)

    return when (panel.shape) {
        PanelShape.BAND_UP, PanelShape.BAND_UP_OUTLINE -> listOf(
            point(0.0, r),
            point(1.0, 0.0),
            point(1.0, 1 - r),
            point(0.0, 1.0)
        )
        PanelShape.BAND_DOWN, PanelShape.BAND_DOWN_OUTLINE -> listOf(
            point(0.0, 0.0),
            point(1.0, r),
            point(1.0, 1.0),
            point(0.0, 1 - r)
        )
        PanelShape.CORNER_TOP_LEFT -> listOf(point(0.0, 0.0), point(along, 0.0), point(0.0, across))
        PanelShape.CORNER_TOP_RIGHT -> listOf(point(1 - along, 0.0), point(1.0, 0.0), point(1.0, across))
        PanelShape.CORNER_BOTTOM_LEFT -> listOf(point(0.0, 1 - across), point(along, 1.0), point(0.0, 1.0))
        PanelShape.CORNER_BOTTOM_RIGHT -> listOf(point(1.0, 1 - across), point(1.0, 1.0), point(1 - along, 1.0))
        PanelShape.LEAN_RIGHT -> listOf(point(0.4, 0.0), point(1.0, 0.0), point(0.6, 1.0), point(0.0, 1.0))
        PanelShape.LEAN_LEFT -> listOf(point(0.0, 0.0), point(0.6, 0.0), point(1.0, 1.0), point(0.4, 1.0))
        PanelShape.TRIANGLE, PanelShape.TRIANGLE_OUTLINE -> listOf(point(0.5, 0.0), point(1.0, 1.0), point(0.0, 1.0))
        else -> error("${panel.shape.word} is not a decoration word")
    }
}
