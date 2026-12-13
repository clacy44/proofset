package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.MAX_POLYGON_POINTS
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.SeamBulgeKind
import io.github.clacy44.creative.pipeline.template.seam.SeamEnd
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The seam line in pixels: its lean, its cap, its arc and the polygons it draws, at all 17 formats. */
class SeamGeometryTest {
    @Test
    fun `the wedge never reaches deeper than SEAM_MAX_CUT of the window's depth, at any size, lean, rise, arc depth or bulge`() {
        var checked = 0

        for ((format, frame) in allFrames)
            for ((name, hero) in windows) {
                val seams = buildList {
                    for (lean in listOf(6.0, 12.0, 18.0, 24.0, 30.0, 36.0))
                        for (rise in SeamEnd.entries)
                            add(seamOf(SeamKind.DIAGONAL, lean, rise))

                    for (depth in listOf(0.06, 0.12, 0.18))
                        for (bulge in SeamBulgeKind.entries)
                            add(seamOf(SeamKind.ARC, bulge = bulge, depth = depth))
                }

                for (seam in seams)
                    for (line in seamLines(seam, hero, frame)) {
                        val deepest = (0..100).maxOf { line.height(it / 100.0) }
                        val where = "${format.id} $name ${seam.shape} lean ${seam.lean} depth ${seam.depth} ${line.edge.side}"
                        assertTrue(deepest <= SEAM_MAX_CUT * line.edge.depth + 1e-9, "$where: $deepest of ${line.edge.depth}")
                        checked++
                    }
            }

        assertTrue(checked > 1500, "checked $checked")
    }

    @Test
    fun `an uncapped diagonal keeps its lean and a capped one reaches SEAM_MAX_CUT of the window's depth`() {
        var uncapped = 0
        var capped = 0

        for ((format, frame) in allFrames)
            for ((name, hero) in windows)
                for (lean in listOf(6.0, 12.0, 18.0, 24.0, 30.0, 36.0)) {
                    for (line in seamLines(seamOf(SeamKind.DIAGONAL, lean), hero, frame)) {
                        val edge = line.edge
                        val wanted = edge.length * tan(Math.toRadians(lean))
                        val where = "${format.id} $name lean $lean ${edge.side}"

                        if (wanted < SEAM_MAX_CUT * edge.depth) {
                            assertEquals(wanted, line.reach, 1e-9, where)
                            uncapped++
                        } else {
                            assertEquals(SEAM_MAX_CUT * edge.depth, line.reach, 1e-9, where)
                            capped++
                        }
                    }
                }

        assertTrue(uncapped > 0 && capped > 0, "positive control: some leans are capped and some are not: $uncapped, $capped")
    }

    @Test
    fun `a diagonal seam meets the inner edge at the requested lean, or at the capped one when the cut is capped`() {
        var checked = 0
        for ((format, frame) in allFrames) for ((name, hero) in windows) for (lean in listOf(6, 12, 18, 24, 30, 36)) {
            for (rise in SeamEnd.entries) {
                val lines = seamLines(seamOf(SeamKind.DIAGONAL, lean.toDouble(), rise), hero, frame)
                assertTrue(lines.isNotEmpty(), "${format.id} $name has an inner edge")

                for (line in lines) {
                    val edge = line.edge
                    val cut = min(edge.length * tan(Math.toRadians(lean.toDouble())), SEAM_MAX_CUT * edge.depth)
                    val expected = Math.toDegrees(atan(cut / edge.length))
                    val chord = line.point(1.0) - line.point(0.0)
                    val measured = Math.toDegrees(atan2(abs(chord dot edge.normal), abs(chord dot edge.direction)))
                    assertEquals(expected, measured, 0.25, "${format.id} $name lean $lean ${edge.side}")

                    if (cut < SEAM_MAX_CUT * edge.depth)
                        assertEquals(lean.toDouble(), measured, 0.25, "${format.id} $name not capped")


                    val high = if (rise == SeamEnd.START) 0.0 else 1.0
                    assertEquals(cut, line.height(high), 1e-6, "${format.id} $name the cut is at the ${rise.name} end")
                    assertEquals(0.0, line.height(1.0 - high), 1e-6, "${format.id} $name the edge is met at the other end")
                    checked++
                }
            }
        }
        assertTrue(checked > 1000, "checked $checked")
    }

    @Test
    fun `an arc seam lies on one circle through the edge's ends, whatever its depth and bulge`() {
        for ((format, frame) in allFrames)
            for ((name, hero) in windows)
                for (depth in listOf(0.06, 0.12, 0.18)) {
                    for (bulge in SeamBulgeKind.entries) {
                        for (line in seamLines(seamOf(SeamKind.ARC, bulge = bulge, depth = depth), hero, frame)) {
                            val where = "${format.id} $name depth $depth $bulge ${line.edge.side}"
                            val points = line.curve(0.0, 1.0, 48)
                            assertEquals(48, points.size)
                            val start = line.edge.at(0.0)
                            val end = line.edge.at(1.0)
                            val ends = if (bulge == SeamBulgeKind.IN) listOf(points.first() to start, points.last() to end) else emptyList()

                            for ((point, edgePoint) in ends)
                                assertEquals(0.0, hypot(point.x - edgePoint.x, point.y - edgePoint.y), 1e-6, where)

                            val (a, b, c) = listOf(points.first(), points[points.size / 2], points.last())
                            val (cx, cy) = circumcenter(a, b, c)
                            val radius = hypot(a.x - cx, a.y - cy)

                            for (point in points)
                                assertEquals(radius, hypot(point.x - cx, point.y - cy), 0.5, where)

                            assertEquals(line.radius, radius, 0.5, "$where radius")
                        }
                    }
                }
    }

    @Test
    fun `every polygon of a seam with a wedge and every kind of rider lies on the artboard, within the polygon limit, at every format`() {
        val riders = RiderShape.entries.mapIndexed { i, kind -> riderOf(i % 3 + 1, kind, ridersSides.getValue(kind).first()) }

        for ((format, frame) in allFrames)
            for ((name, hero) in windows) {
                for (shape in listOf(SeamKind.DIAGONAL, SeamKind.ARC)) {
                    val seam = seamOf(shape, lean = 24.0, depth = 0.12, riders = riders.take(3))

                    for (layer in seamLayers(seam, hero, frame) + seamLayers(seam.copy(riders = riders.drop(3)), hero, frame)) {
                        val where = "${format.id} $name ${layer.id}"
                        assertTrue(layer.x >= -1e-6 && layer.y >= -1e-6, where)
                        assertTrue(layer.x + layer.width <= frame.width + 1e-6 && layer.y + layer.height <= frame.height + 1e-6, where)

                        if (layer.points.isNotEmpty()) {
                            assertTrue(layer.points.size in 3..MAX_POLYGON_POINTS, "$where has ${layer.points.size} points")
                            assertTrue(layer.points.all { it.x in 0.0..1.0 && it.y in 0.0..1.0 }, where)
                        }
                    }
                }
            }
    }
}
