package io.github.clacy44.creative.pipeline.template.plan

import io.github.clacy44.creative.pipeline.document.Point
import io.github.clacy44.creative.pipeline.document.ShapeKind
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.FillSpec
import io.github.clacy44.creative.pipeline.template.LengthTerm
import io.github.clacy44.creative.pipeline.template.LengthUnit
import io.github.clacy44.creative.pipeline.template.ShapeSpec
import io.github.clacy44.creative.pipeline.template.layout.frameOf
import io.github.clacy44.creative.pipeline.template.layout.layoutFormatOf
import io.github.clacy44.creative.pipeline.template.layout.moveInside
import io.github.clacy44.creative.pipeline.template.layout.turned
import io.github.clacy44.creative.pipeline.template.parseLength
import io.github.clacy44.creative.pipeline.template.plan.rules.logoCells
import io.github.clacy44.creative.pipeline.template.plan.rules.sizesOf
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// The texture marks of the plan language: a panel of one of these words stands for many small shapes (dots, hatch
// lines, rays, chevrons) and not for one. The studio draws only the marks that keep off the words, the button, the
// badge, the logo's corner and the product, and a mark is never a reason to refuse a plan (PlanRules.kt).

/** The nine texture marks: dots, hatch, perforation, barcode, rays, rule, cornerMarks, chevrons and brush. */
internal val MARK_WORDS: Set<PanelShape> = setOf(
    PanelShape.DOTS,
    PanelShape.HATCH,
    PanelShape.PERFORATION,
    PanelShape.BARCODE,
    PanelShape.RAYS,
    PanelShape.RULE,
    PanelShape.CORNER_MARKS,
    PanelShape.CHEVRONS,
    PanelShape.BRUSH
)

/**
 * True for a texture mark: it draws many small shapes, none of which may lie on the words or the product, and it never
 * counts as covering the picture.
 */
internal val PanelShape.isMark: Boolean get() = this in MARK_WORDS

/**
 * The most decoration shapes one shape layout may hold: the cap that the template check (Templates.kt) holds every
 * layout to.
 */
internal const val MAX_LAYOUT_SHAPES = 32

/** The most small shapes one mark panel is made of before the studio keeps off the words. */
internal const val MAX_MARK_SHAPES = 16

/**
 * The widest a hairline can be drawn, in cells: 0.012u of an artboard whose short side is the cell's own side is 0.144
 * of a cell, and a pixel more at the smallest sizes. A mark's reach counts it.
 */
private const val LINE_CELLS = 0.16

/** What rounding forgives, in cells, so that a box that ends on a cell's edge does not take the next cell. */
private const val EDGE = 1e-6

/** The widths, in units, of the twelve bars of a barcode; every gap between two bars is one unit. */
internal val barcodeBars: List<Int> = listOf(2, 1, 3, 1, 1, 2, 1, 3, 2, 1, 1, 2)

/** The angle between the centers of two neighboring rays, in degrees, and how wide one ray is. */
private const val RAY_STEP = 22.5
private const val RAY_WIDTH = 11.0

/** The share of its own depth that the arm of a chevron is thick. */
private const val CHEVRON_ARM = 0.55

/**
 * The strokes of a brush, and how far one stroke lies from the next as a multiple of a stroke's thickness (a little
 * more than 1: the strokes do not touch).
 */
private const val BRUSH_STROKES = 3
private const val BRUSH_PITCH = 1.12

/**
 * Where each stroke of a brush starts along the bundle and how long it is, as shares of the bundle's length: the first
 * is the longest, the others stand back from it.
 */
private val brushStarts = listOf(0.0, 0.06, 0.02)
private val brushLengths = listOf(0.96, 0.88, 0.76)

/** How much of the area's short side the width of the whole bundle of strokes takes. */
private const val BRUSH_BUNDLE = 0.6

/**
 * One stroke's outline in its own frame, along the stroke from 0 to 1 and across it from -1 to 1 (the stroke's edge
 * when the brush is full): the upper edge from the start to the end, a notch where the bristles part, and the lower
 * edge back to the start. Fifteen points, one under the limit of a polygon (16).
 */
private val brushOutline: List<Pair<Double, Double>> = listOf(
    0.0 to -0.55, 0.12 to -0.95, 0.3 to -1.0, 0.5 to -0.9, 0.7 to -1.0, 0.88 to -0.8, 1.0 to -0.35,
    0.92 to -0.05, 1.0 to 0.25,
    0.86 to 0.8, 0.66 to 1.0, 0.46 to 0.85, 0.26 to 1.0, 0.1 to 0.8, 0.0 to 0.5
)

/**
 * How far the points of a stroke move from [brushOutline], along it and across it, at most, as shares of the stroke's
 * length and of its half thickness.
 */
private const val BRUSH_JITTER_ALONG = 0.025
private const val BRUSH_JITTER_ACROSS = 0.14

/** How solid each of the three chevrons is, as a share of the panel's opacity: the first is the faintest. */
private val chevronOpacities = listOf(0.4, 0.7, 1.0)

private val markSlotPattern = Regex("panel-\\d+-m\\d+")

/** The slot of the small shape [k] (from 1) of the mark panel [number]; the same name every time. */
internal fun markSlot(number: Int, k: Int): String = "panel-$number-m$k"

/** True when [slot] is the slot of a small shape of a mark panel. */
internal fun isMarkSlot(slot: String?): Boolean = slot != null && markSlotPattern.matches(slot)

/** A box in cells of the grid, as fractions of a cell. */
private data class MarkReach(
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double
)

/**
 * One small shape of a mark before the studio decides to keep it: how it is drawn ([kind], [box], [points], [opacity]
 * as a share of the panel's) and the [reach], the box in cells that it lies in at every size of the shape. A hairline's
 * reach counts the widest it can be drawn.
 */
private class MarkPart(
    val kind: ShapeKind,
    val box: BoxSpec,
    val reach: MarkReach,
    val points: List<Point> = emptyList(),
    val opacity: Double = 1.0
)

/**
 * The area of a mark panel as the geometry sees it: sizes are in cell heights, so that a square is a square, in the
 * nominal artboard of the shape. [aspect] is the width of a cell over its height there. A part is placed in the frame
 * by [place], so it lies in the panel's area in cells whatever the size of the artboard; [line] is a hairline's width.
 */
private class MarkFrame(
    val area: Area,
    val aspect: Double,
    val line: String
) {
    val width = area.w * aspect
    val height = area.h.toDouble()
    val long = max(width, height)
    val short = min(width, height)
    val wide = width >= height

    /**
     * The reach, in cells, of the box that starts at [x], [y] (cell heights from the area's corner) and is [w] by [h]
     * cell heights.
     */
    fun place(x: Double, y: Double, w: Double, h: Double) = MarkReach(area.x + x / aspect, area.y + y, w / aspect, h)
}

private fun cellBox(r: MarkReach, aspect: Double? = null) =
    BoxSpec(
        "${number(r.x / GRID)}w",
        "${number(r.y / GRID)}h",
        "${number(r.w / GRID)}w",
        "${number(r.h / GRID)}h",
        aspect
    )

/** A length written as a sum of terms, as the template files write one. */
private fun joinLength(terms: List<LengthTerm>): String = terms.withIndex().joinToString("") { (i, term) ->
    val unit = term.unit.name.lowercase()
    when {
        i == 0 -> "${number(term.value)}$unit"
        term.value < 0 -> " - ${number(-term.value)}$unit"
        else -> " + ${number(term.value)}$unit"
    }
}

/**
 * [cells] twelfths of the artboard's [unit], moved by [times] widths of the line: 0 starts the line there, -0.5 centers
 * it there and -1 ends it there.
 */
private fun lengthAt(cells: Double, unit: LengthUnit, line: String, times: Double): String {
    val moved = if (times == 0.0) emptyList() else parseLength(line).terms.map { LengthTerm(it.value * times, it.unit) }
    return joinLength(listOf(LengthTerm(cells / GRID, unit)) + moved)
}

private fun polygon(
    frame: MarkFrame,
    x: Double,
    y: Double,
    w: Double,
    h: Double,
    points: List<Point>,
    opacity: Double = 1.0
): MarkPart =
    frame.place(x, y, w, h).let { MarkPart(ShapeKind.POLYGON, cellBox(it), it, points, opacity) }

private fun bar(frame: MarkFrame, x: Double, y: Double, w: Double, h: Double): MarkPart = frame.place(x, y, w, h).let { MarkPart(ShapeKind.RECT, cellBox(it), it) }

/**
 * A round dot of [d] cell heights across with its center at [cx], [cy]; the engine draws the largest circle in its box.
 */
private fun dot(frame: MarkFrame, cx: Double, cy: Double, d: Double): MarkPart =
    frame.place(cx - d / 2, cy - d / 2, d, d).let { MarkPart(ShapeKind.ELLIPSE, cellBox(it, aspect = 1.0), it) }

/**
 * A hairline [length] cell heights long that runs across the width, starting at [x] and lying at [y] by [anchor] (see
 * [lengthAt]).
 */
private fun hairAcross(frame: MarkFrame, x: Double, y: Double, length: Double, anchor: Double): MarkPart {
    val reach = frame.place(x, y + anchor * LINE_CELLS, length, LINE_CELLS)
    val box = BoxSpec(
        "${number(reach.x / GRID)}w",
        lengthAt(frame.area.y + y, LengthUnit.H, frame.line, anchor),
        "${number(reach.w / GRID)}w",
        frame.line
    )
    return MarkPart(ShapeKind.RECT, box, reach)
}

/**
 * A hairline [length] cell heights long that runs down the height, starting at [y] and lying at [x] by [anchor] (see
 * [lengthAt]).
 */
private fun hairDown(frame: MarkFrame, x: Double, y: Double, length: Double, anchor: Double): MarkPart {
    val reach = frame.place(x + anchor * LINE_CELLS * frame.aspect, y, LINE_CELLS * frame.aspect, length)
    val box = BoxSpec(
        lengthAt(frame.area.x + x / frame.aspect, LengthUnit.W, frame.line, anchor),
        "${number(reach.y / GRID)}h",
        frame.line,
        "${number(reach.h / GRID)}h"
    )
    return MarkPart(ShapeKind.RECT, box, reach)
}

/** The word's small shapes in [frame], all of them, before any is left out. */
private fun partsOf(word: PanelShape, frame: MarkFrame): List<MarkPart> = when (word) {
    PanelShape.DOTS -> dots(frame)
    PanelShape.HATCH -> hatch(frame)
    PanelShape.PERFORATION -> perforation(frame)
    PanelShape.BARCODE -> barcode(frame)
    PanelShape.RAYS -> rays(frame)
    PanelShape.RULE -> rule(frame)
    PanelShape.CORNER_MARKS -> cornerMarks(frame)
    PanelShape.CHEVRONS -> chevrons(frame)
    PanelShape.BRUSH -> brush(frame)
    else -> error("a ${word.word} is not a texture mark")
}

/**
 * A halftone: round dots on a square grid, centered in the area, from 2 to 5 along the long side and from 1 to 3 across
 * it, that grow along the long side from a small dot to one nearly as wide as the pitch.
 */
private fun dots(f: MarkFrame): List<MarkPart> {
    val along = f.long.roundToInt().coerceIn(2, 5)
    val pitch = f.long / along
    val across = (f.short / pitch).roundToInt().coerceIn(1, 3)
    val columns = if (f.wide) along else across
    val rows = if (f.wide) across else along
    val x0 = (f.width - columns * pitch) / 2
    val y0 = (f.height - rows * pitch) / 2
    return (0 until rows).flatMap { row ->
        (0 until columns).map { column ->
            val step = if (f.wide) column else row
            dot(f, x0 + (column + 0.5) * pitch, y0 + (row + 0.5) * pitch, pitch * (0.28 + 0.56 * step / (along - 1)))
        }
    }
}

/**
 * From 4 to 10 parallelogram bars that lean right, from the left of the area to its right edge, each as high as the
 * area.
 */
private fun hatch(f: MarkFrame): List<MarkPart> {
    val count = (f.width * 1.6).roundToInt().coerceIn(4, 10)
    val lean = min(f.height * 0.5774, 0.35 * f.width)
    val pitch = (f.width - lean) / (count - 0.6)
    val barWidth = 0.4 * pitch
    val whole = barWidth + lean
    val points = listOf(point(lean / whole, 0.0), point(1.0, 0.0), point(barWidth / whole, 1.0), point(0.0, 1.0))
    return (0 until count).map { polygon(f, it * pitch, 0.0, whole, f.height, points) }
}

/**
 * From 4 to 14 small round holes in a row along the area's long side, midway across it, like the tear line of a ticket.
 */
private fun perforation(f: MarkFrame): List<MarkPart> {
    val count = (f.long / 0.55).roundToInt().coerceIn(4, 14)
    val pitch = f.long / count
    val d = min(pitch * 0.42, f.short * 0.6)
    return (0 until count).map { k ->
        val along = (k + 0.5) * pitch
        if (f.wide) dot(f, along, f.height / 2, d) else dot(f, f.width / 2, along, d)
    }
}

/**
 * Twelve bars across the long side in the widths of [barcodeBars], one unit apart, each as long as the area's short
 * side.
 */
private fun barcode(f: MarkFrame): List<MarkPart> {
    val unit = f.long / (barcodeBars.sum() + barcodeBars.size - 1)
    var at = 0.0
    return barcodeBars.map { units ->
        val part = if (f.wide) bar(f, at, 0.0, units * unit, f.height) else bar(f, 0.0, at, f.width, units * unit)
        at += (units + 1) * unit
        part
    }
}

/**
 * Where a ray that leaves the middle of the bottom edge of a [width] by [height] box at [degrees] from straight up
 * meets the box's edge.
 */
private fun rayEnd(degrees: Double, width: Double, height: Double): Pair<Double, Double> {
    val dx = sin(Math.toRadians(degrees))
    val dy = -cos(Math.toRadians(degrees))
    var reach = Double.MAX_VALUE
    if (dx > 1e-9) reach = min(reach, (width / 2) / dx) else if (dx < -1e-9) reach = min(reach, (-width / 2) / dx)
    if (dy < -1e-9) reach = min(reach, -height / dy)
    return width / 2 + dx * reach to height + dy * reach
}

/**
 * The angle, in degrees from straight up, at which the point [x], [y] of a [width] by [height] box is seen from the
 * middle of its bottom edge.
 */
private fun angleOf(x: Double, y: Double, width: Double, height: Double): Double = Math.toDegrees(
    atan2(x - width / 2, height - y)
)

/**
 * Eight narrow wedges that fan up from the middle of the bottom edge, 22.5 degrees apart, each as wide as 11 degrees;
 * each is drawn in its own box.
 */
private fun rays(f: MarkFrame): List<MarkPart> = buildList {
    (0 until 8).mapNotNullTo(this) { k ->
        val low = -RAY_STEP * 3.5 + RAY_STEP * k - RAY_WIDTH / 2
        val high = low + RAY_WIDTH
        // A top corner of the box that lies between the two edges of the wedge is a corner of the wedge too.
        val corners = listOf(0.0 to 0.0, f.width to 0.0).filter { (x, y) -> angleOf(x, y, f.width, f.height) in low..high }.sortedBy { (x, y) -> angleOf(x, y, f.width, f.height) }
        val outline = buildList buildList@{
            addAll(listOf(f.width / 2 to f.height, rayEnd(low, f.width, f.height)))
            addAll(corners)
            addAll(listOf(rayEnd(high, f.width, f.height)))
        }
        val left = outline.minOf { it.first }
        val top = outline.minOf { it.second }
        val across = outline.maxOf { it.first } - left
        val down = outline.maxOf { it.second } - top
        if (across < 1e-6 || down < 1e-6) return@mapNotNullTo null
        polygon(f, left, top, across, down, outline.map { (x, y) -> point((x - left) / across, (y - top) / down) })
    }
}

/** One hairline right across the middle of the area's long side. */
private fun rule(f: MarkFrame): List<MarkPart> =
    listOf(if (f.wide) hairAcross(f, 0.0, f.height / 2, f.width, -0.5) else hairDown(f, f.width / 2, 0.0, f.height, -0.5))

/** Eight hairline arms, two in each corner of the area, as the crop marks of a print. */
private fun cornerMarks(f: MarkFrame): List<MarkPart> {
    val arm = min(max(0.28 * f.short, 0.3), f.long / 2.5)
    return listOf(
        hairAcross(f, 0.0, 0.0, arm, 0.0), hairDown(f, 0.0, 0.0, arm, 0.0),
        hairAcross(f, f.width - arm, 0.0, arm, 0.0), hairDown(f, f.width, 0.0, arm, -1.0),
        hairAcross(f, 0.0, f.height, arm, -1.0), hairDown(f, 0.0, f.height - arm, arm, 0.0),
        hairAcross(f, f.width - arm, f.height, arm, -1.0), hairDown(f, f.width, f.height - arm, arm, -1.0)
    )
}

/**
 * The six points of a chevron that points right in its box: the ends of its upper arm, the tip, the ends of its lower
 * arm and the notch.
 */
private val chevronRight: List<Pair<Double, Double>> = listOf(
    0.0 to 0.0,
    CHEVRON_ARM to 0.0,
    1.0 to 0.5,
    CHEVRON_ARM to 1.0,
    0.0 to 1.0,
    1 - CHEVRON_ARM to 0.5
)

/**
 * Three chevrons along the area's long side, pointing right when it is wide and up when it is tall, each more solid
 * than the last.
 */
private fun chevrons(f: MarkFrame): List<MarkPart> {
    val cell = f.long / 3
    val depth = min(cell * 0.9, 0.62 * f.short)
    return (0 until 3).map { k ->
        val center = (k + 0.5) * cell
        if (f.wide) {
            polygon(
                f,
                center - depth / 2,
                0.0,
                depth,
                f.height,
                chevronRight.map { (x, y) -> point(x, y) },
                chevronOpacities[k]
            )
        } else {
            // Turned a quarter to the left, and counted from the bottom: the first chevron is the lowest and the
            // faintest, the last the highest and the most solid.
            polygon(
                f,
                0.0,
                f.height - center - depth / 2,
                f.width,
                depth,
                chevronRight.map { (x, y) -> point(y, 1 - x) },
                chevronOpacities[k]
            )
        }
    }
}

/**
 * A number from -1 to 1 that depends only on [seed] and [i]: the same ones every time, so that a brush is the same
 * wherever and whenever it is drawn.
 */
private fun wobble(seed: Int, i: Int): Double {
    var h = seed * 1_000_003 + i * 7919
    h = h xor (h ushr 13)
    h *= 1_274_126_177
    h = h xor (h ushr 16)
    return (h and 0xFFFF) / 65535.0 * 2 - 1
}

/**
 * Two or three ragged strokes, side by side and a little apart, that rise from left to right at the design's angle, as
 * a dry brush leaves them: the bundle is centered in the area and as long as the area and the angle allow, about half
 * the area's short side wide. Each stroke is one polygon in its own box, so that the studio keeps the strokes that keep
 * off the words and leaves out the others; their edges and ends differ by the area's own numbers and by nothing that
 * changes between runs.
 */
private fun brush(f: MarkFrame): List<MarkPart> {
    val angle = Math.toRadians(DIAGONAL_DEGREES.toDouble())
    val run = cos(angle)
    val rise = sin(angle)
    val bundle = f.short * BRUSH_BUNDLE
    val length = min((f.width - bundle * rise) / run, (f.height - bundle * run) / rise).coerceAtLeast(0.2)
    val thickness = bundle / (1 + (BRUSH_STROKES - 1) * BRUSH_PITCH)
    val seed = f.area.x * 131 + f.area.y * 31 + f.area.w * 7 + f.area.h
    val strokes = (0 until BRUSH_STROKES).map { k ->
        val start = length * (brushStarts[k] + 0.015 * (1 + wobble(seed, 900 + k)))
        val long = length * brushLengths[k]
        val center = (k - (BRUSH_STROKES - 1) / 2.0) * BRUSH_PITCH * thickness
        brushOutline.mapIndexed { i, (along, across) ->
            val u = (along + BRUSH_JITTER_ALONG * wobble(seed + k, 2 * i)).coerceIn(0.0, 1.0)
            val v = (across + BRUSH_JITTER_ACROSS * wobble(seed + k, 2 * i + 1)).coerceIn(-1.0, 1.0)
            val s = start + u * long
            val n = center + v * thickness / 2
            s * run + n * rise to -s * rise + n * run
        }
    }
    val all = strokes.flatten()
    val left = all.minOf { it.first }
    val top = all.minOf { it.second }
    val wide = all.maxOf { it.first } - left
    val high = all.maxOf { it.second } - top
    // The edges jitter a little past the nominal bundle: one scale for every point keeps the angle and the bundle
    // inside the area.
    val fit = min(1.0, min(f.width / wide, f.height / high))
    val dx = (f.width - wide * fit) / 2
    val dy = (f.height - high * fit) / 2
    return strokes.map { outline ->
        val points = outline.map { (x, y) -> (x - left) * fit + dx to (y - top) * fit + dy }
        val x0 = points.minOf { it.first }
        val y0 = points.minOf { it.second }
        val across = points.maxOf { it.first } - x0
        val down = points.maxOf { it.second } - y0
        polygon(f, x0, y0, across, down, points.map { (x, y) -> point((x - x0) / across, (y - y0) / down) })
    }
}

/**
 * How many small shapes the mark [panel] of a banner of [shape] is made of before the engine leaves out those that meet
 * the copy; [line] is the width of a line.
 */
internal fun bannerMarkCount(panel: Panel, shape: AspectClass, line: String): Int = bannerParts(panel, shape, line).size

private fun bannerParts(panel: Panel, shape: AspectClass, line: String): List<MarkPart> =
    partsOf(panel.shape, MarkFrame(panel.area, nominalAspect(shape), line)).filter { it.reach.onArtboard() }

/**
 * The small shapes of the mark panel [number] of a banner of [shape]: what [markShapes] starts from, with nothing kept
 * off the words, the button, the badge, the logo or the product, because a banner is not a layout the plan wrote: the
 * engine leaves out each shape that meets them when it builds the banner (LayoutEngine.kt). Slots are
 * "banner-[number]-m1" and on. At most [count] shapes are kept, thinned evenly, so that the banner stays within the
 * layout's cap of shapes.
 */
internal fun bannerMarkShapes(
    number: Int,
    panel: Panel,
    shape: AspectClass,
    line: String,
    count: Int = MAX_LAYOUT_SHAPES
): List<ShapeSpec> =
    thinned(bannerParts(panel, shape, line), count).mapIndexed { i, part ->
        ShapeSpec(
            slot = "banner-$number-m${i + 1}",
            name = "Banner panel $number mark ${i + 1}",
            shape = part.kind,
            box = part.box,
            points = part.points,
            fill = FillSpec(color = brand(panel.color)),
            aboveHero = panel.overPicture,
            opacity = round4(panel.opacity / 100.0 * part.opacity)
        )
    }

/** The fewest parts of each word that still read as its motif; a mark left with fewer after keep-out is not drawn. */
private val minimumParts: Map<PanelShape, Int> = mapOf(
    PanelShape.DOTS to 3,
    PanelShape.HATCH to 3,
    PanelShape.PERFORATION to 4,
    PanelShape.BARCODE to 8,
    PanelShape.RAYS to 4,
    PanelShape.RULE to 1,
    PanelShape.CORNER_MARKS to 4,
    PanelShape.CHEVRONS to 2,
    PanelShape.BRUSH to 2
)

/** The cells of the grid that `reach` touches by more than an edge. */
private fun MarkReach.cells(): List<Area> {
    val columns = floor(x + EDGE).toInt() until ceil(x + w - EDGE).toInt()
    val rows = floor(y + EDGE).toInt() until ceil(y + h - EDGE).toInt()
    return rows.flatMap { row -> columns.map { column -> Area(column, row, 1, 1) } }
}

/** Whether `reach` lies wholly on the artboard. */
private fun MarkReach.onArtboard(): Boolean = x >= -EDGE && y >= -EDGE && x + w <= GRID + EDGE && y + h <= GRID + EDGE

/**
 * The cells the badge covers in [shape] at every size: its box turned by its tilt and moved into the safe area as the
 * engine sets it (LayoutEngine.kt, badgeLayer), rounded out to whole cells. They are the cells the badge is drawn on,
 * which are not only the cells of its own area: a tilt widens the box and the safe area pushes it in.
 */
internal fun badgeCells(badge: Badge, shape: AspectClass): Area {
    val round = badge.shape == BadgeStyle.CIRCLE || badge.shape == BadgeStyle.BURST
    val spec = box(badge.area, if (round) 1.0 else null)
    val degrees = badge.tilt.toDouble()
    var x0 = GRID
    var x1 = 0
    var y0 = GRID
    var y1 = 0
    for (format in sizesOf(shape)) {
        val frame = frameOf(layoutFormatOf(format))
        val raw = frame.box(spec)
        val turnedRaw = turned(raw, degrees)
        val inside = moveInside(turnedRaw, frame.safe)
        val placed = Box(raw.x + inside.x - turnedRaw.x, raw.y + inside.y - turnedRaw.y, raw.width, raw.height)
        // A circle shows only its inscribed circle; the other shapes fill their box, so the turned box is what they
        // cover.
        val covered = if (badge.shape == BadgeStyle.CIRCLE) placed else turned(placed, degrees)
        x0 = min(x0, floor(covered.x / frame.width * GRID + EDGE).toInt())
        x1 = max(x1, ceil((covered.x + covered.width) / frame.width * GRID - EDGE).toInt())
        y0 = min(y0, floor(covered.y / frame.height * GRID + EDGE).toInt())
        y1 = max(y1, ceil((covered.y + covered.height) / frame.height * GRID - EDGE).toInt())
    }
    return Area(
        x0.coerceIn(0, GRID - 1),
        y0.coerceIn(0, GRID - 1),
        (x1 - x0).coerceIn(1, GRID),
        (y1 - y0).coerceIn(1, GRID)
    )
}

/**
 * The areas that no mark may touch in [layout] of the family [type]: the words, the legal line, the button's own area,
 * the badge's cells (where the engine draws it, see [badgeCells]) and the logo's corner.
 */
private fun keepOut(layout: ShapeLayout, type: PlanType, shape: AspectClass): List<Area> =
    listOfNotNull(
        layout.text.area,
        layout.legal.area,
        layout.button.area,
        layout.badge?.let { badgeCells(it, shape) },
        logoCells(type, shape, layout.logo)
    )

/**
 * Whether the cell lies wholly under an opaque rect or rounded panel among [earlier] that is drawn over the picture, so
 * that a mark drawn on top of it lies on that panel and not on the photograph. The four corner cells of a rounded panel
 * do not count, because its corners are cut away.
 */
private fun covered(cell: Area, earlier: List<Panel>): Boolean = earlier.any { panel ->
    val plain = panel.shape == PanelShape.RECT || panel.shape == PanelShape.ROUNDED
    val area = panel.area
    val inside = cell.x >= area.x && cell.y >= area.y && cell.x + 1 <= area.x + area.w && cell.y + 1 <= area.y + area.h
    val corner = panel.shape == PanelShape.ROUNDED && (cell.x == area.x || cell.x == area.x + area.w - 1) && (cell.y == area.y || cell.y == area.y + area.h - 1)
    plain && panel.overPicture && panel.opacity == MAX_OPACITY && inside && !corner
}

/**
 * Whether the mark of the panel at [index] of [layout] may draw [part]: its reach lies wholly on the artboard and
 * shares no cell with an area of [keepOut], and, when the mark is drawn over the picture, no cell of the picture's area
 * that is not under an opaque panel drawn over the picture before it.
 */
private fun keeps(part: MarkPart, index: Int, layout: ShapeLayout, keepOut: List<Area>): Boolean {
    if (!part.reach.onArtboard()) return false
    val cells = part.reach.cells()
    if (cells.any { cell -> keepOut.any { it.shares(cell) } }) return false
    val picture = layout.picture?.area
    if (picture == null || !layout.panels[index].overPicture) return true
    val earlier = layout.panels.take(index)
    return cells.none { cell -> picture.shares(cell) && !covered(cell, earlier) }
}

/** The shapes the plain panels of [panels] compile to: three for arcs, one for every other word that is not a mark. */
private fun plainShapes(panels: List<Panel>): Int = panels.filter { !it.shape.isMark }.sumOf { if (it.shape == PanelShape.ARCS) 3 else 1 }

/**
 * How many small shapes each mark may keep when [counts] are what each wants and [budget] shapes remain: no mark gets
 * more than it wants, every mark that wants more than the others gets the same share of the budget (the highest level
 * the budget pays for), and the few shapes that level leaves go one each to the earliest marks that want more. The sum
 * is [budget], or everything the marks want when that is less.
 */
internal fun shareOut(counts: List<Int>, budget: Int): List<Int> {
    var level = 0
    while (level < (counts.maxOrNull() ?: 0) && counts.sumOf { min(it, level + 1) } <= budget) level++
    val given = counts.map { min(it, level) }.toMutableList()
    var left = budget - given.sum()
    for (i in counts.indices) {
        if (left > 0 && counts[i] > given[i]) {
            given[i]++
            left--
        }
    }
    return given
}

/**
 * [parts] thinned to [count] of them, evenly along the list, so that both ends stay; the whole list when [count] is at
 * least its size.
 */
private fun <T> thinned(parts: List<T>, count: Int): List<T> = when {
    count >= parts.size -> parts
    count <= 0 -> emptyList()
    count == 1 -> listOf(parts[(parts.size - 1) / 2])
    else -> (0 until count).map { parts[((it * (parts.size - 1).toDouble()) / (count - 1)).roundToInt()] }
}

/**
 * The small shapes of the mark panel [number] in the artboard shape [shape]: [panel]'s area filled with the pattern its
 * word names, in [panel]'s color and opacity, with the ones that would touch the words, the button, the badge, the
 * logo's corner or the product left out. [line] is the width of a line in the plan's type set; a rule and the arms of
 * cornerMarks are that thick. Every mark of [layout] is worked out together, so that the layout stays at
 * [MAX_LAYOUT_SHAPES] shapes: a mark that would take more than its share is thinned evenly. A [panel] that is not at
 * place [number] of [layout] is taken as the last of the panels before it. The same arguments give the same shapes.
 */
internal fun markShapes(
    number: Int,
    panel: Panel,
    shape: AspectClass,
    layout: ShapeLayout,
    type: PlanType,
    line: String
): List<ShapeSpec> {
    val atPlace = layout.panels.getOrNull(number - 1) == panel
    val placed = if (atPlace) layout else layout.copy(panels = layout.panels.take(number - 1) + panel)
    val own = if (atPlace) number - 1 else placed.panels.lastIndex
    val aspect = nominalAspect(shape)
    val out = keepOut(placed, type, shape)
    val marks = placed.panels.withIndex().filter { it.value.shape.isMark }
    val kept = marks.map { (i, p) ->
        val all = partsOf(p.shape, MarkFrame(p.area, aspect, line))
        val left = all.filter { keeps(it, i, placed, out) }
        if (left.size < min(minimumParts.getValue(p.shape), all.size)) emptyList() else left
    }
    val shares = shareOut(kept.map { it.size }, MAX_LAYOUT_SHAPES - plainShapes(placed.panels))
    val mine = marks.indexOfFirst { it.index == own }
    return thinned(kept[mine], shares[mine]).mapIndexed { i, part ->
        ShapeSpec(
            slot = markSlot(number, i + 1),
            name = "Panel $number mark ${i + 1}",
            shape = part.kind,
            box = part.box,
            points = part.points,
            fill = FillSpec(color = brand(panel.color)),
            aboveHero = panel.overPicture,
            opacity = round4(panel.opacity / 100.0 * part.opacity)
        )
    }
}
