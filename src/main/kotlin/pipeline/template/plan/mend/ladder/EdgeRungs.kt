package io.github.clacy44.creative.pipeline.template.plan.mend.ladder

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.word

/** The most columns the picture's window is moved on one side to bring a logo plate wholly on it or wholly off it. */
private const val MAX_EDGE_COLUMNS = 4

/** The fewest columns a window keeps when it is narrowed. */
private const val MIN_WINDOW_COLUMNS = 3

/**
 * The steps after the logo's corners, for a plate that lies across an edge of the picture's window wherever the logo goes
 * ([LadderFault.EDGE]): the window moved on its left or right side by one column, then two, up to [MAX_EDGE_COLUMNS],
 * widened (the plate then lies wholly on the picture) or narrowed (wholly off it), the nearer change first. The ladder keeps
 * the first that clears the finding with no new kind of fault, so a window that would cut a product, meet the words or leave
 * the plan's rules is never kept.
 */
internal fun edgeWindowRungs(shape: AspectClass, layout: ShapeLayout): List<Rung> {
    val window = layout.picture?.area ?: return emptyList()

    return (1..MAX_EDGE_COLUMNS).flatMap { columns ->
        val widenLeft = window.copy(x = window.x - columns, w = window.w + columns)
        val widenRight = window.copy(w = window.w + columns)
        val narrowLeft = window.copy(x = window.x + columns, w = window.w - columns)
        val narrowRight = window.copy(w = window.w - columns)

        listOf(
            edgeRung(shape, layout, widenLeft, "widened by $columns on the left, so that the logo plate lies wholly on the picture"),
            edgeRung(shape, layout, widenRight, "widened by $columns on the right, so that the logo plate lies wholly on the picture"),
            edgeRung(shape, layout, narrowLeft, "narrowed by $columns on the left, so that the logo plate lies wholly off the picture"),
            edgeRung(shape, layout, narrowRight, "narrowed by $columns on the right, so that the logo plate lies wholly off the picture")
        )
    }.filterNotNull()
}

private fun edgeRung(shape: AspectClass, layout: ShapeLayout, area: Area, told: String): Rung? {
    val picture = layout.picture ?: return null

    if (area.x < 0 || area.w < MIN_WINDOW_COLUMNS || area.x + area.w > GRID)
        return null

    return Rung(MendKind.WINDOW_SIZE, layout.copy(picture = picture.copy(area = area)), "${shape.word}: the picture's window was $told.")
}
