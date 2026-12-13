package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.render.Box
import kotlin.math.abs

/** The farthest a panel of marks is moved to clear the words, in clearances ([CLEARANCE] of the artboard's shorter side). */
internal const val MARK_MOVE_LIMIT = 2.0

/** How many equal steps one clearance is cut into when a move is looked for between the smallest and the largest. */
private const val MOVE_STEPS = 16

/** A move that lands exactly on the edge of a box is made this much longer, so that rounding cannot leave a hair of overlap. */
private const val MOVE_PAD = 1e-6

/**
 * The shortest move along one axis, at most [limit] long, that brings a panel of marks clear: the horizontal and vertical
 * moves are looked at from the shortest to the longest (the vertical one first when two are as long), and the first for
 * which [clear] holds is given as the pair of the move in x and the move in y. The lengths looked at are the steps of
 * [limit] cut into [MOVE_STEPS] parts of a clearance each, and the moves that set a box of [parts] exactly against the edge
 * of a box of [words]. Null when no such move clears the panel: the panel is caught between its neighbors.
 */
internal fun smallestMove(
    parts: List<Box>,
    words: List<Box>,
    limit: Double,
    clear: (dx: Double, dy: Double) -> Boolean
): Pair<Double, Double>? {
    val steps = (MARK_MOVE_LIMIT * MOVE_STEPS).toInt()
    val lengths = buildSet {
        for (k in 1..steps)
            add(limit * k / steps)

        for (part in parts) {
            for (word in words) {
                add(word.y + word.height - part.y + MOVE_PAD)
                add(part.y + part.height - word.y + MOVE_PAD)
                add(word.x + word.width - part.x + MOVE_PAD)
                add(part.x + part.width - word.x + MOVE_PAD)
            }
        }
    }.filter { it > 0.0 && it <= limit + MOVE_PAD }.sorted()

    for (length in lengths) {
        val moves = listOf(0.0 to length, 0.0 to -length, length to 0.0, -length to 0.0)

        moves.firstOrNull { (dx, dy) -> abs(dx) + abs(dy) > 0.0 && clear(dx, dy) }?.let { return it }
    }

    return null
}
