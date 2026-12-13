package io.github.clacy44.creative.pipeline.render.text

import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.AccentTarget
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.TextAccent
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.migasolContext
import io.github.clacy44.creative.pipeline.render.migasolTokens
import io.github.clacy44.creative.pipeline.render.testFonts
import io.github.clacy44.creative.pipeline.render.textLayer
import java.awt.Color
import java.awt.font.TextLayout
import java.util.Locale
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val HEADLINE = "Make mornings golden"
private val inter = testFonts.resolve(FontRef("Inter", 800), migasolTokens).font
private val script = testFonts.resolve(FontRef(SCRIPT_FAMILY, 400), migasolTokens).font
private val scriptFace = FontRef(SCRIPT_FAMILY, 400)

private fun accent(target: AccentTarget, font: FontRef?) = TextAccent(AccentLine.LAST, "#FF0000", target, font)

/** One broken text: where a word set in another face is part of its line, measured and drawn by the same breaker. */
class TypeRunLayoutTest {
    @Test
    fun `the first and the last word of a text are what lies between white space, and a text of one word has none`() {
        assertEquals(0..3, accentWordRange(HEADLINE, AccentTarget.FIRST_WORD))
        assertEquals(14..19, accentWordRange(HEADLINE, AccentTarget.LAST_WORD))
        assertEquals(2..2, accentWordRange("  a \n b  c", AccentTarget.FIRST_WORD))
        assertEquals(0..0, accentWordRange("a\nb c", AccentTarget.FIRST_WORD))
        assertEquals(4..4, accentWordRange("a\nb c", AccentTarget.LAST_WORD))
        assertNull(accentWordRange(HEADLINE, AccentTarget.LINE))
        assertNull(accentWordRange("Golden", AccentTarget.LAST_WORD))
        assertNull(accentWordRange("  Golden  ", AccentTarget.FIRST_WORD))
        assertNull(accentWordRange("", AccentTarget.LAST_WORD))
    }

    @Test
    fun `a run in the face of its own line changes nothing, neither the lines nor the widths nor the ink, with tracking too`() {
        for (spacing in listOf(0.0, 0.02, -0.01))
            for (width in listOf(160.0, 330.0, 900.0)) {
                val plain = breakLines(HEADLINE, inter, 44.0, width, spacing, Locale.ROOT)
                val run = WordRun(start = 5, end = 14, font = inter, color = null)
                val same = breakLines(HEADLINE, inter, 44.0, width, spacing, Locale.ROOT, run)
                assertEquals(plain.lines.size, same.lines.size, "lines at $width, tracking $spacing")

                for ((a, b) in plain.lines.zip(same.lines)) {
                    assertEquals(a.width, b.width, 0.01, "width at $width, tracking $spacing")
                    assertEquals(a.layout.bounds.width, b.layout.bounds.width, 0.01, "ink at $width, tracking $spacing")
                }
            }
    }

    @Test
    fun `a word in another face is a part of its line and counts at its own width, as the sum of the two layouts says`() {
        val styled = styledFont(inter, 44.0)
        val own = styledFont(script, 44.0)
        val run = WordRun(start = 14, end = 20, font = script, color = null)
        val laid = breakLines(HEADLINE, inter, 44.0, 2000.0, 0.0, Locale.ROOT, run)
        val sum = TextLayout("Make mornings ", styled, textRenderContext).advance + TextLayout("golden", own, textRenderContext).visibleAdvance
        assertEquals(1, laid.lines.size)
        assertEquals(sum.toDouble(), laid.lines.single().width, 1.0)
        val plainWidth = breakLines(HEADLINE, inter, 44.0, 2000.0, 0.0, Locale.ROOT).lines.single().width
        assertTrue(abs(laid.lines.single().width - plainWidth) > 1.0)
    }

    @Test
    fun `a line is measured as it is drawn, so the extent a column measures is the lines and the width the drawer sets, for each face and each word`() {
        val context = migasolContext(locale = Locale.ROOT)
        val font = FontRef("brand:text", 800)

        for (target in listOf(AccentTarget.FIRST_WORD, AccentTarget.LAST_WORD))
            for (face in listOf(scriptFace, FontRef("brand:display", 800))) {
                for (width in listOf(150.0, 220.0, 300.0, 420.0, 640.0, 1200.0)) {
                    val asked = accent(target, face)
                    val extent = measureText(HEADLINE, font, 48.0, width, context, accent = asked)
                    val layer = textLayer("headline", HEADLINE, 0.0, 0.0, width, 400.0, 48.0, family = "brand:text", weight = 800).copy(accent = asked)
                    val drawn = assertNotNull(measureLayer(layer, context).text)

                    if (extent == null)
                        assertTrue(drawn.overflow, "a word too wide for the column is the one that does not measure ($target, $width)")
                    else {
                        assertEquals(extent.lines, drawn.lines, "lines ($target, $face, $width)")
                        assertEquals(extent.width, drawn.lineWidths.max(), 1e-3, "width ($target, $face, $width)")
                        assertTrue(drawn.lineWidths.all { it <= width + 0.01 }, "no line draws wider than the column ($target, $face, $width)")
                    }
                }
            }
    }

    @Test
    fun `a face that is not registered, or has no glyph for the word, is dropped, and the word keeps the face of its line and its color`() {
        val context = migasolContext(locale = Locale.ROOT)
        assertFalse(accentFaceDropped(HEADLINE, accent(AccentTarget.LAST_WORD, scriptFace), context))
        assertFalse(accentFaceDropped(HEADLINE, accent(AccentTarget.LAST_WORD, null), context))
        assertFalse(accentFaceDropped(HEADLINE, accent(AccentTarget.LINE, scriptFace), context))
        assertTrue(accentFaceDropped("Fresh Привет", accent(AccentTarget.LAST_WORD, scriptFace), context))
        assertFalse(accentFaceDropped("Fresh Привет", accent(AccentTarget.FIRST_WORD, scriptFace), context), "the first word is Latin")
        assertTrue(accentFaceDropped(HEADLINE, accent(AccentTarget.LAST_WORD, FontRef("No Such Family", 400)), context))

        val dropped = assertNotNull(wordRunOf("Fresh Привет", accent(AccentTarget.LAST_WORD, scriptFace), Color.RED, context))
        assertNull(dropped.font)
        assertEquals(Color.RED, dropped.color)
        assertEquals(6, dropped.start)
        assertEquals(12, dropped.end)
        assertNotNull(wordRunOf(HEADLINE, accent(AccentTarget.LAST_WORD, scriptFace), Color.RED, context)?.font)
        assertNull(wordRunOf(HEADLINE, accent(AccentTarget.LINE, scriptFace), Color.RED, context))
    }

    @Test
    fun `the script word is drawn at the script headline scale times its line's size, and the face of the brand's text is drawn at the line's size`() {
        val context = migasolContext(locale = Locale.ROOT)
        val scripted = assertNotNull(wordRunOf(HEADLINE, accent(AccentTarget.LAST_WORD, scriptFace), null, context))
        val texted = assertNotNull(wordRunOf(HEADLINE, accent(AccentTarget.LAST_WORD, FontRef("brand:text", 800)), null, context))
        val colored = assertNotNull(wordRunOf(HEADLINE, accent(AccentTarget.LAST_WORD, null), Color.RED, context))
        assertEquals(SCRIPT_HEADLINE_SCALE, scripted.scale)
        assertEquals(1.0, texted.scale)
        assertEquals(1.0, colored.scale)

        val laid = breakLines(HEADLINE, inter, 44.0, 2000.0, 0.0, Locale.ROOT, scripted)
        val own = styledFont(script, 44.0 * SCRIPT_HEADLINE_SCALE)
        val sum = TextLayout("Make mornings ", styledFont(inter, 44.0), textRenderContext).advance + TextLayout("golden", own, textRenderContext).visibleAdvance
        assertEquals(sum.toDouble(), laid.lines.single().width, 1.0)
    }
}
