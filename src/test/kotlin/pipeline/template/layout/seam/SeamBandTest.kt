package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_COVER_OPACITY
import io.github.clacy44.creative.pipeline.template.seam.BAND_ON_PHOTO
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The band of the seam on the photograph's side: how deep it reaches, and which riders are drawn. */
class SeamBandTest {
    private val square = allFrames.first { it.first.id == "social-square" }.second
    private val skyscraper = allFrames.first { it.first.id == "skyscraper" }.second
    private val right = windows.first { it.first == "photo right" }.second
    private val top = windows.first { it.first == "photo top" }.second

    @Test
    fun `the photo-side band is at most SEAM_BAND_MAX of the window's depth at every size, and a rider that reaches too far is thinned and shortened before it is left out`() {
        val riders = listOf(
            riderOf(1, RiderShape.BAND, RiderPlace.PHOTO),
            riderOf(2, RiderShape.GHOST, RiderPlace.PHOTO),
            riderOf(3, RiderShape.OUTLINE, RiderPlace.ACROSS)
        )
        var checked = 0
        var someLeftOut = 0
        var noneLeftOut = 0
        var someThinned = 0

        for ((format, frame) in allFrames)
            for ((name, hero) in windows) {
                val seams = listOf(seamOf(SeamKind.DIAGONAL, lean = 24.0, riders = riders), seamOf(SeamKind.ARC, depth = 0.12, riders = riders))

                for (seam in seams) {
                    val line = seamLines(seam, hero, frame).first()
                    val kept = drawnRiders(seam, line, frame)
                    val where = "${format.id} $name ${seam.shape}"

                    assertTrue(bandDepth(line, kept, 0.0, 1.0, frame) <= SEAM_BAND_MAX * line.edge.depth + 1e-9, where)
                    assertEquals(riders.map { it.slot }.filter { it in kept.map { rider -> rider.slot } }, kept.map { it.slot }, "$where: the riders kept are in plan order")

                    for (rider in kept) {
                        val written = riders.single { it.slot == rider.slot }

                        assertTrue(frame.length(rider.thickness) <= frame.length(written.thickness) + 1e-9, "$where: $rider is no thicker than written")
                        assertTrue(spanLength(rider, line) <= spanLength(written, line) + 1e-9, "$where: $rider spans no more than written")
                        assertTrue(rider == written || rider.kind != RiderShape.OUTLINE, "$where: an outline is drawn as written or not at all")
                    }

                    assertTrue(bandDepth(line, emptyList(), 0.0, 1.0, frame) <= SEAM_BAND_MAX * line.edge.depth, "$where: the wedge alone fits")

                    if (kept.size < riders.size)
                        someLeftOut++
                    else
                        noneLeftOut++

                    if (kept.any { it !in riders })
                        someThinned++

                    checked++
                }
            }

        assertTrue(checked > 150, "checked $checked")
        assertTrue(someLeftOut > 0 && noneLeftOut > 0, "positive control: some cells leave riders out and some keep all: $someLeftOut, $noneLeftOut")
        assertTrue(someThinned > 0, "positive control: some cells draw a band thinner or shorter before it goes: $someThinned")
    }

    @Test
    fun `the band reaches the wedge's height plus a rider's reach only over the rider's span`() {
        val outline = riderOf(1, RiderShape.OUTLINE, RiderPlace.ACROSS, at = 0.75, length = 0.5)
        val seam = seamOf(SeamKind.DIAGONAL, lean = 24.0, riders = listOf(outline))
        val line = seamLines(seam, right, square).first()
        val reach = riderReach(outline, line, square)

        assertEquals(reach + line.height(0.5), bandDepth(line, listOf(outline), 0.0, 1.0, square), 1e-9)
        assertEquals(line.height(0.0), bandDepth(line, listOf(outline), 0.0, 0.1, square), 1e-9)
        assertEquals(line.height(0.5) + reach, bandDepth(line, listOf(outline), 0.4, 0.6, square), 1e-9)
    }

    @Test
    fun `a band adds the part of its thickness on the photograph to the band at every opacity, faint or solid`() {
        val band = riderOf(1, RiderShape.BAND, RiderPlace.PHOTO)
        val seam = seamOf(SeamKind.DIAGONAL, lean = 24.0, riders = listOf(band))
        val line = seamLines(seam, right, square).first()
        val limit = MIN_COVER_OPACITY / 100.0
        val faint = band.copy(opacity = limit - 0.01)
        val solid = band.copy(opacity = limit)
        val thickness = BAND_ON_PHOTO * 0.035 * square.u

        assertEquals(thickness, riderReach(faint, line, square), 1e-9)
        assertEquals(thickness, riderReach(solid, line, square), 1e-9)
        assertEquals(line.reach + thickness, bandDepth(line, listOf(faint), 0.0, 1.0, square), 1e-9)
        assertEquals(line.reach + thickness, bandDepth(line, listOf(solid), 0.0, 1.0, square), 1e-9)
        assertEquals(0.0, riderReach(band.copy(side = RiderPlace.GROUND), line, square), 1e-9, "the ground side adds nothing")
    }

    @Test
    fun `a rider that spans less than RIDER_MIN_SPAN_PX of the seam is not drawn and one that spans more is`() {
        val short = riderOf(1, RiderShape.BAND, RiderPlace.PHOTO, length = 0.2)
        val seam = seamOf(SeamKind.DIAGONAL, lean = 24.0, riders = listOf(short))
        val edge = seamLines(seam, top, skyscraper).first()
        assertEquals(120.0, edge.edge.length, 1e-9, "the skyscraper's top window has an inner edge as long as its width")
        assertTrue(spanLength(short, edge) < RIDER_MIN_SPAN_PX)
        assertEquals(emptyList(), drawnRiders(seam, edge, skyscraper), "24 px of seam")

        val enough = riderOf(1, RiderShape.BAND, RiderPlace.PHOTO, length = (RIDER_MIN_SPAN_PX + 1.2) / 120.0)
        assertEquals(listOf(enough), drawnRiders(seam.copy(riders = listOf(enough)), edge, skyscraper))
        val under = riderOf(1, RiderShape.BAND, RiderPlace.PHOTO, length = (RIDER_MIN_SPAN_PX - 1.2) / 120.0)
        assertEquals(emptyList(), drawnRiders(seam.copy(riders = listOf(under)), edge, skyscraper))
        assertEquals(emptyList(), seamLayers(seam, top, skyscraper).filter { it.id.startsWith("rider-") }, "no rider layer is drawn")
        val onLongEdge = seamLayers(seam, right, skyscraper).map { it.id }.filter { it.startsWith("rider-") }
        assertEquals(listOf("rider-1-band"), onLongEdge, "on 600 px of seam")
    }
}
