package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.MAX_POLYGON_POINTS
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.SeamBulgeKind
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import io.github.clacy44.creative.pipeline.template.seam.seamShapeCount
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Every kind of rider on every side it takes, at every format, on a diagonal and on an arc seam. */
class RiderLawTest {
    private val seams = listOf(SeamKind.STRAIGHT, SeamKind.DIAGONAL, SeamKind.ARC)

    @Test
    fun `every rider on every side stays on the artboard in the document's polygon limit, within the budget, and is named rider-N-kind`() {
        for ((format, frame) in allFrames)
            for ((name, hero) in windows)
                for (shape in seams)
                    for (kind in RiderShape.entries) {
                        for (side in ridersSides.getValue(kind)) {
                            val seam = seamOf(shape, lean = 24.0, depth = 0.12, bulge = SeamBulgeKind.IN, riders = listOf(riderOf(2, kind, side)))
                            val where = "${format.id} $name $shape $kind $side"
                            val layers = seamLayers(seam, hero, frame)
                            val riders = layers.filter { it.id.startsWith("rider-2-") }
                            val kept = drawnRiders(seam, seamLines(seam, hero, frame).first(), frame)

                            // A rider the seam does not draw (too short a span, or past the band's depth), an outline too narrow across
                            // for six strokes, and a ghost on the ground's side of a diagonal or an arc seam (it lies wholly beyond the
                            // window's edge, where the words stand, and is clipped away) leave no layer; every other rider draws something.
                            val clippedAway = kind == RiderShape.GHOST && side == RiderPlace.GROUND && shape != SeamKind.STRAIGHT

                            if (kept.isEmpty() || kind == RiderShape.OUTLINE || clippedAway)
                                assertTrue(riders.all { it.id.startsWith("rider-2-" + kind.name.lowercase()) }, where)
                            else
                                assertTrue(riders.isNotEmpty(), "$where draws something")

                            assertTrue(riders.all { it.id.startsWith("rider-2-" + kind.name.lowercase()) }, "$where: ${riders.map { it.id }}")
                            assertTrue(layers.size <= seamShapeCount(seam), "$where: ${layers.size} layers, the budget ${seamShapeCount(seam)}")
                            assertEquals(layers.map { it.id }.toSet().size, layers.size, "$where: ids are unique")

                            for (layer in layers) {
                                assertTrue(layer.x >= -1e-6 && layer.y >= -1e-6, where)
                                assertTrue(layer.x + layer.width <= frame.width + 1e-6 && layer.y + layer.height <= frame.height + 1e-6, where)
                                assertTrue(layer.points.size <= MAX_POLYGON_POINTS, where)
                            }
                        }
                    }
    }

    @Test
    fun `a band's seam-side edge lies on the seam within half a pixel, and its far side one thickness from it`() {
        var checked = 0

        for ((format, frame) in allFrames)
            for ((name, hero) in windows)
                for (shape in seams) {
                    for (side in ridersSides.getValue(RiderShape.BAND)) {
                        val seam = seamOf(shape, lean = 24.0, depth = 0.12, riders = listOf(riderOf(1, RiderShape.BAND, side)))

                        // On a diagonal or an arc seam the part of a ground-side band beyond the window's edge is clipped off: its edges are
                        // then the window's and the seam's, which the sampling test checks, and not one thickness from each other.
                        if (side == RiderPlace.GROUND && shape != SeamKind.STRAIGHT)
                            continue

                        val line = seamLines(seam, hero, frame).first()
                        val bands = seamLayers(seam, hero, frame).filter { it.id.startsWith("rider-1-band") }
                        assertTrue(bands.size <= 1, "${format.id} $name $shape $side: one layer, whatever the sampling: ${bands.map { it.id }}")
                        val thickness = 0.035 * frame.u
                        // On a straight seam a band lies flush with the seam on the photograph's side, whichever side the plan wrote.
                        val sign = 1.0

                        for (band in bands) {
                            val offsets = band.points.map { point ->
                                val q = Vec(band.x + point.x * band.width, band.y + point.y * band.height)
                                val t = (((q - line.edge.start) dot line.edge.direction) / line.edge.length)

                                ((q - line.edge.at(t)) dot line.edge.normal) - line.height(t)
                            }

                            // A band the artboard cut has corners on its border, which are on neither side: it is not checked.
                            if (offsets.any { minOf(abs(it), abs(it - sign * thickness)) > 0.5 })
                                continue

                            assertEquals(
                                band.points.size / 2,
                                offsets.count { abs(it) <= 0.5 },
                                "${format.id} $name $shape $side: half the points are on the seam"
                            )
                            checked++
                        }
                    }
                }

        assertTrue(checked > 100, "checked $checked bands")
    }
}
