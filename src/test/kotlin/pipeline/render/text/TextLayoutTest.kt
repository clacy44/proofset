package io.github.clacy44.creative.pipeline.render.text

import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.TextTransform
import io.github.clacy44.creative.pipeline.render.migasolContext
import io.github.clacy44.creative.pipeline.render.migasolTokens
import io.github.clacy44.creative.pipeline.render.testFonts
import java.awt.font.TextAttribute
import java.awt.font.TextLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// The seven cases of the old MessageLayoutTest, against layoutText and fitText.
private val font = testFonts
    .resolve(FontRef("Inter", 600), migasolTokens)
    .font
private const val SHORT_MESSAGE = "Hi"
private val longMessage = "word ".repeat(30).trim()

class TextLayoutTest {
    @Test
    fun `a short message fits on one line at the largest size`() {
        val fitted = assertNotNull(fitText(SHORT_MESSAGE, font, 80.0, 40.0, 1000.0, 4))
        val layout = TextLayout(SHORT_MESSAGE, styledFont(font, 80.0), textRenderContext)
        assertEquals(1, fitted.lines.size)
        assertEquals(80.0, fitted.size)
        assertEquals(layout.visibleAdvance.toDouble(), fitted.lines.single().width, 1e-3)
    }

    @Test
    fun `a long message wraps onto several lines`() {
        assertTrue(assertNotNull(layoutText("word ".repeat(10).trim(), font, 40.0, 800.0)).lines.size > 1)
    }

    @Test
    fun `a very long message gets a smaller font than a short one`() {
        val short = assertNotNull(fitText(SHORT_MESSAGE, font, 80.0, 20.0, 800.0, 4))
        val long = assertNotNull(fitText(longMessage, font, 80.0, 20.0, 800.0, 4))
        assertTrue(long.size < short.size)
    }

    @Test
    fun `no line is wider than maxWidth`() {
        assertTrue(assertNotNull(fitText(longMessage, font, 80.0, 20.0, 800.0, 4)).lines.all { it.width <= 800.0 })
    }

    @Test
    fun `a space at the end of a wrapped line does not count against the width`() {
        val width = TextLayout("word", styledFont(font, 40.0), textRenderContext).advance + 1.0
        assertEquals(2, assertNotNull(layoutText("word word", font, 40.0, width)).lines.size)
    }

    @Test
    fun `a word is never split across lines`() {
        val word = "Donaudampfschifffahrtsgesellschaftskapitaensmuetze"
        assertNull(layoutText(word, font, 40.0, 300.0))
        assertNull(fitText(word, font, 40.0, 40.0, 300.0, 4))
    }

    @Test
    fun `a message that cannot fit in 4 lines at the smallest size gives null`() {
        assertNull(fitText("word ".repeat(200), font, 80.0, 40.0, 300.0, 4))
    }

    @Test
    fun `a forced break and the line limit are honored`() {
        assertEquals(3, assertNotNull(layoutText("one\ntwo\nthree", font, 40.0, 1000.0)).lines.size)
        assertNull(layoutText("one\ntwo\nthree", font, 40.0, 1000.0, maxLines = 2))
    }

    @Test
    fun `measureText applies the transform and reports lines and height`() {
        val ctx = migasolContext()
        val extent = assertNotNull(measureText(
            "hola mundo",
            FontRef("Inter", 700),
            40.0,
            2000.0,
            ctx,
            lineHeight = 1.0,
            transform = TextTransform.UPPERCASE
        ))
        val lower = assertNotNull(
            measureText(
                "hola mundo",
                FontRef("Inter", 700),
                40.0,
                2000.0,
                ctx,
                lineHeight = 1.0
            )
        )
        assertEquals(1, extent.lines)
        assertEquals(40.0, extent.height)
        assertTrue(extent.width > lower.width)
    }

    @Test
    fun `letter spacing widens a line and a trailing space is not counted`() {
        val plain = assertNotNull(layoutText("Spacing", font, 40.0, 2000.0)).lines.single().width
        val spaced = assertNotNull(layoutText("Spacing", font, 40.0, 2000.0, letterSpacing = 0.1)).lines.single().width
        // 7 letters, tracking 0.1 em of 40 px after each but the last: 6 x 4 px.
        assertEquals(plain + 6 * 4.0, spaced, 1.0)
    }

    @Test
    fun `kerning pulls a kerned pair together and ligatures are switched on`() {
        // Java2D applies neither kerning nor ligatures unless asked; the styled font asks.
        val plain = font.deriveFont(60f)
        val styled = styledFont(font, 60.0)

        for (pair in listOf("AVATAR", "To Wa")) {
            val without = TextLayout(pair, plain, textRenderContext).advance
            val with = TextLayout(pair, styled, textRenderContext).advance
            assertTrue(with < without - 1f, "$pair: kerned $with against unkerned $without")
        }

        assertEquals(TextAttribute.KERNING_ON, styled.attributes[TextAttribute.KERNING])
        assertEquals(TextAttribute.LIGATURES_ON, styled.attributes[TextAttribute.LIGATURES])
    }
}
