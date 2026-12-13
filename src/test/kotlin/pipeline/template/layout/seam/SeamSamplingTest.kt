package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.MAX_POLYGON_POINTS
import io.github.clacy44.creative.pipeline.template.seam.BAND_ON_PHOTO
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.SeamBulgeKind
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** How an arc is sampled: one count for every outline the seam draws, such that no chord lies more than 0.25 px from it. */
class SeamSamplingTest {
    /** The most a chord may lie from the arc, with the rounding of the test's own arithmetic. */
    private val limit = ARC_CHORD_ERROR + 1e-6

    /** The square, the portrait and the leaderboard (the strip of the matrix). */
    private val frames = allFrames.filter {
        it.first.id == "social-square" || it.first.id == "social-portrait" || it.first == matrixFormats.last()
    }

    private fun pointsOf(layer: Layer.Shape): List<Vec> =
        layer.points.orEmpty().map { Vec(layer.x + it.x * layer.width, layer.y + it.y * layer.height) }

    /** The distance from [p] to the segment [a] [b]. */
    private fun toSegment(p: Vec, a: Vec, b: Vec): Double {
        val length2 = (b.x - a.x) * (b.x - a.x) + (b.y - a.y) * (b.y - a.y)
        val s = if (length2 == 0.0) 0.0 else (((p.x - a.x) * (b.x - a.x) + (p.y - a.y) * (b.y - a.y)) / length2).coerceIn(0.0, 1.0)

        return hypot(p.x - (a.x + s * (b.x - a.x)), p.y - (a.y + s * (b.y - a.y)))
    }

    /** The distance from [p] to the nearest side of any of the [outlines]. */
    private fun toOutlines(p: Vec, outlines: List<List<Vec>>): Double =
        if (outlines.isEmpty()) Double.MAX_VALUE else outlines.minOf { outline ->
            outline.indices.minOf { toSegment(p, outline[it], outline[(it + 1) % outline.size]) }
        }

    /**
     * How far the true curve P(t) moved by [offset] along the edge's normal, for t over [from] to [to], lies from the
     * nearest of [outlines], over the part of it that is on the artboard.
     */
    private fun worstDeviation(
        line: SeamLine,
        from: Double,
        to: Double,
        offset: Double,
        outlines: List<List<Vec>>,
        w: Double,
        h: Double
    ): Double {
        var worst = 0.0

        for (i in 0..600) {
            val q = line.point(from + (to - from) * i / 600) + line.edge.normal * offset

            if (q.x < 1 || q.y < 1 || q.x > w - 1 || q.y > h - 1)
                continue

            worst = max(worst, toOutlines(q, outlines))
        }

        return worst
    }

    @Test
    fun `the count is the fewest equal angles within a quarter pixel, at least 4 and at most 96`() {
        for (radius in listOf(40.0, 300.0, 783.0, 2000.0, 9000.0))
            for (sweep in listOf(0.1, 0.6, 1.5, 3.0)) {
                val n = arcSegments(radius, sweep)
                val error = { count: Int -> radius * (1 - Math.cos(sweep / count / 2)) }
                assertTrue(n in ARC_MIN_SEGMENTS..ARC_MAX_SEGMENTS, "radius $radius sweep $sweep: $n")

                if (n < ARC_MAX_SEGMENTS)
                    assertTrue(error(n) <= ARC_CHORD_ERROR + 1e-9, "radius $radius sweep $sweep: $n segments leave an error of ${error(n)}")

                if (n > ARC_MIN_SEGMENTS)
                    assertTrue(error(n - 1) > ARC_CHORD_ERROR, "radius $radius sweep $sweep: one fewer than $n would do")
            }

        assertEquals(ARC_MIN_SEGMENTS, arcSegments(0.0, 1.0))
        assertEquals(ARC_MIN_SEGMENTS, arcSegments(500.0, 0.0))
    }

    @Test
    fun `a seam line asks for its count of the one function`() {
        for ((_, frame) in frames)
            for ((_, hero) in windows)
                for (bulge in SeamBulgeKind.entries) {
                    val line = seamLines(seamOf(SeamKind.ARC, bulge = bulge, depth = 0.12), hero, frame).first()
                    val sweep = 2 * Math.asin(min(1.0, line.edge.length / (2 * line.radius)))
                    assertEquals(arcSegments(line.radius, sweep), line.segments(0.0, 1.0))
                    assertEquals(1, seamLines(seamOf(SeamKind.DIAGONAL, lean = 24.0), hero, frame).first().segments(0.0, 1.0))
                }
    }

    @Test
    fun `the wedge, the band and each echo line lie within a quarter pixel of the arc at the square, the portrait and the leaderboard`() {
        var checked = 0
        var coarse = 0.0
        var widest = 0
        var strips = 0
        var echoes = 0

        for ((format, frame) in frames)
            for ((name, hero) in windows)
                for (bulge in SeamBulgeKind.entries) {
                    for (depth in listOf(0.06, 0.12, 0.18)) {
                        val riders = listOf(
                            riderOf(1, RiderShape.BAND, RiderPlace.PHOTO),
                            riderOf(2, RiderShape.ECHO, RiderPlace.GROUND),
                            riderOf(3, RiderShape.BAND, RiderPlace.GROUND, at = 0.4, length = 0.5)
                        )
                        val seam = seamOf(SeamKind.ARC, bulge = bulge, depth = depth, riders = riders)
                        val lines = seamLines(seam, hero, frame)
                        val layers = seamLayers(seam, hero, frame)
                        val line = lines.first()
                        val where = "${format.id} $name depth $depth $bulge"
                        val outlines = { prefix: String ->
                            layers.filter { it.id == prefix || it.id.startsWith("$prefix-") }.map { pointsOf(it) }
                        }
                        assertTrue(layers.all { it.points.orEmpty().size in 3..MAX_POLYGON_POINTS }, "$where: every layer fits a polygon")
                        assertEquals(layers.map { it.id }.toSet().size, layers.size, "$where: ids are unique")
                        assertEquals(lines.size, layers.count { it.id.startsWith("seam-wedge-") }, "$where: one wedge layer for each edge")
                        assertEquals(1, layers.count { it.id == "rider-1-band" }, "$where: the band is one layer")
                        widest = max(widest, layers.maxOf { it.points.orEmpty().size })

                        for (each in lines) {
                            val wedge = outlines("seam-wedge-${each.edge.side.name.lowercase()}")
                            val error = worstDeviation(each, 0.0, 1.0, 0.0, wedge, frame.width, frame.height)
                            assertTrue(error <= limit, "$where wedge: $error")
                            checked++
                        }

                        val thickness = frame.length(riders.first().thickness)
                        val width = echoWidth(frame)
                        val band = outlines("rider-1-band")

                        if (band.isEmpty())
                            continue

                        // The band's far edge follows the seam at its thickness on the photograph's side; its near edge, on the ground's side, is
                        // clipped at the window's edge, so no point of it lies outside the window.
                        assertTrue(worstDeviation(line, 0.0, 1.0, BAND_ON_PHOTO * thickness, band, frame.width, frame.height) <= limit, "$where band")
                        assertTrue(band.flatten().all { ((it - line.edge.start) dot line.edge.normal) >= -1e-6 }, "$where band: none of it lies outside the window")
                        strips++

                        for ((k, base) in listOf(0.10, 0.18, 0.26).withIndex())
                            for (offset in listOf(-base * frame.u, -base * frame.u - width)) {
                                if (outlines("rider-2-echo-${k + 1}").isEmpty())
                                    continue

                                val error = worstDeviation(line, 0.0, 1.0, offset, outlines("rider-2-echo-${k + 1}"), frame.width, frame.height)
                                assertTrue(error <= limit, "$where echo ${k + 1}: $error")
                                echoes++
                            }

                        val partial = outlines("rider-3-band")

                        if (partial.isEmpty())
                            continue

                        assertTrue(worstDeviation(line, 0.15, 0.65, 0.0, partial, frame.width, frame.height) <= limit, "$where span")
                        assertTrue(partial.flatten().all { ((it - line.edge.start) dot line.edge.normal) >= -1e-6 }, "$where span: none of it lies outside the window")

                        // The positive control: eight points along the same arc, as the strips were sampled before, are further than that.
                        if (format.id == "social-square" && depth == 0.18 && name == "photo right") {
                            val old = line.curve(0.0, 1.0, 8)
                            coarse = max(coarse, worstDeviation(line, 0.0, 1.0, 0.0, listOf(old), frame.width, frame.height))
                        }
                    }
                }

        assertTrue(checked > 100, "checked $checked wedges")
        assertTrue(strips > 50 && echoes > 100, "checked $strips bands and $echoes echo sides")
        assertTrue(widest > 16, "the finest arcs hold more than the old 16 points in one layer: $widest")
        assertTrue(widest <= MAX_POLYGON_POINTS, "$widest points")
        assertTrue(coarse > ARC_CHORD_ERROR, "the control: eight points leave an error of $coarse")
    }

    @Test
    fun `the finest sampling of an arc fits one polygon layer, both sides of a band and the wedge's two corners`() {
        assertTrue(2 * (ARC_MAX_SEGMENTS + 1) <= MAX_POLYGON_POINTS, "a band's two sides at the most segments: ${2 * (ARC_MAX_SEGMENTS + 1)}")
        assertTrue(ARC_MAX_SEGMENTS + 3 <= MAX_POLYGON_POINTS)
    }

    @Test
    fun `an arc outline stays as it was, one layer in its own cap of points`() {
        for ((format, frame) in frames)
            for ((name, hero) in windows) {
                val outline = RiderShape.OUTLINE
                val rider = riderOf(1, outline, RiderPlace.ACROSS, thickness = "0.012u", length = 0.5)
                val seam = seamOf(SeamKind.ARC, depth = 0.12, riders = listOf(rider))
                val layers = seamLayers(seam, hero, frame).filter { it.id.startsWith("rider-1-outline") }
                assertTrue(layers.size <= 1, "${format.id} $name: one polygon layer")
                assertTrue(layers.all { it.points.orEmpty().size <= 2 * STRIP_ARC_POINTS }, "${format.id} $name: the outline's own cap")
            }
    }
}
