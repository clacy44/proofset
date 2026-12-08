package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.coversCell
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.isLine
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMark
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.nominalAspect

/**
 * The window of a circle picture in cells, as a fraction of cells: the largest square of the shape's usual artboard,
 * centered in the picture's area.
 */
private class Window(
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double
) {
    /** How much of the cell at [column], [row] lies in the window, in cells. */
    fun overlap(column: Int, row: Int): Double =
        (minOf(x + w, column + 1.0) - maxOf(x, column.toDouble())).coerceAtLeast(0.0) * (minOf(y + h, row + 1.0) - maxOf(y, row.toDouble())).coerceAtLeast(0.0)
}

private fun squareWindow(shape: AspectClass, area: Area): Window {
    // A cell is as wide as the artboard's width over twelve and as high as its height over twelve, so a square of side
    // s cell-heights is s / aspect cells wide.
    val aspect = nominalAspect(shape)
    val side = minOf(area.w * aspect, area.h.toDouble())
    return Window(area.x + (area.w - side / aspect) / 2, area.y + (area.h - side) / 2, side / aspect, side)
}

internal fun pictureProblems(where: String, shape: AspectClass, layout: ShapeLayout): List<String> = buildList {
    val picture = layout.picture ?: return@buildList
    val cells = (0 until GRID).flatMap { y -> (0 until GRID).map { x -> Area(x, y, 1, 1) } }.filter { picture.area.shares(it) }
    if (cells.isEmpty()) return@buildList
    // A line (a ring) shows the picture through it, a texture mark keeps off the product and is drawn only on what
    // already covers it (PlanMarks.kt), so it adds no cover, and a fade covers only where it is solid enough:
    // Panel.coversCell.
    val covering = layout.panels.filter { it.overPicture && it.opacity >= MIN_COVER_OPACITY && !it.shape.isLine && !it.shape.isMark }
    val percent = if (picture.mask == PictureMask.CIRCLE || picture.mask == PictureMask.CIRCLE_OUTLINED) {
        // A circle window is drawn smaller than its area: what counts is the share of the window under the panels, not
        // of the area.
        val window = squareWindow(shape, picture.area)
        val inWindow = (0 until GRID)
            .flatMap { y -> (0 until GRID).map { x -> Triple(x, y, window.overlap(x, y)) } }
            .filter { it.third > 0.0 }
        if (inWindow.isEmpty()) return@buildList
        val under = inWindow.filter { (x, y, _) -> covering.any { it.coversCell(Area(x, y, 1, 1)) } }.sumOf { it.third }
        (under * 100 / inWindow.sumOf { it.third } + 1e-9).toInt()
    } else {
        cells.count { cell -> covering.any { it.coversCell(cell) } } * 100 / cells.size
    }
    if (percent <= MAX_PICTURE_COVER) return@buildList
    val seeThrough = covering.any { it.opacity != MAX_OPACITY && it.area.shares(picture.area) }
    if (seeThrough) add("$where picture: panels over it at opacity $MIN_COVER_OPACITY or more cover $percent percent of it; keep that to $MAX_PICTURE_COVER or less")
    else add("$where picture: opaque panels over it cover $percent percent of it; keep that to $MAX_PICTURE_COVER or less")
}
