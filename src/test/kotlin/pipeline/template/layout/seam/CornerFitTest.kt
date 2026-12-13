package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The builder sizes a corner mark at each size: from the class's full reach down in steps of a tenth to its floor, then to the least the laws tested. */
class CornerFitTest {
    private val square = allFrames.first { it.first.id == "social-square" }.second
    private val skyscraper = allFrames.first { it.first.id == "skyscraper" }.second

    private fun swath(length: Double = 1.0) = riderOf(1, RiderShape.SWATH, RiderPlace.CORNER, length = length).copy(at = 0.0)

    private fun reach(part: CornerPart): Double = max(part.box.width, part.box.height)

    @Test
    fun `the reaches run from the full reach by tenths to the floor, then to the least, by class`() {
        val roomy = cornerReaches(AspectClass.SQUARE, 1.0, square)
        val upright = cornerReaches(AspectClass.SKYSCRAPER, 1.0, skyscraper)

        assertEquals(0.45 * square.u, roomy.first(), 1e-6)
        assertTrue(roomy.any { kotlin.math.abs(it - 0.22 * square.u) < 1e-6 }, "the floor of the roomy classes is a step: $roomy")
        assertTrue(roomy.none { kotlin.math.abs(it - 0.225 * square.u) < 1e-6 }, "and no step lies within half a step above it: $roomy")
        assertEquals(CORNER_MINIMUM * square.u, roomy.last(), 1e-6)
        assertEquals(roomy.sortedDescending(), roomy, "largest first")
        assertEquals(0.55 * skyscraper.u, upright.first(), 1e-6)
        assertTrue(upright.any { kotlin.math.abs(it - 0.28 * skyscraper.u) < 1e-6 }, "the floor of the upright classes is a step: $upright")
        assertEquals(0.22 * square.u, cornerReaches(AspectClass.SQUARE, 0.1, square).first(), 1e-6, "a short length starts at the floor")
        assertEquals(false, cornerFitted(AspectClass.WIDE) || cornerFitted(AspectClass.STRIP), "the banners keep their marks")
    }

    @Test
    fun `a stroke is drawn at the largest reach that keeps off a box, and is as thick as 45 percent of it`() {
        val free = fittedParts(swath(), square, AspectClass.SQUARE, emptyList(), null)
        val box = Box(0.0, 0.0, 0.30 * square.u, 0.30 * square.u)
        val crowded = fittedParts(swath(), square, AspectClass.SQUARE, listOf(box), null)

        assertEquals(2, free.size, "a swath draws two strokes where nothing is in the way")
        assertTrue(free.all { reach(it) >= 0.9 * 0.45 * square.u }, "positive control: free strokes reach the full 0.45u: ${free.map { reach(it) }}")
        assertTrue(crowded.isNotEmpty() && crowded.none { it.meets(box, 0.0) }, "no stroke meets the box")
        assertTrue(crowded.sumOf { reach(it) } < free.sumOf { reach(it) }, "the stroke at the crowded corner is smaller")
        assertTrue(crowded.all { reach(it) >= 0.9 * CORNER_MINIMUM * square.u }, "never under the least")
    }

    @Test
    fun `a stroke that no reach clears is left out, and the product's band is kept off`() {
        val everything = Box(0.0, 0.0, square.width, square.height)

        assertEquals(emptyList(), fittedParts(swath(), square, AspectClass.SQUARE, listOf(everything), null))

        val product = Box(0.4 * square.width, 0.3 * square.height, 0.2 * square.width, 0.4 * square.height)
        val parts = fittedParts(swath(), square, AspectClass.SQUARE, emptyList(), product)

        assertTrue(parts.isNotEmpty() && parts.none { it.meets(product, 0.06 * square.u) }, "the outline keeps the product's band of the short side")
    }
}
