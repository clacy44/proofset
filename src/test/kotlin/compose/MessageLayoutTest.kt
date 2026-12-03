package io.github.clacy44.creative.compose

import io.github.clacy44.creative.model.loadBrandKit
import java.awt.font.FontRenderContext
import java.awt.font.TextLayout
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

private val font = loadBrandKit(Path.of("brand/brand.json")).font
private const val SHORT_MESSAGE = "Hi"
private val longMessage = "word ".repeat(30).trim()

private fun lineHeight(fitted: FittedMessage) = fitted.height / fitted.lines.size

class MessageLayoutTest {
    @Test
    fun `a short message fits on one line at the largest size`() {
        val fitted = fitMessage(SHORT_MESSAGE, font, 1000f, 80f, 40f)
        val layout = TextLayout(SHORT_MESSAGE, font.deriveFont(80f), FontRenderContext(null, true, true))
        assertEquals(1, fitted.lines.size)
        assertEquals(layout.ascent + layout.descent + layout.leading, fitted.height)
    }

    @Test
    fun `a long message wraps onto several lines`() {
        assertTrue(fitMessage("word ".repeat(10).trim(), font, 800f, 40f, 40f).lines.size > 1)
    }

    @Test
    fun `a very long message gets a smaller font than a short one`() {
        val short = fitMessage(SHORT_MESSAGE, font, 800f, 80f, 20f)
        val long = fitMessage(longMessage, font, 800f, 80f, 20f)
        assertTrue(lineHeight(long) < lineHeight(short))
    }

    @Test
    fun `no line is wider than maxWidth`() {
        assertTrue(fitMessage(longMessage, font, 800f, 80f, 20f).lines.all { it.visibleAdvance <= 800f })
    }

    @Test
    fun `a space at the end of a wrapped line does not count against the width`() {
        val width = TextLayout("word", font.deriveFont(40f), FontRenderContext(null, true, true)).advance + 1f
        assertEquals(2, fitMessage("word word", font, width, 40f, 40f).lines.size)
    }

    @Test
    fun `a word is never split across lines`() {
        val word = "Donaudampfschifffahrtsgesellschaftskapitaensmuetze"
        assertFailsWith<MessageTooLongException> { fitMessage(word, font, 300f, 40f, 40f) }
    }

    @Test
    fun `a message that cannot fit in 4 lines at the smallest size throws`() {
        assertFailsWith<MessageTooLongException> { fitMessage("word ".repeat(200), font, 300f, 80f, 40f) }
    }
}
