package io.github.clacy44.creative.studio.picture.cutout

import kotlin.test.Test
import kotlin.test.assertEquals

private const val REACH = 6
private const val GROUND = 0x808080
private const val LIMIT = 12
private const val WIDTH = 40
private const val EDGE = 20
private const val NEAR_AWAY = 16
private const val OUTSIDE_AWAY = 12
private const val FAR_AWAY = 40
private const val TOLERANCE = 0.0001

private fun gray(away: Int): Int {
    val level = 0x80 + away

    return (level shl 16) or (level shl 8) or level
}

/**
 * One row of [WIDTH] pixels with its outline at [EDGE]: the pixels from there on are shown and the ones before it are not. The
 * pixel at the edge is [step] levels further from the ground than the pixel just outside it, which is [OUTSIDE_AWAY] levels
 * from it. The pixel [REACH] in and the pixel [REACH] out are set by the arguments. Every other pixel on the line is set so
 * that a reach other than [REACH] would count the edge when [spare] is true, and would not when it is false.
 */
private fun line(
    edge: Int = EDGE,
    step: Int = 4,
    innerShown: Boolean = true,
    innerAway: Int = NEAR_AWAY,
    outerShown: Boolean = false,
    outerAway: Int = OUTSIDE_AWAY,
    spare: Boolean = true
): Pair<IntArray, FloatArray> {
    val rgb = IntArray(WIDTH) { gray(if (it >= edge) NEAR_AWAY else OUTSIDE_AWAY) }
    val alpha = FloatArray(WIDTH) { if (it >= edge) 1f else 0f }

    fun put(x: Int, shown: Boolean, away: Int) {
        if (x < 0 || x >= WIDTH)
            return

        rgb[x] = gray(away)
        alpha[x] = if (shown) 1f else 0f
    }

    put(edge, true, OUTSIDE_AWAY + step)

    if (!spare) {
        for (r in 1..10) {
            if (r == REACH)
                continue

            put(edge + r, true, FAR_AWAY)

            if (r > 1)
                put(edge - r, false, 0)
        }
    }

    put(edge + REACH, innerShown, innerAway)

    if (outerShown) {
        put(edge - REACH, true, outerAway)
        put(edge - 2 * REACH, false, 0)
    } else
        put(edge - REACH, false, outerAway)

    return rgb to alpha
}

private fun shareOf(vararg rows: Pair<IntArray, FloatArray>): Double {
    val rgb = rows.flatMap { it.first.toList() }.toIntArray()
    val alpha = rows.flatMap { it.second.toList() }.toFloatArray()

    return smoothOutlineShare(rgb, alpha, WIDTH, rows.size, GROUND, LIMIT)
}

class HandBuiltSmoothOutlineTest {
    @Test
    fun `an outline pixel that meets all four conditions is the whole share, and no other reach counts it`() {
        assertEquals(1.0, shareOf(line()))
        assertEquals(1.0, shareOf(line(spare = false)))
    }

    @Test
    fun `two of three outline pixels meeting all four conditions make a share of two thirds`() {
        val share = shareOf(line(spare = false), line(spare = false), line(spare = false, innerAway = FAR_AWAY))

        assertEquals(2.0 / 3.0, share, TOLERANCE)
    }

    @Test
    fun `a step in color to the pixel outside above the step limit keeps the pixel from counting`() {
        assertEquals(0.0, shareOf(line(step = STEP_LIMIT + 1)))
    }

    @Test
    fun `a step in color to the pixel outside of exactly the step limit still counts`() {
        assertEquals(1.0, shareOf(line(step = STEP_LIMIT)))
    }

    @Test
    fun `a pixel inside that is further from the ground than the limit and one step keeps the pixel from counting`() {
        assertEquals(0.0, shareOf(line(innerAway = LIMIT + STEP_LIMIT + 1)))
    }

    @Test
    fun `a pixel inside that is exactly the limit and one step from the ground still counts`() {
        assertEquals(1.0, shareOf(line(innerAway = LIMIT + STEP_LIMIT)))
    }

    @Test
    fun `a pixel inside that is not shown keeps the pixel from counting`() {
        assertEquals(0.0, shareOf(line(innerShown = false)))
    }

    @Test
    fun `a pixel out that is shown keeps the pixel from counting`() {
        assertEquals(0.0, shareOf(line(outerShown = true)))
    }

    @Test
    fun `a pixel out that is no further from the ground than the limit less the slack keeps the pixel from counting`() {
        assertEquals(0.0, shareOf(line(outerAway = LIMIT - 4)))
    }

    @Test
    fun `a pixel out that is one level further from the ground than the limit less the slack still counts`() {
        assertEquals(1.0, shareOf(line(outerAway = LIMIT - 4 + 1)))
    }

    @Test
    fun `a pixel out that lies beyond the picture keeps the pixel from counting`() {
        assertEquals(0.0, shareOf(line(edge = 3)))
    }
}
