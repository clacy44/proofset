package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The two strokes of one swath keep off each other as they are drawn: the first moves to a free corner or slides, and the second, which slides, keeps off where the first stands and not
 * off the corner the first asked for.
 */
class CornerStrokesApartTest {
    private val square = allFrames.first { it.first.id == "social-square" }.second
    private val u = square.u

    private fun swath() = riderOf(1, RiderShape.SWATH, RiderPlace.CORNER, length = 1.0).copy(at = 0.0)

    @Test
    fun `a stroke that slides keeps off the stroke the other one moved to or slid to, wherever the first came to stand`() {
        var crossed = 0
        var overlapping = 0

        for (blockerTop in 60..92 step 4)
            for (logoWidth in listOf(40, 50, 60)) {
                // The logo takes the top left, a strip takes the foot: the first stroke moves to the free top right, the second slides up the right edge.
                val logo = Box(0.0, 0.0, logoWidth / 100.0 * u, 0.4 * u)
                val blocker = Box(0.0, blockerTop / 100.0 * u, u, (1.0 - blockerTop / 100.0) * u)
                val moves = mutableListOf<String>()
                val entered = mutableListOf<String>()
                val parts = fittedParts(swath(), square, AspectClass.SQUARE, listOf(logo, blocker), null, listOf("logo", "words"), moves, slidAlong = entered)

                if (moves.isNotEmpty() && entered.isNotEmpty()) {
                    crossed++

                    if (parts.size == 2 && parts[0].meets(parts[1].box, 0.0))
                        overlapping++
                }
            }

        assertTrue(crossed > 0, "positive control: some square has one stroke moved and the other slid ($crossed)")
        assertTrue(overlapping == 0, "the two strokes of a swath meet in $overlapping of $crossed squares")
    }
}
