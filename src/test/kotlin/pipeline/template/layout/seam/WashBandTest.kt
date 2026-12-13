package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.layout.Frame
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The bands of a wash: how many each class has, where they lie, and that they are the same every time. */
class WashBandTest {
    private val frames = listOf(
        Frame(1080.0, 1080.0, Box(0.0, 0.0, 1080.0, 1080.0)),
        Frame(1080.0, 1920.0, Box(0.0, 0.0, 1080.0, 1920.0)),
        Frame(1200.0, 628.0, Box(0.0, 0.0, 1200.0, 628.0))
    )

    /** The area of [band], by the shoelace sum over its points, which are shares of its box. */
    private fun areaOf(band: WashBand): Double {
        val p = band.points
        val twice = p.indices.sumOf { i -> p[i].x * p[(i + 1) % p.size].y - p[(i + 1) % p.size].x * p[i].y }

        return kotlin.math.abs(twice) / 2 * band.box.width * band.box.height
    }

    @Test
    fun `the roomy classes have two bands, the wide banner one, and the strip and the skyscraper none`() {
        val order = listOf(
            AspectClass.TALL,
            AspectClass.PORTRAIT,
            AspectClass.SQUARE,
            AspectClass.LANDSCAPE,
            AspectClass.WIDE,
            AspectClass.SKYSCRAPER,
            AspectClass.STRIP
        )

        assertEquals(listOf(2, 2, 2, 2, 1, 0, 0), order.map(::washBandCount))
    }

    @Test
    fun `a band runs across the whole frame on the diagonal, inside the artboard, narrower the second, and is the same every time`() {
        for (frame in frames)
            for (backslash in listOf(true, false)) {
                val bands = washBands(2, backslash, frame)

                assertEquals(2, bands.size)
                assertEquals(bands.map { it.points }, washBands(2, backslash, frame).map { it.points })

                for (band in bands) {
                    assertTrue(band.box.x >= -1e-6 && band.box.y >= -1e-6, "${band.box}")
                    assertTrue(band.box.x + band.box.width <= frame.width + 1e-6, "${band.box}")
                    assertTrue(band.box.y + band.box.height <= frame.height + 1e-6, "${band.box}")
                    assertTrue(band.points.size in 3..32, "${band.points.size} points")
                }

                val (first, second) = bands

                assertTrue(areaOf(first) > areaOf(second), "the second band is the narrower: ${areaOf(first)} and ${areaOf(second)}")
                assertEquals(1, washBands(1, backslash, frame).size)
            }
    }
}
