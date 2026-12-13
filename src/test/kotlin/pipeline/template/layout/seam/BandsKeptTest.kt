package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.layout.CLEARANCE
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import java.awt.geom.Area
import java.awt.geom.Path2D
import java.awt.geom.Rectangle2D
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A band that would lie over the built badge or logo ([bandsKeptOff]) is drawn one step thinner, then shorter along the seam (away
 * from the box), then left out. The control: without the clearance the band's drawn layer meets the box.
 */
class BandsKeptTest {
    private val frame = allFrames.first { it.first.id == "social-square" }.second
    private val hero = windows.first { it.first == "photo right" }.second
    private val seam = seamOf(SeamKind.DIAGONAL, lean = 24.0, depth = 0.12, riders = listOf(riderOf(1, RiderShape.BAND, RiderPlace.PHOTO, thickness = "0.24u")))
    private val line = seamLines(seam, hero, frame).first()
    private val band = seam.riders.single()
    private val room = CLEARANCE * frame.u

    private fun meets(layer: Layer.Shape, box: Box): Boolean {
        val path = Path2D.Double()
        val points = layer.points.orEmpty().map { (layer.x + it.x * layer.width) to (layer.y + it.y * layer.height) }
        path.moveTo(points.first().first, points.first().second)

        for ((x, y) in points.drop(1))
            path.lineTo(x, y)

        path.closePath()

        val shared = Area(path)
        shared.intersect(Area(Rectangle2D.Double(box.x, box.y, box.width, box.height)))

        return !shared.isEmpty
    }

    /** A square box of half-width [half] whose center lies [height] into the photograph from the seam at [t] along it. */
    private fun boxAt(t: Double, height: Double, half: Double): Box {
        val center = line.point(t) + line.edge.normal * height

        return Box(center.x - half, center.y - half, 2 * half, 2 * half)
    }

    private fun drawnMeets(rider: RiderSpec, box: Box): Boolean {
        val grown = Box(box.x - room, box.y - room, box.width + 2 * room, box.height + 2 * room)

        return riderBand(rider, line, frame).any { meets(it, grown) }
    }

    @Test
    fun `a band that meets the box is first drawn thinner, at its full length`() {
        val box = boxAt(0.5, 0.11 * frame.u, 0.04 * frame.u)

        assertTrue(drawnMeets(band, box), "control: without the clearance the band meets the box")

        val kept = bandsKeptOff(listOf(band), line, frame, listOf(box), ::meets)
        val drawn = kept.riders.single()

        assertEquals(emptyList(), kept.leftOut)
        assertTrue(frame.length(drawn.thickness) < frame.length(band.thickness), "thinner: ${drawn.thickness} against ${band.thickness}")
        assertEquals(band.length, drawn.length, 1e-9, "at its full length")
        assertEquals(band.at, drawn.at, 1e-9)
        assertTrue(!drawnMeets(drawn, box), "the thinner band is clear of the box")
    }

    @Test
    fun `a band that stays over the box when thin is then shortened away from it`() {
        val box = boxAt(0.6, 0.0, 0.02 * frame.u)

        assertTrue(drawnMeets(band, box), "control: without the clearance the band meets the box")

        val kept = bandsKeptOff(listOf(band), line, frame, listOf(box), ::meets)
        val drawn = kept.riders.single()

        assertEquals(emptyList(), kept.leftOut)
        assertEquals(frame.length(band.thickness) * 0.25, frame.length(drawn.thickness), 1e-3, "as thin as it goes")
        assertTrue(drawn.length < band.length, "shorter: ${drawn.length}")
        assertTrue(drawn.at < band.at, "its span lies on the side of the seam away from the box: ${drawn.at}")
        assertTrue(!drawnMeets(drawn, box), "the shortened band is clear of the box")
    }

    @Test
    fun `a band that no step clears is left out, and the others are passed on`() {
        val box = boxAt(0.5, 0.0, 0.6 * line.edge.length)
        val dots = riderOf(2, RiderShape.DOTS, RiderPlace.PHOTO)

        assertTrue(drawnMeets(band, box), "control: without the clearance the band meets the box")

        val kept = bandsKeptOff(listOf(band, dots), line, frame, listOf(box), ::meets)

        assertEquals(listOf(band), kept.leftOut)
        assertEquals(listOf(dots), kept.riders)
        assertEquals(listOf(band, dots), bandsKeptOff(listOf(band, dots), line, frame, emptyList(), ::meets).riders, "no box, no change")
    }
}
