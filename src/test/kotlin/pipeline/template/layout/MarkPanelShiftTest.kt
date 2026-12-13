package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.render.Box
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MarkPanelShiftTest {
    private val part = Box(x = 10.0, y = 100.0, width = 20.0, height = 10.0)

    @Test
    fun `a panel that lies against a box moves away from it by the least that clears it`() {
        val above = Box(x = 0.0, y = 80.0, width = 100.0, height = 20.5)
        val move = assertNotNull(smallestMove(listOf(part), listOf(above), limit = 2.0) { _, dy -> dy >= 0.5 })

        assertEquals(0.0, move.first)
        assertTrue(move.second in 0.5..0.6, "the move is the shortest that clears: ${move.second}")
    }

    @Test
    fun `a panel moves along the axis that clears it with the shorter move, and down before up when both are as long`() {
        val beside = Box(x = 0.0, y = 90.0, width = 10.5, height = 40.0)
        val sideways = assertNotNull(smallestMove(listOf(part), listOf(beside), limit = 2.0) { dx, _ -> dx >= 0.5 })
        val either = assertNotNull(smallestMove(listOf(part), listOf(beside), limit = 2.0) { dx, dy -> dx >= 1.0 || dy >= 1.0 })

        assertEquals(0.0, sideways.second)
        assertTrue(sideways.first in 0.5..0.6, "${sideways.first}")
        assertEquals(0.0, either.first)
        assertTrue(either.second in 1.0..1.1, "${either.second}")
    }

    @Test
    fun `a panel caught between two boxes with no room has no move, and one that needs more than the limit has none`() {
        val above = Box(x = 0.0, y = 80.0, width = 100.0, height = 20.5)
        val below = Box(x = 0.0, y = 109.5, width = 100.0, height = 20.0)
        val caught = smallestMove(listOf(part), listOf(above, below), limit = 2.0) { dx, dy ->
            val moved = Box(part.x + dx, part.y + dy, part.width, part.height)

            listOf(above, below).none { moved.overlaps(it) }
        }
        val far = smallestMove(listOf(part), listOf(above), limit = 2.0) { _, dy -> dy >= 2.5 }

        assertNull(caught)
        assertNull(far)
    }
}
