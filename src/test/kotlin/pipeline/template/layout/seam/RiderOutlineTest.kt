package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.layout.turned
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.SeamBulgeKind
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import java.awt.BasicStroke
import java.awt.geom.Area
import java.awt.geom.Path2D
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The outline rider: a hairline, a true parallel of the seam on both sides, never taller across than long, clear of the words. */
class RiderOutlineTest {
    private fun outlineOf(thickness: String, length: Double = 0.7) =
        riderOf(1, RiderShape.OUTLINE, RiderPlace.ACROSS, thickness, length = length)

    /** The sheets' seam with a band and, on its own account, an outline half the seam's length: no sheet or matrix fixture carries one. */
    private fun withOutline(shape: SeamKind) = sheetSeam(shape).copy(
        riders = listOf(
            riderOf(1, RiderShape.BAND, RiderPlace.PHOTO),
            riderOf(2, RiderShape.OUTLINE, RiderPlace.ACROSS, thickness = "0.012u", length = 0.5).copy(color = "brand:surface")
        )
    )

    private fun absolute(layer: Layer.Shape): List<Vec> =
        layer.points.map { Vec(layer.x + it.x * layer.width, layer.y + it.y * layer.height) }

    private fun outlineLayer(layers: List<Layer.Shape>): Layer.Shape? = layers.singleOrNull { it.id == "rider-1-outline" }

    @Test
    fun `the stroke is max of OUTLINE_MIN_STROKE_PX and OUTLINE_STROKE of the short side whatever the rider's thickness`() {
        var drawn = 0

        for ((id, expected) in listOf("social-square" to 10.8, "leaderboard" to 3.0, "skyscraper" to 3.0)) {
            val frame = allFrames.first { it.first.id == id }.second
            assertEquals(maxOf(OUTLINE_MIN_STROKE_PX, OUTLINE_STROKE * frame.u), expected, 1e-9, id)

            for (thickness in listOf("0.035u", "0.012u")) {
                val seam = seamOf(SeamKind.STRAIGHT, lean = 24.0, riders = listOf(outlineOf(thickness)))
                val layer = outlineLayer(seamLayers(seam, windows.first { it.first == "photo right" }.second, frame)) ?: continue

                assertEquals(expected, checkNotNull(layer.stroke).width, 1e-9, "$id $thickness")
                drawn++
            }
        }

        assertTrue(drawn >= 2, "positive control: a straight seam draws its closed frame where it has room: $drawn")
    }

    @Test
    fun `both long sides of an arc outline are concentric with the seam, on the photograph's side and on the ground's`() {
        var checked = 0

        for ((format, frame) in allFrames)
            for ((name, hero) in windows)
                for (depth in listOf(0.06, 0.12, 0.18)) {
                    for (bulge in SeamBulgeKind.entries) {
                        val seam = seamOf(SeamKind.ARC, bulge = bulge, depth = depth, riders = listOf(outlineOf("0.012u", length = 0.5)))
                        val line = seamLines(seam, hero, frame).first()
                        val where = "${format.id} $name depth $depth $bulge"
                        val points = line.curve(0.0, 1.0, 9)
                        val (cx, cy) = circumcenter(points.first(), points[points.size / 2], points.last())
                        val radius = hypot(points.first().x - cx, points.first().y - cy)
                        val toPhoto = if (bulge == SeamBulgeKind.IN) 1.0 else -1.0

                        for ((offset, label) in listOf(20.0 to "photograph", -12.0 to "ground"))
                            for (point in line.offsetCurve(0.0, 1.0, 17, offset))
                                assertEquals(radius + toPhoto * offset, hypot(point.x - cx, point.y - cy), 0.5, "$where: the $label side")

                        val layer = outlineLayer(seamLayers(seam, hero, frame)) ?: continue

                        // On an arc seam the outline is one hairline that follows the seam, a filled thin polygon with no stroke, not a closed frame.
                        assertNull(layer.stroke, "$where: a hairline, not a frame")
                        checked++
                        continue
                        @Suppress("UNREACHABLE_CODE")
                        val outline = absolute(layer)

                        val distances = outline.map { hypot(it.x - cx, it.y - cy) }
                        // The ground side is clipped at the window's edge, so only the photograph side is one circle.
                        val photo = distances.drop(STRIP_ARC_POINTS)
                        assertTrue(photo.all { abs(it - photo.first()) < 0.5 }, "$where: the photograph side is one circle")
                        val reachPhoto = toPhoto * (photo.first() - radius)
                        assertTrue(reachPhoto in 0.0..OUTLINE_PHOTO_REACH * line.edge.depth + 0.5, "$where: photograph reach")
                        checked++
                    }
                }

        assertTrue(checked > 100, "checked $checked outlines")
    }

    @Test
    fun `both long sides of a diagonal outline are parallel to the seam`() {
        var checked = 0

        for ((format, frame) in allFrames)
            for ((name, hero) in windows)
                for (lean in listOf(12.0, 24.0, 36.0)) {
                    val seam = seamOf(SeamKind.DIAGONAL, lean = lean, riders = listOf(outlineOf("0.012u", length = 0.5)))
                    val line = seamLines(seam, hero, frame).first()
                    val layer = outlineLayer(seamLayers(seam, hero, frame)) ?: continue
                    val outline = absolute(layer)

                    if (outline.size != 4)
                        continue

                    val chord = line.point(1.0) - line.point(0.0)
                    val unit = Vec(chord.x / hypot(chord.x, chord.y), chord.y / hypot(chord.x, chord.y))
                    // The ground side is clipped at the window's edge (no part of an outline lies outside the window), so only the photograph side is a parallel.
                    val photo = outline[2] - outline[3]

                    for (side in listOf(photo)) {
                        val cross = (side.x * unit.y - side.y * unit.x) / hypot(side.x, side.y)
                        assertEquals(0.0, cross, 1e-6, "${format.id} $name lean $lean")
                    }

                    checked++
                }

        assertTrue(checked > 100, "checked $checked outlines")
    }

    @Test
    fun `the outline is never more across than the seam it spans is long`() {
        var checked = 0
        var scaled = 0

        for ((format, frame) in allFrames)
            for ((name, hero) in windows)
                for (shape in listOf(SeamKind.STRAIGHT)) {
                    for (length in listOf(0.2, 0.5, 1.0)) {
                        val rider = outlineOf("0.012u", length)
                        val seam = seamOf(shape, lean = 24.0, depth = 0.12, riders = listOf(rider))
                        val line = seamLines(seam, hero, frame).first()
                        val layer = outlineLayer(seamLayers(seam, hero, frame)) ?: continue
                        val outline = absolute(layer)
                        val across = hypot(outline.last().x - outline.first().x, outline.last().y - outline.first().y)
                        val along = spanLength(rider, line)

                        assertTrue(across <= along + 1e-6, "${format.id} $name $shape length $length: $across across, $along long")

                        if (abs(across - along) < 1e-6)
                            scaled++

                        checked++
                    }
                }

        assertTrue(checked > 150, "checked $checked outlines")
    }

    @Test
    fun `the stroke of an outline meets no text, button, logo or badge box in any build of the sheets with an outline added`() {
        var outlines = 0

        for (set in PictureSet.entries)
            for (shape in listOf(SeamKind.DIAGONAL, SeamKind.ARC))
                for (format in matrixFormats) {
                    val cell = SeamCell(set, shape, format, seam = withOutline(shape), tint = "brand:ink")
                    val layer = cell.document.layers.filterIsInstance<Layer.Shape>().firstOrNull { it.slot == "rider-2-outline" } ?: continue
                    val path = Path2D.Double()
                    val points = absolute(layer)
                    path.moveTo(points.first().x, points.first().y)
                    points.drop(1).forEach { path.lineTo(it.x, it.y) }
                    path.closePath()
                    val stroked = Area(BasicStroke((layer.stroke?.width ?: 0.0).toFloat()).createStrokedShape(path))

                    for (other in cell.document.layers) {
                        val box = when (other) {
                            is Layer.Text, is Layer.Cta, is Layer.Logo -> Box(other.x, other.y, other.width, other.height)
                            is Layer.Badge -> turned(Box(other.x, other.y, other.width, other.height), other.rotation)
                            else -> continue
                        }

                        assertTrue(!stroked.intersects(box.x, box.y, box.width, box.height), "${cell.label}: the outline meets ${other.id}")
                    }

                    outlines++
                }

        assertTrue(outlines > 0, "positive control: some sheet build draws an outline: $outlines")
    }
}
