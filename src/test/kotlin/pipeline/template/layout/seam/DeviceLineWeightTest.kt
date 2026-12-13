package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.layout.Frame
import kotlin.test.Test
import kotlin.test.assertEquals

/** A drawn line is at least 3 px: the outline's stroke and [deviceLine] are 1 percent of the short side, and an echo's line keeps its own share of 1.2 percent with the same least width. */
class DeviceLineWeightTest {
    private fun frameOf(width: Double, height: Double) = Frame(width, height, Box(0.0, 0.0, width, height))

    @Test
    fun `an outline is three pixels at the billboard and a hundredth of the short side at the square`() {
        assertEquals(3.0, outlineStroke(frameOf(970.0, 250.0)), 1e-9)
        assertEquals(10.8, outlineStroke(frameOf(1080.0, 1080.0)), 1e-9)
    }

    @Test
    fun `an echo line is three pixels at the smallest banner and keeps its share of the short side where that is wider`() {
        assertEquals(3.0, echoWidth(frameOf(320.0, 100.0)), 1e-9)
        assertEquals(0.012 * 1080.0, echoWidth(frameOf(1080.0, 1080.0)), 1e-9)
    }

    @Test
    fun `the echo reaches its farthest offset and one line width`() {
        val frame = frameOf(970.0, 250.0)

        assertEquals(0.26 * 250.0 + 3.0, echoReach(frame), 1e-9)
    }

    @Test
    fun `the device line is the outline's stroke at every size`() {
        for ((width, height) in listOf(970.0 to 250.0, 1080.0 to 1080.0, 320.0 to 100.0, 160.0 to 600.0))
            assertEquals(outlineStroke(frameOf(width, height)), deviceLine(frameOf(width, height)), 1e-9)
    }
}
