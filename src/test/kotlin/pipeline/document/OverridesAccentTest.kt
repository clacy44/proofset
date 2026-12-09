package io.github.clacy44.creative.pipeline.document

import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.TextAccent
import io.github.clacy44.creative.pipeline.render.migasolContext
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.render.rgbAt
import java.awt.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The accent of a headline follows the rules that every other property follows when a document is made again: by name,
 * in the same design and in a switch.
 */
class OverridesAccentTest {
    private val artboard = Artboard(340, 480, "#FFFFFF", Insets(0.0, 0.0, 0.0, 0.0))
    private val red = TextAccent(AccentLine.LAST, "#FF0000")

    private fun origin(templateId: String) = Origin(templateId, "social-square", "p", "en")

    private fun headline(
        text: String = "Make mornings golden",
        accent: TextAccent? = null,
        overrides: Set<String> = emptySet()
    ) = Layer.Text(
        id = "headline",
        name = "headline",
        slot = "headline",
        x = 20.0,
        y = 20.0,
        width = 300.0,
        height = 420.0,
        text = text,
        font = FontRef("Inter", 800),
        fontSize = 64.0,
        color = "#000000",
        accent = accent,
        overrides = overrides
    )

    private fun document(templateId: String, layer: Layer.Text, removed: Set<String> = emptySet()) =
        CreativeDocument(
            artboard = artboard,
            layers = listOf(layer),
            origin = origin(templateId),
            removedSlots = removed,
            revision = 2
        )

    private fun CreativeDocument.headline() = layers.single { it.id == "headline" } as Layer.Text

    private fun isRed(c: Color) = c.red > 150 && c.green < 80 && c.blue < 80

    @Test
    fun `an edited headline keeps its new words and the accent the design gives, and the last line of the new words is the one drawn in the accent color`() {
        val current = document("design-a", headline(text = "New words for the morning", overrides = setOf("text")))
        val merged = mergeRebuild(document("design-a", headline(accent = red)), current)
        assertEquals("New words for the morning", merged.headline().text)
        assertEquals(red, merged.headline().accent)
        val rendered = renderDocument(merged, migasolContext())
        val text = rendered.metrics.getValue("headline").text!!
        assertTrue(text.lines >= 2, "lines: " + text.lines)

        fun redIn(line: Int): Int {
            var count = 0
            val top = (text.baselines[line] - 0.7 * text.fontSize).toInt()

            for (y in top..text.baselines[line].toInt()) for (x in 20 until 320) if (isRed(rendered.image.rgbAt(x, y))) count++

            return count
        }

        assertTrue(redIn(text.lines - 1) > 50, "red pixels in the last line of the new words")
        assertEquals(0, redIn(0), "red pixels in the first line")
    }

    @Test
    fun `an accent that the person removed is recorded as an override and stays removed when the same design is made again`() {
        val saved = document("design-a", headline(accent = red))
        val edited = saved.copy(layers = listOf(headline(accent = null)))
        val tracked = trackOverrides(saved, edited)
        assertTrue("accent" in tracked.headline().overrides, tracked.headline().overrides.toString())
        assertNull(tracked.headline().accent)
        val merged = mergeRebuild(document("design-a", headline(accent = red)), tracked)
        assertNull(merged.headline().accent)
        assertTrue("accent" in merged.headline().overrides)
    }

    @Test
    fun `a person's accent is recorded as an override and kept by the same design, and a recolor is the same`() {
        val saved = document("design-a", headline())
        val tracked = trackOverrides(
            saved,
            saved.copy(layers = listOf(headline(accent = TextAccent(AccentLine.FIRST, "brand:accent"))))
        )
        assertTrue("accent" in tracked.headline().overrides)
        val merged = mergeRebuild(document("design-a", headline()), tracked)
        assertEquals(TextAccent(AccentLine.FIRST, "brand:accent"), merged.headline().accent)
    }

    @Test
    fun `a switch to another design takes that design's accent choice and keeps the words, in both directions`() {
        val current = document(
            "design-a",
            headline(text = "Edited words", accent = red, overrides = setOf("text", "accent"))
        )
        val toPlain = mergeRebuild(document("design-b", headline()), current)
        assertNull(toPlain.headline().accent)
        assertEquals("Edited words", toPlain.headline().text)
        val currentPlain = document("design-a", headline(text = "Edited words", overrides = setOf("text")))
        val toAccented = mergeRebuild(document("design-b", headline(accent = red)), currentPlain)
        assertEquals(red, toAccented.headline().accent)
        assertEquals("Edited words", toAccented.headline().text)
    }

    @Test
    fun `a switch that keeps every override carries the person's removal of the accent, and carries their accent too`() {
        val removed = document("design-a", headline(overrides = setOf("accent")))
        val kept = mergeRebuild(document("design-b", headline(accent = red)), removed, keepAll = true)
        assertNull(kept.headline().accent)
        val own = document(
            "design-a",
            headline(accent = TextAccent(AccentLine.FIRST, "#00AA00"), overrides = setOf("accent"))
        )
        val carried = mergeRebuild(document("design-b", headline(accent = red)), own, keepAll = true)
        assertEquals(TextAccent(AccentLine.FIRST, "#00AA00"), carried.headline().accent)
        val dropped = mergeRebuild(document("design-b", headline(accent = red)), removed)
        assertEquals(red, dropped.headline().accent)
    }
}
