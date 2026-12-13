package io.github.clacy44.creative.pipeline.check

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.AccentTarget
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.TextAccent
import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.render.color.neededContrast
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.render.doc
import io.github.clacy44.creative.pipeline.render.migasolContext
import io.github.clacy44.creative.pipeline.render.migasolKit
import io.github.clacy44.creative.pipeline.render.shapeLayer
import io.github.clacy44.creative.pipeline.render.solid
import io.github.clacy44.creative.pipeline.render.textLayer
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val ALL_READABLE = "All copy is readable against its background."

private fun headline(text: String, width: Double, accent: TextAccent?) =
    textLayer("headline", text, 20.0, 20.0, width, 260.0, 40.0, weight = 700, color = "#000000").copy(
        slot = "headline",
        accent = accent
    )

private fun onWhite(vararg layers: Layer): CreativeDocument =
    doc(480, 320, shapeLayer("background", ShapeKind.RECT, 0.0, 0.0, 480.0, 320.0, fill = solid("#FFFFFF")), *layers)
        .let { it.copy(artboard = it.artboard.copy(safeArea = Insets(0.0, 0.0, 0.0, 0.0))) }

private fun outcomes(document: CreativeDocument): List<CheckOutcome> = review(document, migasolContext(), migasolKit).of("text_contrast")

private fun one(value: Double) = String.format(Locale.ROOT, "%.1f", value)

class DocumentChecksAccentTest {
    private val words = "Make mornings golden today"

    @Test
    fun `a pale accent line on a three line headline on white is warned about, with the ratio and the limit of the layer's own size`() {
        val document = onWhite(headline(words, 200.0, TextAccent(AccentLine.LAST, "#FFE000")))
        val (rendered, _) = renderPair(document, migasolContext())
        assertTrue(rendered.metrics.getValue("headline").text!!.lines >= 3, "precondition: three lines or more")
        val ratio = contrastRatio(
            resolveColor("#FFE000", migasolContext().tokens),
            resolveColor("#FFFFFF", migasolContext().tokens)
        )
        val needed = neededContrast(40.0, 700)
        assertTrue(ratio < needed)
        val found = outcomes(document)
        assertEquals(1, found.size, "found: " + found)
        assertEquals(Status.WARNING, found.single().status)
        assertEquals("headline", found.single().layerId)
        assertEquals("The accent line of \"headline\" has contrast ${one(ratio)} to 1 against what it sits on and needs ${one(needed)}: change the accent color or remove the accent.", found.single().message)
    }

    @Test
    fun `a dark accent line on the same headline passes, and the review says that all copy is readable`() {
        val found = outcomes(onWhite(headline(words, 200.0, TextAccent(AccentLine.LAST, "#C00000"))))
        assertEquals(1, found.size)
        assertEquals(Status.PASS, found.single().status)
        assertEquals(ALL_READABLE, found.single().message)
    }

    @Test
    fun `a pale accent word is warned about as a word, by the rule a line is held to, and a dark one passes`() {
        val pale = onWhite(headline(words, 400.0, TextAccent(AccentLine.LAST, "#FFE000", AccentTarget.LAST_WORD)))
        val found = outcomes(pale)
        assertEquals(1, found.size, "found: " + found)
        assertEquals(Status.WARNING, found.single().status)
        assertEquals("headline", found.single().layerId)
        assertTrue(found.single().message.startsWith("The accent word of \"headline\" has contrast "), found.single().message)
        assertTrue(found.single().message.endsWith("change the accent color or remove the accent."))
        val dark = outcomes(onWhite(headline(words, 400.0, TextAccent(AccentLine.LAST, "#C00000", AccentTarget.FIRST_WORD))))
        assertEquals(listOf(Status.PASS), dark.map { it.status })
    }

    @Test
    fun `an accent word on a headline of one word is not drawn, so it gives no accent warning`() {
        val found = outcomes(onWhite(headline("Golden", 400.0, TextAccent(AccentLine.LAST, "#FFE000", AccentTarget.LAST_WORD))))
        assertEquals(listOf(Status.PASS), found.map { it.status })
        assertEquals(ALL_READABLE, found.single().message)
    }

    @Test
    fun `an accent that is not drawn because the headline is on one line gives no accent warning`() {
        val document = onWhite(headline("Golden", 400.0, TextAccent(AccentLine.LAST, "#FFE000")))
        val (rendered, _) = renderPair(document, migasolContext())
        assertEquals(1, rendered.metrics.getValue("headline").text!!.lines)
        val found = outcomes(document)
        assertEquals(1, found.size)
        assertEquals(Status.PASS, found.single().status)
        assertEquals(ALL_READABLE, found.single().message)
    }
}
