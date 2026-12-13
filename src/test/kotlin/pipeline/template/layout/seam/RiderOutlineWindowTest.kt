package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.layout.CLEARANCE
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * An outline never leaves the picture window's rectangle (flush with a straight seam, clipped at the window's edge on the others), and a
 * box on the photograph's side shortens its reach into the photograph.
 */
class RiderOutlineWindowTest {
    private val frame = allFrames.first { it.first.id == "social-square" }.second
    private val hero = windows.first { it.first == "photo right" }.second
    private val outline = riderOf(1, RiderShape.OUTLINE, RiderPlace.ACROSS, thickness = "0.012u", length = 0.6)

    private fun points(layer: Layer.Shape): List<Vec> = layer.points.map { Vec(layer.x + it.x * layer.width, layer.y + it.y * layer.height) }

    private fun heights(seam: SeamKind, keepOff: List<Box>): Pair<List<Double>, Double>? {
        val spec = seamOf(seam, lean = 24.0, depth = 0.12, riders = listOf(outline))
        val line = seamLines(spec, hero, frame).first()
        val layer = riderOutline(outline, line, frame, keepOff).firstOrNull() ?: return null

        return points(layer).map { (it - line.edge.start) dot line.edge.normal } to (layer.stroke?.width ?: outlineStroke(frame))
    }

    @Test
    fun `an outline lies inside the window with its whole stroke, on a straight, a diagonal and an arc seam`() {
        for (seam in SeamKind.entries) {
            val (heights, stroke) = assertNotNull(heights(seam, emptyList()), "$seam draws an outline")

            assertTrue(heights.all { it >= (if (seam == SeamKind.STRAIGHT) stroke / 2 else 0.0) - 1e-6 }, "$seam: it stays inside the window: ${heights.min()}")
        }

        val line = seamLines(seamOf(SeamKind.STRAIGHT, riders = listOf(outline)), hero, frame).first()
        val control = line.offsetCurve(0.0, 1.0, 5, -0.12 * line.edge.depth).map { (it - line.edge.start) dot line.edge.normal }

        assertTrue(control.all { it < 0.0 }, "positive control: a reach into the ground, as it was, lies outside the window")
    }

    @Test
    fun `a box on the photograph's side shortens the reach into the photograph, and the outline is still drawn`() {
        val line = seamLines(seamOf(SeamKind.STRAIGHT, riders = listOf(outline)), hero, frame).first()
        val gap = 0.95 * OUTLINE_PHOTO_REACH * line.edge.depth
        val center = line.point(0.5) + line.edge.normal * (gap + 0.05 * frame.u)
        val box = Box(center.x - 0.05 * frame.u, center.y - 0.05 * frame.u, 0.1 * frame.u, 0.1 * frame.u)
        val (without, _) = assertNotNull(heights(SeamKind.STRAIGHT, emptyList()))
        val (with, stroke) = assertNotNull(heights(SeamKind.STRAIGHT, listOf(box)), "the outline is shortened, not left out")

        assertTrue(without.max() > with.max() + 1.0, "positive control: without the box it reaches further: ${without.max()} against ${with.max()}")
        assertTrue(with.max() + stroke / 2 + CLEARANCE * frame.u <= gap + 1e-6, "it stops clear of the box: ${with.max()} against the gap $gap")
    }

    @Test
    fun `on a diagonal and an arc seam the outline is one hairline that follows the seam, and on a straight one a closed frame`() {
        for (seam in listOf(SeamKind.DIAGONAL, SeamKind.ARC)) {
            val spec = seamOf(seam, lean = 24.0, depth = 0.12, riders = listOf(outline))
            val line = seamLines(spec, hero, frame).first()
            val layer = riderOutline(outline, line, frame, emptyList()).single()
            val stroke = outlineStroke(frame)

            assertNull(layer.stroke, "$seam: a filled hairline, no frame")
            assertNotNull(layer.fill)
            assertTrue(minOf(layer.width, layer.height) <= 0.3 * frame.u + stroke, "$seam: it is a line, not a box: ${layer.width} by ${layer.height}")
        }

        val straight = riderOutline(outline, seamLines(seamOf(SeamKind.STRAIGHT, riders = listOf(outline)), hero, frame).first(), frame, emptyList()).single()

        assertNotNull(straight.stroke, "positive control: the straight seam keeps its closed frame")
    }
}
