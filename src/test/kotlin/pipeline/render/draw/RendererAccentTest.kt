package io.github.clacy44.creative.pipeline.render.draw

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.Stroke
import io.github.clacy44.creative.pipeline.document.style.TextAccent
import io.github.clacy44.creative.pipeline.render.RenderedDocument
import io.github.clacy44.creative.pipeline.render.argb
import io.github.clacy44.creative.pipeline.render.doc
import io.github.clacy44.creative.pipeline.render.migasolContext
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.render.rgbAt
import io.github.clacy44.creative.pipeline.render.textLayer
import java.awt.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RendererAccentTest {
    private val words = "Make mornings golden"

    private fun layer(width: Double, accent: TextAccent?, stroke: Stroke? = null): Layer.Text =
        textLayer("headline", words, 20.0, 20.0, width, 420.0, 64.0, weight = 800, stroke = stroke).copy(
            accent = accent
        )

    private fun render(layer: Layer.Text): RenderedDocument =
        renderDocument(doc((layer.x + layer.width + 20).toInt(), 480, layer, background = "#FFFFFF"), migasolContext())

    private fun isRed(c: Color) = c.red > 150 && c.green < 80 && c.blue < 80
    private fun isBlack(c: Color) = c.red < 60 && c.green < 60 && c.blue < 60
    private fun isGreen(c: Color) = c.green > 200 && c.red < 80 && c.blue < 80

    /**
     * How many pixels in the band of line [index] (from 0.7 em above its baseline to the baseline, across the layer)
     * satisfy [test].
     */
    private fun inBand(rendered: RenderedDocument, layer: Layer.Text, index: Int, test: (Color) -> Boolean): Int {
        val text = rendered.metrics.getValue(layer.id).text!!
        val baseline = text.baselines[index]
        val top = (baseline - 0.7 * text.fontSize).toInt()
        var count = 0
        for (y in top..baseline.toInt()) for (x in layer.x.toInt() until (layer.x + layer.width).toInt()) if (test(rendered.image.rgbAt(x, y))) count++
        return count
    }

    private fun linesOf(rendered: RenderedDocument, layer: Layer.Text) = rendered.metrics.getValue(layer.id).text!!.lines

    @Test
    fun `the last line of a headline on several lines is drawn in the accent color and every other line in the text color`() {
        val layer = layer(300.0, TextAccent(AccentLine.LAST, "#FF0000"))
        val rendered = render(layer)
        val lines = linesOf(rendered, layer)
        assertTrue(lines >= 2, "lines: " + lines)
        for (i in 0 until lines) {
            if (i == lines - 1) {
                assertTrue(inBand(rendered, layer, i, ::isRed) > 50, "red pixels in the last line")
                assertEquals(0, inBand(rendered, layer, i, ::isBlack), "black pixels in the last line")
            } else {
                assertTrue(inBand(rendered, layer, i, ::isBlack) > 50, "black pixels in line " + i)
                assertEquals(0, inBand(rendered, layer, i, ::isRed), "red pixels in line " + i)
            }
        }
    }

    @Test
    fun `the first line is the accent line when the accent says first`() {
        val layer = layer(300.0, TextAccent(AccentLine.FIRST, "#FF0000"))
        val rendered = render(layer)
        val lines = linesOf(rendered, layer)
        assertTrue(lines >= 2, "lines: " + lines)
        for (i in 0 until lines) {
            if (i == 0) {
                assertTrue(inBand(rendered, layer, i, ::isRed) > 50, "red pixels in the first line")
                assertEquals(0, inBand(rendered, layer, i, ::isBlack), "black pixels in the first line")
            } else {
                assertTrue(inBand(rendered, layer, i, ::isBlack) > 50, "black pixels in line " + i)
                assertEquals(0, inBand(rendered, layer, i, ::isRed), "red pixels in line " + i)
            }
        }
    }

    @Test
    fun `a headline that fits on one line is drawn in one color, the same pixels as without an accent`() {
        val withAccent = layer(2000.0, TextAccent(AccentLine.LAST, "#FF0000"))
        val plain = layer(2000.0, null)
        val drawn = render(withAccent)
        assertEquals(1, linesOf(drawn, withAccent))
        var red = 0
        for (y in 0 until drawn.image.height) for (x in 0 until drawn.image.width) if (isRed(drawn.image.rgbAt(x, y))) red++
        assertEquals(0, red)
        val reference = render(plain).image
        for (y in 0 until reference.height) for (x in 0 until reference.width) assertEquals(
            reference.argb(x, y),
            drawn.image.argb(x, y),
            "pixel " + x + "," + y
        )
    }

    @Test
    fun `the lines that have words decide which line is the first and the last`() {
        assertNull(accentLineIndex(emptyList(), AccentLine.FIRST))
        assertNull(accentLineIndex(emptyList(), AccentLine.LAST))
        assertNull(accentLineIndex(listOf(10.0), AccentLine.FIRST))
        assertNull(accentLineIndex(listOf(10.0), AccentLine.LAST))
        assertNull(accentLineIndex(listOf(10.0, 0.0), AccentLine.FIRST))
        assertNull(accentLineIndex(listOf(10.0, 0.0), AccentLine.LAST))
        assertEquals(0, accentLineIndex(listOf(10.0, 20.0), AccentLine.FIRST))
        assertEquals(1, accentLineIndex(listOf(10.0, 20.0), AccentLine.LAST))
        assertEquals(1, accentLineIndex(listOf(0.0, 10.0, 20.0, 0.0), AccentLine.FIRST))
        assertEquals(2, accentLineIndex(listOf(0.0, 10.0, 20.0, 0.0), AccentLine.LAST))
    }

    @Test
    fun `the outline around the accent line stays in the outline color`() {
        val layer = layer(300.0, TextAccent(AccentLine.LAST, "#FF0000"), Stroke("#00FF00", 3.0))
        val rendered = render(layer)
        val last = linesOf(rendered, layer) - 1
        assertTrue(last >= 1, "more than one line")
        assertTrue(inBand(rendered, layer, last, ::isGreen) > 50, "green outline pixels around the accent line")
        assertTrue(inBand(rendered, layer, last, ::isRed) > 50, "red fill pixels in the accent line")
        assertEquals(0, inBand(rendered, layer, last, ::isBlack), "black pixels in the accent line")
    }
}
