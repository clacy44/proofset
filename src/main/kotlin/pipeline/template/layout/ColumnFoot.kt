package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.StackSpec
import kotlin.math.max
import kotlin.math.min

/** The artboard's height is cut into this many grid rows; a stack that begins within one row above a column's end is below it. */
private const val GRID_ROWS = 12

/**
 * The box of the column of [stack] in a directed template: where the column holds the headline, it reaches down to the stack
 * under it in the same columns (the legal line, or a button of its own), so that the words use the height between their own
 * rows and that stack instead of leaving it as ground. The column ends at the top of the first item the lower stack draws, less
 * that item's own gap, or [CLEARANCE] when the gap is none; the lower stack keeps its row and its place. [box] comes back as it
 * was when the template is not directed, [stack] holds no headline, no stack lies below it in its columns, or the lower stack
 * draws nothing.
 */
internal fun LayoutBuilder.columnFoot(stack: StackSpec, box: Box, layout: ClassLayout): Box {
    val (next, nextBox) = footStack(stack, box, layout) ?: return box
    val placed = (fitColumn(next, nextBox, layout) as? StackFit.Fitted)?.items?.firstOrNull() ?: return box
    val gap = next.items.firstOrNull { it.slot == placed.slot }?.let { frame.length(it.gapBefore) } ?: 0.0
    val air = if (gap > 0.0) gap else CLEARANCE * frame.u
    val foot = nextBox.y + placed.y - air

    return box.copy(height = max(box.height, foot - box.y))
}

/**
 * The stack under [stack] in the same columns of a directed template, with its box: the column's foot, where the button of its own and
 * the legal line stand; null when [stack] holds no headline, the template is not directed or no stack lies below it.
 */
internal fun LayoutBuilder.footStack(stack: StackSpec, box: Box, layout: ClassLayout): Pair<StackSpec, Box>? {
    if (!template.directed || stack.items.none { it.slot == "headline" })
        return null

    val row = frame.height / GRID_ROWS
    val below = layout.stacks.filter { it !== stack }.mapNotNull { other ->
        val base = intersect(frame.box(other.box), frame.safe)?.let { awayFromSeam(it) } ?: return@mapNotNull null
        // Read as stackLayers places it: in a build beside the logo only the headline's column stands beside it, and a lower column keeps the room it had.
        val lower = belowLogo(base, other) ?: return@mapNotNull null
        val shared = min(box.x + box.width, lower.x + lower.width) - max(box.x, lower.x)
        val isBelow = shared > box.width / 2 && lower.y >= box.y + box.height - row

        if (isBelow) other to lower else null
    }

    return below.minByOrNull { it.second.y }
}
