package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A corner stroke that has no place at any reach from the floor up, at its own corner, at a free one or sliding along its corner's edges, is drawn smaller than the floor
 * where the room between the words, the logo and the product holds one (never under the least the laws test), and says so; with nothing in the way, or with every corner taken, nothing
 * changes. The room is that of a square whose words stand down the left, with its logo at the top left, its legal line at the foot and its product on the right.
 */
class CornerSmallerTest {
    private val square = allFrames.first { it.first.id == "social-square" }.second
    private val u = square.u

    private fun swath() = riderOf(1, RiderShape.SWATH, RiderPlace.CORNER, length = 1.0).copy(at = 0.0)

    private fun reach(part: CornerPart): Double = max(part.box.width, part.box.height)

    private val logo = Box(0.05 * u, 0.05 * u, 0.27 * u, 0.11 * u)
    private val legal = Box(0.05 * u, 0.90 * u, 0.25 * u, 0.04 * u)
    private val words = Box(0.05 * u, 0.30 * u, 0.50 * u, 0.55 * u)
    private val product = Box(0.60 * u, 0.05 * u, 0.35 * u, 0.90 * u)
    private val crowded = listOf(logo, legal, words)
    private val floor = 0.22 * u

    private fun fitted(
        avoided: List<Box>,
        smaller: Boolean = true,
        entered: MutableList<String>? = null
    ): List<CornerPart> = fittedParts(swath(), square, AspectClass.SQUARE, avoided, product, listOf("logo", "legal", "words").take(avoided.size), smaller = smaller, slidAlong = entered)

    @Test
    fun `a square whose corners are all taken but for a small room draws a smaller stroke there, that meets nothing, and says so`() {
        val entered = mutableListOf<String>()
        val without = fitted(crowded, smaller = false)
        val with = fitted(crowded, entered = entered)

        assertTrue(with.size > without.size, "positive control: without the step the square has fewer strokes (${without.size}), with it ${with.size}")
        val added = with.filter { part -> without.none { reach(it) == reach(part) && it.box == part.box } }
        assertTrue(added.isNotEmpty() && added.all { reach(it) < floor && reach(it) >= 0.1 * u - 1e-6 }, "the added strokes are under the floor and not under the least: ${added.map { reach(it) / u }}")
        assertTrue(with.all { part -> crowded.none { part.meets(it, 0.0) } }, "no stroke meets the words, the logo or the legal line")
        assertTrue(with.none { it.meets(product, 0.06 * u) }, "no stroke meets the product's box or its band")
        assertTrue(entered.any { it.endsWith(SMALLER_WORDS) }, "it says it is smaller: $entered")
        assertTrue(slideSentence(AspectClass.SQUARE, entered)!!.contains("smaller than it asks for"), slideSentence(AspectClass.SQUARE, entered))
    }

    @Test
    fun `a square whose corners are all taken stays without a mark, and one with a free corner gets its stroke at the full size as before`() {
        val everything = Box(0.0, 0.0, square.width, square.height)

        assertEquals(emptyList(), fitted(listOf(everything)), "nothing is drawn where nothing can be, whatever the step")

        val entered = mutableListOf<String>()
        val free = fitted(emptyList(), entered = entered)

        val without = fitted(emptyList(), smaller = false)

        assertEquals(2, free.size)
        assertTrue(entered.none { it.endsWith(SMALLER_WORDS) }, "a free square says nothing of a smaller stroke: $entered")
        assertEquals(without.map { it.box }, free.map { it.box }, "its strokes are the ones it drew without the step, box by box")
    }

    @Test
    fun `the note of a stroke at the floor or above is told as before, and the smaller stroke is told on its own edge alone`() {
        assertEquals(
            "The square draws the swath along the top edge: the corner it asks for would meet the words, the button, the logo, the badge or the product.",
            slideSentence(AspectClass.SQUARE, listOf("top edge"))
        )
        assertEquals(
            "The square draws the swath along the top edge and, smaller than it asks for, along the right edge: the corner it asks for would meet the words, the button, the logo, the badge or the product.",
            slideSentence(AspectClass.SQUARE, listOf("top edge", "right edge$SMALLER_WORDS"))
        )
        assertEquals(
            "The square draws the swath, smaller than it asks for, along the top edge and the right edge: the corner it asks for would meet the words, the button, the logo, the badge or the product.",
            slideSentence(AspectClass.SQUARE, listOf("top edge$SMALLER_WORDS", "right edge$SMALLER_WORDS"))
        )
    }
}
