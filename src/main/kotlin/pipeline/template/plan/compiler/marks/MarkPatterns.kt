package io.github.clacy44.creative.pipeline.template.plan.compiler.marks

import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.LengthUnit
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.point
import io.github.clacy44.creative.pipeline.template.plan.compiler.number
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** The widths, in units, of the twelve bars of a barcode; every gap between two bars is one unit. */
internal val barcodeBars: List<Int> = listOf(2, 1, 3, 1, 1, 2, 1, 3, 2, 1, 1, 2)

/** The angle between the centers of two neighboring rays, in degrees, and how wide one ray is. */
private const val RAY_STEP = 22.5
private const val RAY_WIDTH = 11.0

/** The share of its own depth that the arm of a chevron is thick. */
private const val CHEVRON_ARM = 0.55

/** How solid each of the three chevrons is, as a share of the panel's opacity: the first is the faintest. */
private val chevronOpacities = listOf(0.4, 0.7, 1.0)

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

/**
 * A halftone: round dots on a square grid, centered in the area, from 2 to 5 along the long side and from 1 to 3 across
 * it, that grow along the long side from a small dot to one nearly as wide as the pitch.
 */
internal fun dots(frame: MarkFrame): List<MarkPart> {
    val along = frame.long.roundToInt().coerceIn(2, 5)
    val pitch = frame.long / along
    val across = (frame.short / pitch).roundToInt().coerceIn(1, 3)
    val columns = if (frame.wide) along else across
    val rows = if (frame.wide) across else along
    val x0 = (frame.width - columns * pitch) / 2
    val y0 = (frame.height - rows * pitch) / 2
    return (0 until rows).flatMap { row ->
        (0 until columns).map { column ->
            val step = if (frame.wide) column else row
            dot(frame, x0 + (column + 0.5) * pitch, y0 + (row + 0.5) * pitch, pitch * (0.28 + 0.56 * step / (along - 1)))
        }
    }
}

/**
 * From 4 to 10 parallelogram bars that lean right, from the left of the area to its right edge, each as high as the
 * area.
 */
internal fun hatch(frame: MarkFrame): List<MarkPart> {
    val count = (frame.width * 1.6).roundToInt().coerceIn(4, 10)
    val lean = min(frame.height * 0.5774, 0.35 * frame.width)
    val pitch = (frame.width - lean) / (count - 0.6)
    val barWidth = 0.4 * pitch
    val whole = barWidth + lean
    val points = listOf(point(lean / whole, 0.0), point(1.0, 0.0), point(barWidth / whole, 1.0), point(0.0, 1.0))
    return (0 until count).map { polygon(frame, it * pitch, 0.0, whole, frame.height, points) }
}

/**
 * From 4 to 14 small round holes in a row along the area's long side, midway across it, like the tear line of a ticket.
 */
internal fun perforation(frame: MarkFrame): List<MarkPart> {
    val count = (frame.long / 0.55).roundToInt().coerceIn(4, 14)
    val pitch = frame.long / count
    val d = min(pitch * 0.42, frame.short * 0.6)
    return (0 until count).map { k ->
        val along = (k + 0.5) * pitch
        if (frame.wide) dot(frame, along, frame.height / 2, d) else dot(frame, frame.width / 2, along, d)
    }
}

/**
 * Twelve bars across the long side in the widths of [barcodeBars], one unit apart, each as long as the area's short
 * side.
 */
internal fun barcode(frame: MarkFrame): List<MarkPart> {
    val unit = frame.long / (barcodeBars.sum() + barcodeBars.size - 1)
    var at = 0.0
    return barcodeBars.map { units ->
        val part = if (frame.wide) bar(frame, at, 0.0, units * unit, frame.height) else bar(frame, 0.0, at, frame.width, units * unit)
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
internal fun rays(frame: MarkFrame): List<MarkPart> = buildList {
    (0 until 8).mapNotNullTo(this) { k ->
        val low = -RAY_STEP * 3.5 + RAY_STEP * k - RAY_WIDTH / 2
        val high = low + RAY_WIDTH
        // A top corner of the box that lies between the two edges of the wedge is a corner of the wedge too.
        val corners = listOf(0.0 to 0.0, frame.width to 0.0).filter { (x, y) -> angleOf(x, y, frame.width, frame.height) in low..high }.sortedBy { (x, y) -> angleOf(x, y, frame.width, frame.height) }
        val outline = buildList buildList@{
            addAll(listOf(frame.width / 2 to frame.height, rayEnd(low, frame.width, frame.height)))
            addAll(corners)
            addAll(listOf(rayEnd(high, frame.width, frame.height)))
        }
        val left = outline.minOf { it.first }
        val top = outline.minOf { it.second }
        val across = outline.maxOf { it.first } - left
        val down = outline.maxOf { it.second } - top
        if (across < 1e-6 || down < 1e-6) return@mapNotNullTo null
        polygon(frame, left, top, across, down, outline.map { (x, y) -> point((x - left) / across, (y - top) / down) })
    }
}

/** One hairline right across the middle of the area's long side. */
internal fun rule(frame: MarkFrame): List<MarkPart> =
    listOf(if (frame.wide) hairAcross(frame, 0.0, frame.height / 2, frame.width, -0.5) else hairDown(frame, frame.width / 2, 0.0, frame.height, -0.5))

/** Eight hairline arms, two in each corner of the area, as the crop marks of a print. */
internal fun cornerMarks(frame: MarkFrame): List<MarkPart> {
    val arm = min(max(0.28 * frame.short, 0.3), frame.long / 2.5)
    return listOf(
        hairAcross(frame, 0.0, 0.0, arm, 0.0), hairDown(frame, 0.0, 0.0, arm, 0.0),
        hairAcross(frame, frame.width - arm, 0.0, arm, 0.0), hairDown(frame, frame.width, 0.0, arm, -1.0),
        hairAcross(frame, 0.0, frame.height, arm, -1.0), hairDown(frame, 0.0, frame.height - arm, arm, 0.0),
        hairAcross(frame, frame.width - arm, frame.height, arm, -1.0), hairDown(frame, frame.width, frame.height - arm, arm, -1.0)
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
internal fun chevrons(frame: MarkFrame): List<MarkPart> {
    val cell = frame.long / 3
    val depth = min(cell * 0.9, 0.62 * frame.short)
    return (0 until 3).map { k ->
        val center = (k + 0.5) * cell
        if (frame.wide) {
            polygon(
                frame,
                center - depth / 2,
                0.0,
                depth,
                frame.height,
                chevronRight.map { (x, y) -> point(x, y) },
                chevronOpacities[k]
            )
        } else {
            // Turned a quarter to the left, and counted from the bottom: the first chevron is the lowest and the
            // faintest, the last the highest and the most solid.
            polygon(
                frame,
                0.0,
                frame.height - center - depth / 2,
                frame.width,
                depth,
                chevronRight.map { (x, y) -> point(y, 1 - x) },
                chevronOpacities[k]
            )
        }
    }
}
