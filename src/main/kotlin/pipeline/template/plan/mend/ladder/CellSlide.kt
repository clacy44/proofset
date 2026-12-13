package io.github.clacy44.creative.pipeline.template.plan.mend.ladder

import io.github.clacy44.creative.pipeline.template.plan.mend.MAX_MEND_CELLS
import io.github.clacy44.creative.pipeline.template.plan.mend.inPanelRange
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.rules.shares

/** A panel's area moved [cells] cells toward a side: the area it then has and the word that says where it went. */
internal class CellMove(
    val area: Area,
    val cells: Int,
    val direction: String
)

/** The four directions a panel is slid in, as a step in cells across and down, with the word that names each. */
private enum class Slide(val across: Int, val down: Int, val word: String) {
    LEFT(-1, 0, "left"),
    RIGHT(1, 0, "right"),
    UP(0, -1, "up"),
    DOWN(0, 1, "down");

    /** How far a move this way leads [area] away from [awayFrom]; 0 when there is nothing to lead away from. */
    fun lead(area: Area, awayFrom: Area?): Double {
        if (awayFrom == null)
            return 0.0

        return (area.centerAcross() - awayFrom.centerAcross()) * across + (area.centerDown() - awayFrom.centerDown()) * down
    }
}

/**
 * The places [area] may be slid to: one cell and then two ([MAX_MEND_CELLS]) toward each of the four sides, the area's
 * size unchanged, in the order the ladder tries them: fewer cells first, and among the same number of cells the
 * direction that leads away from [awayFrom] first. A place is left out when it is not an area the bounds rule accepts,
 * or when it shares a cell with any of [keepOff] (the word areas, when the panel is not on them to begin with).
 */
internal fun cellMoves(area: Area, keepOff: List<Area>, awayFrom: Area?): List<CellMove> {
    val moves = (1..MAX_MEND_CELLS).flatMap { cells ->
        Slide.entries
            .sortedByDescending { it.lead(area, awayFrom) }
            .map { CellMove(area.copy(x = area.x + it.across * cells, y = area.y + it.down * cells), cells, it.word) }
    }

    return moves.filter { inPanelRange(it.area) && keepOff.none { words -> it.area.shares(words) } }
}

private fun Area.centerAcross(): Double = x + w / 2.0

private fun Area.centerDown(): Double = y + h / 2.0
