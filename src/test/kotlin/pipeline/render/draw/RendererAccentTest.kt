package io.github.clacy44.creative.pipeline.render.draw

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.AccentTarget
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.Stroke
import io.github.clacy44.creative.pipeline.document.style.TextAccent
import io.github.clacy44.creative.pipeline.render.RenderedDocument
import io.github.clacy44.creative.pipeline.render.argb
import io.github.clacy44.creative.pipeline.render.doc
import io.github.clacy44.creative.pipeline.render.migasolContext
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.render.rgbAt
import io.github.clacy44.creative.pipeline.render.text.SCRIPT_FAMILY
import io.github.clacy44.creative.pipeline.render.textLayer
import java.awt.Color
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

        for (y in 0 until reference.height)
            for (x in 0 until reference.width)
                assertEquals(reference.argb(x, y), drawn.image.argb(x, y), "pixel " + x + "," + y)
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
    fun `the middle line is the one at half the count of the lines that have words, and a text on fewer than three lines has none`() {
        assertNull(accentLineIndex(emptyList(), AccentLine.MIDDLE))
        assertNull(accentLineIndex(listOf(10.0), AccentLine.MIDDLE))
        assertNull(accentLineIndex(listOf(10.0, 20.0), AccentLine.MIDDLE))
        assertNull(accentLineIndex(listOf(10.0, 20.0, 0.0), AccentLine.MIDDLE))
        assertEquals(1, accentLineIndex(listOf(10.0, 20.0, 30.0), AccentLine.MIDDLE))
        assertEquals(2, accentLineIndex(listOf(10.0, 20.0, 30.0, 40.0), AccentLine.MIDDLE))
        assertEquals(2, accentLineIndex(listOf(0.0, 10.0, 20.0, 30.0, 0.0), AccentLine.MIDDLE))
    }

    @Test
    fun `the middle line of a headline on three lines is drawn in the accent color and the first and the last in the text color`() {
        val layer = layer(300.0, TextAccent(AccentLine.MIDDLE, "#FF0000"))
        val rendered = render(layer)
        val lines = linesOf(rendered, layer)
        assertTrue(lines >= 3, "lines: " + lines)

        for (i in 0 until lines) {
            if (i == lines / 2) {
                assertTrue(inBand(rendered, layer, i, ::isRed) > 50, "red pixels in the middle line")
                assertEquals(0, inBand(rendered, layer, i, ::isBlack), "black pixels in the middle line")
            } else {
                assertTrue(inBand(rendered, layer, i, ::isBlack) > 50, "black pixels in line " + i)
                assertEquals(0, inBand(rendered, layer, i, ::isRed), "red pixels in line " + i)
            }
        }
    }

    @Test
    fun `a headline on two lines is drawn in one color when the accent says middle, the same pixels as without an accent`() {
        val withAccent = layer(520.0, TextAccent(AccentLine.MIDDLE, "#FF0000"))
        val drawn = render(withAccent)
        assertEquals(2, linesOf(drawn, withAccent))
        val reference = render(layer(520.0, null)).image
        for (y in 0 until reference.height) for (x in 0 until reference.width) assertEquals(
            reference.argb(x, y),
            drawn.image.argb(x, y),
            "pixel " + x + "," + y
        )
    }

    @Test
    fun `one headline of three lines is drawn with the accent on the first, the middle and the last line, and the sheet is written for the eye`() {
        val accents = listOf(AccentLine.FIRST, AccentLine.MIDDLE, AccentLine.LAST)
        val drawn = accents.map { render(layer(300.0, TextAccent(it, "#FF0000"))).image }

        for ((i, line) in accents.withIndex()) {
            val layer = layer(300.0, TextAccent(line, "#FF0000"))
            val rendered = render(layer)
            assertEquals(3, linesOf(rendered, layer), line.name)

            for (band in 0 until 3)
                assertEquals(band == i, inBand(rendered, layer, band, ::isRed) > 50, line.name + " line " + band)
        }

        val sheet = BufferedImage(drawn.sumOf { it.width }, drawn.maxOf { it.height }, BufferedImage.TYPE_INT_RGB)
        val g = sheet.createGraphics()
        var left = 0

        for (image in drawn) {
            g.drawImage(image, left, 0, null)
            left += image.width
        }

        g.dispose()
        val file = Path.of("build/ab/after/accent-lines.png")
        Files.createDirectories(file.parent)
        ImageIO.write(sheet, "png", file.toFile())
    }

    private fun wordAccent(target: AccentTarget, font: FontRef? = null) = TextAccent(AccentLine.LAST, "#FF0000", target, font)

    /** The columns [test] holds in the band of line [index], or null when none does. */
    private fun columnsOf(rendered: RenderedDocument, layer: Layer.Text, index: Int, test: (Color) -> Boolean): IntRange? {
        val text = rendered.metrics.getValue(layer.id).text!!
        val baseline = text.baselines[index]
        val top = (baseline - 0.7 * text.fontSize).toInt()
        val columns = (layer.x.toInt() until (layer.x + layer.width).toInt()).filter { x ->
            (top..baseline.toInt()).any { y -> test(rendered.image.rgbAt(x, y)) }
        }

        return if (columns.isEmpty()) null else columns.first()..columns.last()
    }

    @Test
    fun `the last word of a headline on one line is drawn in the accent color and the words before it in the text color`() {
        val layer = layer(2000.0, wordAccent(AccentTarget.LAST_WORD))
        val rendered = render(layer)
        assertEquals(1, linesOf(rendered, layer))
        val red = columnsOf(rendered, layer, 0, ::isRed)!!
        val black = columnsOf(rendered, layer, 0, ::isBlack)!!
        assertTrue(inBand(rendered, layer, 0, ::isRed) > 50, "red pixels in the last word")
        assertTrue(black.last < red.first, "the black words end before the red one begins: $black $red")
    }

    @Test
    fun `the first word is the accent word when the accent says first word, and the words after it keep the text color`() {
        val layer = layer(2000.0, wordAccent(AccentTarget.FIRST_WORD))
        val rendered = render(layer)
        val red = columnsOf(rendered, layer, 0, ::isRed)!!
        val black = columnsOf(rendered, layer, 0, ::isBlack)!!
        assertTrue(red.last < black.first, "the red word ends before the black ones begin: $red $black")
    }

    @Test
    fun `a word accent colors the word wherever the lines break, and no other line has any of its color`() {
        for ((target, accented) in listOf(AccentTarget.FIRST_WORD to 0, AccentTarget.LAST_WORD to 2)) {
            val layer = layer(300.0, wordAccent(target))
            val rendered = render(layer)
            assertEquals(3, linesOf(rendered, layer), target.name)

            for (band in 0 until 3) {
                assertEquals(band == accented, inBand(rendered, layer, band, ::isRed) > 50, target.name + " red in line " + band)
                assertEquals(band != accented, inBand(rendered, layer, band, ::isBlack) > 50, target.name + " black in line " + band)
            }
        }
    }

    @Test
    fun `a headline of one word is drawn in one color when the accent names a word, the same pixels as without an accent`() {
        val one = textLayer("headline", "Golden", 20.0, 20.0, 600.0, 420.0, 64.0, weight = 800)
        val plain = render(one).image
        for (target in listOf(AccentTarget.FIRST_WORD, AccentTarget.LAST_WORD)) {
            val drawn = render(one.copy(accent = wordAccent(target, FontRef(SCRIPT_FAMILY, 400)))).image

            for (y in 0 until plain.height)
                for (x in 0 until plain.width)
                    assertEquals(plain.argb(x, y), drawn.argb(x, y), "pixel $x,$y")
        }
    }

    @Test
    fun `a word in the script face is drawn in the accent color on the line of the others, the others unchanged, and the sheet is written for the eye`() {
        val plain = layer(2000.0, wordAccent(AccentTarget.LAST_WORD))
        val script = layer(2000.0, wordAccent(AccentTarget.LAST_WORD, FontRef(SCRIPT_FAMILY, 400)))
        val a = render(plain)
        val b = render(script)
        assertEquals(1, linesOf(b, script))
        val blackA = columnsOf(a, plain, 0, ::isBlack)!!
        val blackB = columnsOf(b, script, 0, ::isBlack)!!
        assertEquals(blackA, blackB, "the words before the accent word are where they were")
        assertTrue(inBand(b, script, 0, ::isRed) > 50, "red pixels in the script word")
        assertTrue(columnsOf(b, script, 0, ::isRed)!!.first > blackB.last)
        val sheet = BufferedImage(a.image.width + b.image.width, maxOf(a.image.height, b.image.height), BufferedImage.TYPE_INT_RGB)
        val g = sheet.createGraphics()
        g.drawImage(a.image, 0, 0, null)
        g.drawImage(b.image, a.image.width, 0, null)
        g.dispose()
        val file = Path.of("build/ab/after/accent-words.png")
        Files.createDirectories(file.parent)
        ImageIO.write(sheet, "png", file.toFile())
    }

    @Test
    fun `an accent shows a line by the lines that have words and a word by the words of the text`() {
        val widths = listOf(10.0, 20.0)
        assertTrue(accentShown(TextAccent(AccentLine.LAST, "#FF0000"), "a b", widths))
        assertFalse(accentShown(TextAccent(AccentLine.LAST, "#FF0000"), "a b", listOf(10.0)))
        assertTrue(accentShown(wordAccent(AccentTarget.LAST_WORD), "a b", listOf(10.0)), "a word accent needs no second line")
        assertFalse(accentShown(wordAccent(AccentTarget.LAST_WORD), "a", widths), "a text of one word has no word to set apart")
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
