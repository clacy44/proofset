package io.github.clacy44.creative.pipeline.template.plan.proof.ground

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.layout.seam.WashBand
import io.github.clacy44.creative.pipeline.template.layout.seam.washBandCount
import io.github.clacy44.creative.pipeline.template.layout.seam.washBands
import io.github.clacy44.creative.pipeline.template.migasol
import java.awt.Color
import java.awt.geom.Area
import java.awt.geom.Rectangle2D
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val GROUND = "#0C3B49"

private const val PAINT = "#FF7A1A"

private const val WIDTH = 1080

private const val HEIGHT = 1920

/**
 * The two bands of a wash never overlap, so no pixel of the drawn design is one band laid over the other: the ground the words
 * lie on is the ground or one band, and the proof counts the bands as one wash.
 */
class WashCoatTest {
    private val frame = Frame(WIDTH.toDouble(), HEIGHT.toDouble(), Box(0.0, 0.0, WIDTH.toDouble(), HEIGHT.toDouble()))

    private fun washLayer(index: Int, band: WashBand) = Layer.Shape(
        id = "wash-$index",
        name = "Wash $index",
        slot = "wash-$index",
        x = band.box.x,
        y = band.box.y,
        width = band.box.width,
        height = band.box.height,
        opacity = 0.24,
        shape = ShapeKind.POLYGON,
        points = band.points,
        fill = Fill.Solid(PAINT)
    )

    private fun areaOf(band: WashBand): Area = Area(shapePath(ShapeKind.POLYGON, band.box, 0.0, band.points))

    private val bands = washBands(2, true, frame)

    private val document = CreativeDocument(
        artboard = Artboard(width = WIDTH, height = HEIGHT, background = GROUND, safeArea = Insets(0.0, 0.0, 0.0, 0.0)),
        layers = bands.mapIndexed { index, band -> washLayer(index + 1, band) }
    )

    /** A box that lies on both bands: the middle of the frame is on the first, and the second lies a band away across the diagonal. */
    private val across = Box(330.0, 950.0, 210.0, 250.0)

    @Test
    fun `the words that cross both bands of a wash are judged on the ground and on one band, never on a band over a band`() {
        val rect = Rectangle2D.Double(across.x, across.y, across.width, across.height)

        assertEquals(2, bands.size)
        assertTrue(bands.all { areaOf(it).intersects(rect) }, "positive control: the box meets both bands")

        val under = GroundColors(document, migasol.tokens).under(document.layers.size, across)
        val paint = Color.decode(PAINT)
        val worst = under.colors.minBy { contrastRatio(it.color, paint) }

        assertEquals(3.4859, contrastRatio(worst.color, paint), 0.001)
        assertEquals("the wash", worst.layer)
    }

    @Test
    fun `the two bands of a wash do not meet in any size that draws two, on either diagonal`() {
        val sized = builtInFormats().filter { washBandCount(aspectClassOf(it)) == 2 }

        assertTrue(sized.isNotEmpty(), "positive control: some size draws two bands")

        for (format in sized) {
            for (backslash in listOf(true, false)) {
                val wide = format.width.toDouble()
                val high = format.height.toDouble()
                val size = Frame(wide, high, Box(0.0, 0.0, wide, high))
                val (first, second) = washBands(2, backslash, size).map { areaOf(it) }
                first.intersect(second)

                assertTrue(first.isEmpty, "${format.id} (backslash $backslash): the two bands of a wash meet")
            }
        }
    }
}
