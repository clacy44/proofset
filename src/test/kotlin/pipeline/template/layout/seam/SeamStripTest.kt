package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.BAND_ON_PHOTO
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A band that stops short of the seam's end ends on the seam's angle, as a parallelogram does, and a ghost counts as lying over the product. */
class SeamStripTest {
    private val frame = allFrames.first { it.first.id == "social-square" }.second
    private val hero = windows.first { it.first == "photo right" }.second

    @Test
    fun `a short band ends in a slant of the seam's angle and a whole one in a square cut`() {
        val seam = seamOf(SeamKind.DIAGONAL, lean = 24.0)
        val line = seamLines(seam, hero, frame).first()
        val short = riderOf(1, RiderShape.BAND, RiderPlace.PHOTO, thickness = "0.12u", at = 0.4, length = 0.5)
        val whole = riderOf(2, RiderShape.BAND, RiderPlace.PHOTO, thickness = "0.12u")
        val thickness = frame.length(short.thickness)

        val slanted = riderBand(short, line, frame).single().points.orEmpty()
        val square = riderBand(whole, line, frame).single().points.orEmpty()

        assertTrue(slanted.isNotEmpty() && square.isNotEmpty())
        // Along the edge, the two ends of a short band differ by the thickness times the tangent of the angle; a whole band's do not.
        val first = strip(line, spanOf(short), 0.0, thickness, 0.0)
        val sheared = strip(line, spanOf(short), 0.0, thickness, 1.0)
        val lean = (sheared.last() - first.last()) dot line.edge.direction

        assertEquals(thickness, abs(lean), 1e-6, "a shear of 1 leans the end by the thickness along the edge")
        assertEquals(strip(line, spanOf(whole), 0.0, thickness, 1.0), strip(line, spanOf(whole), 0.0, thickness, 0.0), "the ends of the seam stay square")
    }

    @Test
    fun `a band and a ghost count their whole reach into the photograph at every opacity, a faint one too`() {
        val seam = seamOf(SeamKind.DIAGONAL, lean = 24.0)
        val line = seamLines(seam, hero, frame).first()
        val ghost = riderOf(1, RiderShape.GHOST, RiderPlace.PHOTO, thickness = "0.1u").copy(opacity = 0.6)
        val band = riderOf(2, RiderShape.BAND, RiderPlace.PHOTO, thickness = "0.1u").copy(opacity = 0.6)
        val faint = ghost.copy(opacity = RIDER_OBSTACLE_OPACITY / 2)

        assertTrue(riderReach(ghost, line, frame) > 0.0, "a ghost at 60 percent reaches into the photograph")
        assertEquals(BAND_ON_PHOTO * frame.length(band.thickness), riderReach(band, line, frame), 1e-9, "a band at 60 percent reaches its share on the photograph")
        assertEquals(riderReach(ghost, line, frame), riderReach(faint, line, frame), "a faint ghost reaches as far: the cap counts every opacity")
    }
}
