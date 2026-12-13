package io.github.clacy44.creative.pipeline.document

import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.AccentTarget
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.TextAccent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val sampleText: String =
    TextAccentDocumentTest::class.java.getResource("/documents/b5-migasol-social-square-es-mx.json")!!.readText()

private fun headline(accent: TextAccent?) =
    Layer.Text(
        id = "headline",
        name = "Headline",
        x = 0.0,
        y = 0.0,
        width = 100.0,
        height = 40.0,
        text = "Make mornings golden",
        font = FontRef("Inter"),
        fontSize = 20.0,
        color = "#112233",
        accent = accent
    )

private fun docOf(layer: Layer) = CreativeDocument(
    artboard = Artboard(1080, 1080, null, Insets(10.0, 10.0, 10.0, 10.0)),
    layers = listOf(layer)
)

class TextAccentDocumentTest {
    @Test
    fun `the B5 document carries no accent key, and encodes to a text that decodes to the same document`() {
        val first = decodeDocument(sampleText)
        val encoded = encodeDocument(first)
        assertFalse("\"accent\":" in encoded, "an accent key in a document without an accent")
        assertFalse("accentFaceDropped" in encoded, "the origin's new key is never written when it is false")
        assertFalse("\"target\"" in encoded)
        assertEquals(first, decodeDocument(encoded))
        assertTrue(first.layers.filterIsInstance<Layer.Text>().all { it.accent == null })
    }

    @Test
    fun `a layer with an accent writes its line and color, and reads back equal`() {
        val doc = docOf(headline(TextAccent(AccentLine.LAST, "brand:accent")))
        val encoded = encodeDocument(doc)
        assertTrue(
            "\"accent\":{\"line\":\"last\",\"color\":\"brand:accent\"}" in encoded.replace(Regex("\\s"), ""),
            encoded
        )
        assertEquals(doc, decodeDocument(encoded))
    }

    @Test
    fun `a layer with an accent on the middle line writes the word middle and reads back equal, and the first and last still write their own words`() {
        val doc = docOf(headline(TextAccent(AccentLine.MIDDLE, "brand:accent")))
        val encoded = encodeDocument(doc).replace(Regex("\\s"), "")
        assertTrue("\"accent\":{\"line\":\"middle\",\"color\":\"brand:accent\"}" in encoded, encoded)
        assertEquals(doc, decodeDocument(encodeDocument(doc)))

        for ((line, word) in listOf(AccentLine.FIRST to "first", AccentLine.LAST to "last")) {
            val written = encodeDocument(docOf(headline(TextAccent(line, "#FFE000")))).replace(Regex("\\s"), "")
            assertTrue("\"accent\":{\"line\":\"" + word + "\",\"color\":\"#FFE000\"}" in written, written)
        }
    }

    @Test
    fun `a line accent never writes its target or a font, and a word accent writes its target and its face and reads back equal`() {
        val line = encodeDocument(docOf(headline(TextAccent(AccentLine.LAST, "brand:accent", AccentTarget.LINE, null)))).replace(Regex("\\s"), "")
        assertTrue("\"accent\":{\"line\":\"last\",\"color\":\"brand:accent\"}" in line, line)
        val plainWord = docOf(headline(TextAccent(AccentLine.LAST, "brand:accent", AccentTarget.LAST_WORD)))
        assertTrue("\"accent\":{\"line\":\"last\",\"color\":\"brand:accent\",\"target\":\"lastWord\"}" in encodeDocument(plainWord).replace(Regex("\\s"), ""))
        assertEquals(plainWord, decodeDocument(encodeDocument(plainWord)))
        val faced = docOf(headline(TextAccent(AccentLine.FIRST, "#FFE000", AccentTarget.FIRST_WORD, FontRef("Kaushan Script", 400))))
        val written = encodeDocument(faced).replace(Regex("\\s"), "")
        assertTrue("\"target\":\"firstWord\"" in written, written)
        assertTrue("\"font\":{\"family\":\"KaushanScript\"" in written, written)
        assertEquals(faced, decodeDocument(encodeDocument(faced)))
        assertEquals(emptyList(), validateDocument(faced))
    }

    @Test
    fun `an accent color that is not a color is named with the layer, and a good one is not`() {
        val bad = validateDocument(docOf(headline(TextAccent(AccentLine.FIRST, "red"))))
        assertTrue(
            bad.any { it == "layer \"headline\" accent: color \"red\" must be #RRGGBB, #RRGGBBAA or brand:primary, secondary, accent, surface, ink, onPrimary or onAccent" },
            "problems: " + bad
        )
        assertEquals(emptyList(), validateDocument(docOf(headline(TextAccent(AccentLine.FIRST, "#FFE000")))))
    }
}
