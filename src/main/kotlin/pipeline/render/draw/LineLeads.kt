package io.github.clacy44.creative.pipeline.render.draw

import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.render.TextMetrics
import io.github.clacy44.creative.pipeline.render.text.LaidOutText
import io.github.clacy44.creative.pipeline.render.text.WordRun
import java.awt.font.TextLayout
import java.awt.geom.AffineTransform
import java.awt.geom.PathIterator
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** em: how far the ink of a line keeps from the ink of the line above it (the air a plate keeps from the line next to it, [PLATE_CLEAR_EM]). */
internal const val LINE_INK_CLEAR_EM = 0.08

/** px: how finely the outline of a line is flattened to read its ink: well under a pixel. */
private const val OUTLINE_FLATNESS_PX = 0.1

/**
 * The room each line of [laid] needs before it, over the pitch of its lines ([lineHeight] times the size), to keep [LINE_INK_CLEAR_EM] of the size between its ink and the ink of
 * the line above: 0 for the first line and for every line whose ink is clear. The ink is read from the outlines, at each pixel column the two lines share, with the lines
 * standing as [align] sets them. A text that has no word in a face of its own ([LaidOutText.accentFace]) is not read: its lines are kept apart by the pitch alone. Where a pair of
 * lines has its whole ink boxes clear of each other the outlines are not flattened.
 */
internal fun lineLeads(laid: LaidOutText, lineHeight: Double, align: HAlign): List<Double> {
    val none = List(laid.lines.size) { 0.0 }

    if (!laid.accentFace || laid.lines.size < 2)
        return none

    val pitch = laid.size * lineHeight
    val need = LINE_INK_CLEAR_EM * laid.size

    return laid.lines.indices.map { i ->
        if (i == 0)
            return@map 0.0

        val upper = laid.lines[i - 1]
        val lower = laid.lines[i]

        if (upper.width <= 0.0 || lower.width <= 0.0)
            return@map 0.0

        val boxGap = pitch + lower.layout.bounds.minY - upper.layout.bounds.maxY

        if (boxGap >= need)
            return@map 0.0

        val gap = inkGap(upper.layout, lower.layout, upper.width, lower.width, pitch, align) ?: return@map 0.0

        max(0.0, need - gap)
    }
}

/**
 * The height [laid] takes: its lines at their pitch and the room [lineLeads] gives them, so that the one height is what the fit, the stack and the drawing all use. [leads] is
 * [lineLeads] of the same text when the caller has it already.
 */
internal fun textHeightOf(laid: LaidOutText, lineHeight: Double, align: HAlign, leads: List<Double> = lineLeads(laid, lineHeight, align)): Double =
    laid.lines.size * laid.size * lineHeight + leads.sum()

/** The one verdict of whether the words of a text fit: they do not overflow their box (too many lines, a word too wide, or taller than the box with the room their lines need). */
fun wordsFit(text: TextMetrics): Boolean = !text.overflow

/** Whether [run], a word in a face of its own, falls on the last line of [laid]. */
internal fun accentFaceOnLastLine(laid: LaidOutText, run: WordRun?): Boolean {
    val last = laid.lines.lastOrNull() ?: return false

    return run != null && run.font != null && run.start < last.start + last.length && run.end > last.start
}

/** The least px between the lowest ink of the [upper] line and the highest ink of the [lower] one over the pixel columns they share, at the pitch [pitch]; null when they share none. */
private fun inkGap(upper: TextLayout, lower: TextLayout, upperWidth: Double, lowerWidth: Double, pitch: Double, align: HAlign): Double? {
    val upperLeft = 0.0

    val lowerLeft = when (align) {
        HAlign.LEFT -> 0.0
        HAlign.CENTER -> (upperWidth - lowerWidth) / 2
        HAlign.RIGHT -> upperWidth - lowerWidth
    }

    val from = floor(min(upperLeft + upper.bounds.minX, lowerLeft + lower.bounds.minX)).toInt()
    val to = ceil(max(upperLeft + upper.bounds.maxX, lowerLeft + lower.bounds.maxX)).toInt()
    val bottoms = DoubleArray(to - from + 1) { Double.NaN }
    val tops = DoubleArray(to - from + 1) { Double.NaN }
    columnEdges(upper, upperLeft, from, bottoms, lowest = true)
    columnEdges(lower, lowerLeft, from, tops, lowest = false)

    var least: Double? = null

    for (column in bottoms.indices) {
        if (bottoms[column].isNaN() || tops[column].isNaN())
            continue

        val gap = pitch + tops[column] - bottoms[column]
        least = if (least == null) gap else min(least, gap)
    }

    return least
}

/**
 * The lowest ([lowest]) or highest ink of [layout], set [left] px from the origin, over the pixel columns [from] to [to], as a distance from the baseline; null where the line has no ink in them.
 */
internal fun inkEdgeOver(layout: TextLayout, left: Double, from: Double, to: Double, lowest: Boolean): Double? {
    val start = floor(from).toInt()
    val edges = DoubleArray(ceil(to).toInt() - start + 1) { Double.NaN }
    columnEdges(layout, left, start, edges, lowest)
    val found = edges.filter { !it.isNaN() }

    return if (lowest) found.maxOrNull() else found.minOrNull()
}

/** Into [edges], from the pixel column [from], the lowest ([lowest]) or highest ink of the outline of [layout] set [left] px from the origin, per column, as a distance from the baseline. */
private fun columnEdges(layout: TextLayout, left: Double, from: Int, edges: DoubleArray, lowest: Boolean) {
    val path = layout.getOutline(AffineTransform.getTranslateInstance(left, 0.0)).getPathIterator(null, OUTLINE_FLATNESS_PX)
    val point = DoubleArray(6)
    var startX = 0.0
    var startY = 0.0
    var x = 0.0
    var y = 0.0

    fun note(column: Int, at: Double) {
        val index = column - from

        if (index < 0 || index >= edges.size)
            return

        val kept = edges[index]
        edges[index] = if (kept.isNaN()) at else if (lowest) max(kept, at) else min(kept, at)
    }

    fun run(x0: Double, y0: Double, x1: Double, y1: Double) {
        val lo = min(x0, x1)
        val hi = max(x0, x1)

        for (column in floor(lo).toInt()..floor(hi).toInt()) {
            val at = min(max(column + 0.5, lo), hi)

            if (hi == lo) {
                note(column, y0)
                note(column, y1)
            } else
                note(column, y0 + (y1 - y0) * (at - x0) / (x1 - x0))
        }
    }

    while (!path.isDone) {
        when (path.currentSegment(point)) {
            PathIterator.SEG_MOVETO -> {
                startX = point[0]
                startY = point[1]
                x = startX
                y = startY
            }

            PathIterator.SEG_LINETO -> {
                run(x, y, point[0], point[1])
                x = point[0]
                y = point[1]
            }

            PathIterator.SEG_CLOSE -> {
                run(x, y, startX, startY)
                x = startX
                y = startY
            }
        }

        path.next()
    }
}
