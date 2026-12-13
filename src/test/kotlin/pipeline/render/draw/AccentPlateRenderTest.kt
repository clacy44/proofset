package io.github.clacy44.creative.pipeline.render.draw

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.AccentPlate
import io.github.clacy44.creative.pipeline.document.style.AccentTarget
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.TextAccent
import io.github.clacy44.creative.pipeline.document.style.TextFit
import io.github.clacy44.creative.pipeline.document.style.TextTransform
import io.github.clacy44.creative.pipeline.render.TextMetrics
import io.github.clacy44.creative.pipeline.render.ctx
import io.github.clacy44.creative.pipeline.render.doc
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.render.text.measureText
import io.github.clacy44.creative.pipeline.render.textLayer
import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The plate behind an accent word or line: fitted to the set letters, inside the layer's box, clear of the lines around it, and agreed by the fit, the measure and the drawer. */
class AccentPlateRenderTest {
    private val green = Color(0, 255, 0)
    private val plateAccent = TextAccent(AccentLine.LAST, "#000000", AccentTarget.LAST_WORD, null, AccentPlate("#00FF00"))
    private val lineAccent = TextAccent(AccentLine.LAST, "#000000", AccentTarget.LINE, null, AccentPlate("#00FF00"))

    private fun layer(text: String, width: Double, accent: TextAccent, height: Double = 300.0, size: Double = 40.0, fit: TextFit? = null) =
        textLayer("h", text, 40.0, 40.0, width, height, size, family = "Outfit", weight = 800, color = "#000000", fit = fit, lineHeight = 1.05, transform = TextTransform.UPPERCASE)
            .copy(accent = accent)

    private class Drawn(val image: BufferedImage, val layer: Layer.Text, val text: TextMetrics)

    private fun draw(layer: Layer.Text): Drawn {
        val rendered = renderDocument(doc(700, 400, layer, background = "#FFFFFF"), ctx())

        return Drawn(rendered.image, layer, assertNotNull(rendered.metrics.getValue("h").text))
    }

    private fun greens(d: Drawn): List<Pair<Int, Int>> = buildList {
        for (y in 0 until d.image.height) for (x in 0 until d.image.width) if (Color(d.image.getRGB(x, y)) == green) add(x to y)
    }

    @Test
    fun `a last-word plate lies under the word only, with the word's letters in the plate's ink color on it`() {
        val d = draw(layer("Own the climb", 600.0, plateAccent))
        val plate = greens(d)

        assertTrue(plate.size > 500, "plate pixels: ${plate.size}")
        assertTrue(plate.maxOf { it.first } - plate.minOf { it.first } < 300, "the plate is the word's, not the line's")
        assertEquals(0, d.text.plateLeftOut)
        val inside = (plate.minOf { it.first }..plate.maxOf { it.first }).sumOf { x -> (plate.minOf { it.second }..plate.maxOf { it.second }).count { y -> Color(d.image.getRGB(x, y)).red < 40 && Color(d.image.getRGB(x, y)).green < 40 } }
        assertTrue(inside > 200, "the word's letters on the plate: $inside px")
    }

    @Test
    fun `unplated lines stay flush with the column and a plate that starts its line has its outer edge on the column`() {
        val d = draw(layer("Own the\nclimb", 600.0, plateAccent))
        val plate = greens(d)
        var firstInk = Int.MAX_VALUE

        for (y in 40..80) for (x in 0 until 200) if (Color(d.image.getRGB(x, y)).red < 60 && Color(d.image.getRGB(x, y)).green < 60) firstInk = minOf(firstInk, x)

        // The plate starts at the first letter's ink, a side bearing (about 2 px) in from the column line, as the pad takes the rest.
        assertEquals(40.0, plate.minOf { it.first }.toDouble(), 4.0, "the plate's outer edge is on the column line")
        assertTrue(firstInk <= 40 + 4, "the first line is not moved in: its ink starts at $firstInk")
    }

    @Test
    fun `a line accent on a text of one line draws no plate and moves nothing in`() {
        val d = draw(layer("Own the climb", 600.0, lineAccent))
        var firstInk = Int.MAX_VALUE

        for (y in 40..90) for (x in 0 until 200) if (Color(d.image.getRGB(x, y)).red < 60) firstInk = minOf(firstInk, x)

        assertEquals(0, greens(d).size)
        assertEquals(1, d.text.lines)
        assertTrue(firstInk <= 40 + 4, "ink starts at $firstInk")
    }

    @Test
    fun `accented capitals of es-MX never put the plate within 8 hundredths of an em of the line above, nor out of the layer's box`() {
        val text = "Ángel íntimo\nsúper ópticas últimas"
        val d = draw(layer(text, 330.0, plateAccent, height = 120.0, size = 34.0))
        val plate = greens(d)
        val size = d.text.fontSize

        assertTrue(d.text.lines >= 2, "lines: ${d.text.lines}")

        if (plate.isNotEmpty()) {
            val above = d.text.baselines[d.text.lines - 2]
            assertTrue(plate.minOf { it.second } >= above + 0.08 * size - 1.0, "plate top ${plate.minOf { it.second }} against the line above at $above")
            assertTrue(plate.maxOf { it.second } <= 40.0 + 120.0 + 0.5, "the plate stays in the layer's box")
        } else
            assertTrue(d.text.plateLeftOut > 0, "no plate and no note")
    }

    @Test
    fun `a word in the script face is drawn on a plate inside its line's band, or the plate is left out with its note`() {
        val script = plateAccent.copy(font = FontRef("Kaushan Script", 400))
        val d = draw(layer("Own the\nclimb", 330.0, script, height = 100.0, size = 40.0))
        val plate = greens(d)

        if (plate.isNotEmpty()) {
            val above = d.text.baselines[d.text.lines - 2]
            assertTrue(plate.minOf { it.second } >= above + 0.08 * d.text.fontSize - 1.0, "plate top against the line above")
            assertTrue(plate.maxOf { it.second } <= 40.0 + 100.0 + 0.5, "the plate stays in the layer's box")
        } else
            assertTrue(d.text.plateLeftOut > 0, "no plate and no note")
    }

    @Test
    fun `the fit, the measure and the drawer agree on the lines and the size of a plated headline at every column width`() {
        for (width in 120..600 step 40) {
            val fit = TextFit(14.0, 46.0, 4)
            val d = draw(layer("Own the climb now", width.toDouble(), plateAccent, height = 260.0, size = 46.0, fit = fit))
            val extent = measureText("Own the climb now", FontRef("Outfit", 800), d.text.fontSize, width.toDouble(), ctx(), 1.05, 0.0, 4, TextTransform.UPPERCASE, plateAccent)

            if (!d.text.overflow) {
                assertEquals(d.text.lines, extent?.lines, "lines at width $width")
                assertTrue(extent!!.width <= width + 0.01, "the measure stays inside the column at width $width")
            }
        }
    }
}
