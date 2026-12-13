package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMark
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import kotlin.math.roundToInt

/**
 * The panels of the story of [tall], whose photograph takes [rows] rows there and [photo] rows in the story, whose words,
 * legal line and button (the ones it has, in this order) are [storyParts]:
 * - a panel that holds the words of the tall layout (a scrim, a card; not a texture mark, which keeps off the words by
 *   itself) follows the words, the legal line and the button with the insets it had around them there, so that the words
 *   keep their ground; its top may then lie above the artboard, where the half of a fade that fades out of sight lies;
 * - any other panel follows the rows (the photograph's rows scale to the story's, the rest to the legal line), and is left
 *   out when its place would cover the words, the legal line or the button of the story that it did not cover in the tall
 *   layout.
 */
internal fun storyPanelsOf(tall: ShapeLayout, rows: Int, photo: Int, storyParts: List<Area>): List<Panel> {
    val tallParts = listOfNotNull(tall.text.area, tall.legal.area, tall.button.area)
    val tallBounds = boundsOf(tallParts)
    val storyBounds = boundsOf(storyParts)

    return tall.panels.mapNotNull { panel ->
        if (!panel.shape.isMark && panel.area.holds(tall.text.area))
            return@mapNotNull panel.copy(area = panel.area.following(tallBounds, storyBounds))

        val moved = panel.copy(area = panel.area.followingRows(rows, photo))
        val covers = tallParts.zip(storyParts).any { (before, after) -> moved.area.overlaps(after) && !panel.area.overlaps(before) }

        moved.takeUnless { covers }
    }
}

private fun boundsOf(areas: List<Area>): Area {
    val x = areas.minOf { it.x }
    val y = areas.minOf { it.y }

    return Area(x, y, areas.maxOf { it.x + it.w } - x, areas.maxOf { it.y + it.h } - y)
}

/** This area moved and resized as [to] is of [from]: the same distance from each edge of it. */
private fun Area.following(from: Area, to: Area): Area =
    Area(to.x - (from.x - x), to.y - (from.y - y), w + to.w - from.w, h + to.h - from.h)

private fun Area.followingRows(rows: Int, photo: Int): Area {
    val top = storyRowOf(y, rows, photo)
    val bottom = maxOf(storyRowOf(y + h, rows, photo), top + 1)

    return copy(y = top, h = bottom - top)
}

/** The row line [line] of the tall layout lies at in the story: the photograph's rows scale to [photo], the rest to the legal line. */
private fun storyRowOf(line: Int, rows: Int, photo: Int): Int {
    if (line <= rows)
        return (line * photo / rows.coerceAtLeast(1).toDouble()).roundToInt()

    val below = (STORY_LEGAL_ROW + 1 - photo) / (GRID - rows).coerceAtLeast(1).toDouble()

    return (photo + (line - rows) * below).roundToInt()
}

private fun Area.holds(other: Area): Boolean = x <= other.x && y <= other.y && x + w >= other.x + other.w && y + h >= other.y + other.h

private fun Area.overlaps(other: Area): Boolean = x < other.x + other.w && other.x < x + w && y < other.y + other.h && other.y < y + h
