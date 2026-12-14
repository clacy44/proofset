package io.github.clacy44.creative.studio.font.inspect

import io.github.clacy44.creative.pipeline.render.text.bundledFonts
import io.github.clacy44.creative.studio.font.NameEntry
import io.github.clacy44.creative.studio.font.VARIABLE_FONT_SENTENCE
import io.github.clacy44.creative.studio.font.bundledBytes
import io.github.clacy44.creative.studio.font.syntheticFont
import io.github.clacy44.creative.studio.font.tableOf
import io.github.clacy44.creative.studio.font.windowsNames
import io.github.clacy44.creative.studio.font.withLocaLength
import io.github.clacy44.creative.studio.font.withTag
import io.github.clacy44.creative.studio.font.withU16
import io.github.clacy44.creative.studio.font.withU32
import io.github.clacy44.creative.studio.font.withWeight
import io.ktor.http.HttpStatusCode
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

private const val ONLY_TRUETYPE = "Only TrueType font files (.ttf) can be added."
private const val UNREADABLE = "That font file could not be read; it may be damaged or incomplete."

class FontFileCheckTest {

    private fun refusal(bytes: ByteArray): FontRefusal = assertFailsWith<FontRefusal> { checkFontFile(bytes) }

    private fun assertRefused(bytes: ByteArray, reason: String, status: HttpStatusCode, sentence: String) {
        val refused = refusal(bytes)
        assertEquals(Triple(reason, status, sentence), Triple(refused.reason, refused.status, refused.sentence))
    }

    private fun header(tag: String) = tag.toByteArray(Charsets.ISO_8859_1) + ByteArray(8)

    @Test
    fun `a bundled file gives the family, the weight and no italic its own tables say`() {
        assertEquals(FontFace("Inter", 700, false), checkFontFile(bundledBytes("Inter", 700)))
    }

    @Test
    fun `every bundled file passes, as the face its manifest names`() {
        val faces = bundledFonts().families().flatMap { info -> info.weights.map { info.family to it } }
        assertEquals(16, faces.size)

        for ((family, weight) in faces)
            assertEquals(FontFace(family, weight, false), checkFontFile(bundledBytes(family, weight)), "$family $weight")
    }

    @Test
    fun `a file that says true instead of the TrueType version is taken`() {
        assertEquals("Inter", checkFontFile(bundledBytes("Inter", 400).withU32(0, 0x74727565L)).family)
    }

    @Test
    fun `a file with no bytes, or too few to hold a header, is not a TrueType file`() {
        assertRefused(ByteArray(0), "empty", HttpStatusCode.UnsupportedMediaType, "That file is empty.")
        assertRefused(ByteArray(11), "too_short", HttpStatusCode.UnsupportedMediaType, ONLY_TRUETYPE)
    }

    @Test
    fun `random bytes are not a TrueType file`() {
        val noise = ByteArray(4096).also { Random(7).nextBytes(it) }.also { it[0] = 0x42 }
        assertRefused(noise, "not_truetype", HttpStatusCode.UnsupportedMediaType, ONLY_TRUETYPE)
    }

    @Test
    fun `PostScript outlines, collections and web fonts are each refused with their own sentence`() {
        assertRefused(
            header("OTTO"),
            "postscript_outlines",
            HttpStatusCode.UnsupportedMediaType,
            "This font has PostScript outlines (an OpenType .otf file). The studio adds TrueType outlines only for now: add the font's .ttf file."
        )
        assertRefused(
            header("ttcf"),
            "collection",
            HttpStatusCode.UnsupportedMediaType,
            "This file holds several fonts (a font collection). Add one .ttf file for each weight."
        )

        for (tag in listOf("wOFF", "wOF2"))
            assertRefused(
                header(tag),
                "web_font",
                HttpStatusCode.UnsupportedMediaType,
                "This is a web font (WOFF). Add the font's .ttf file instead."
            )
    }

    @Test
    fun `a TrueType file with a CFF table is refused as PostScript outlines`() {
        val refused = refusal(bundledBytes("Inter", 400).withTag("glyf", "CFF "))
        assertEquals("postscript_outlines", refused.reason)
    }

    @Test
    fun `a variable font is refused with the sentence that says what to add instead`() {
        val sentence = VARIABLE_FONT_SENTENCE

        for (tag in listOf("fvar", "gvar"))
            assertRefused(bundledBytes("Inter", 400).withTag("post", tag), "variable_font", HttpStatusCode.UnprocessableEntity, sentence)
    }

    @Test
    fun `an italic font is refused whether the OS 2 table or the head table says so`() {
        val inter = bundledBytes("Inter", 400)
        val sentence = "This is an italic font. The studio does not add italic fonts yet: add the upright file."
        val bySelection = inter.withU16(inter.tableOf("OS/2").offset + 62, 1)
        val byStyle = inter.withU16(inter.tableOf("head").offset + 44, 2)
        assertRefused(bySelection, "italic", HttpStatusCode.UnprocessableEntity, sentence)
        assertRefused(byStyle, "italic", HttpStatusCode.UnprocessableEntity, sentence)
    }

    @Test
    fun `a weight outside 1 to 1000 is refused, and 1 and 1000 are taken`() {
        val inter = bundledBytes("Inter", 400)

        for (weight in listOf(0, 1001))
            assertRefused(
                inter.withWeight(weight),
                "weight",
                HttpStatusCode.UnprocessableEntity,
                "The font file says its weight is $weight; a weight from 1 to 1000 is needed."
            )

        assertEquals(1, checkFontFile(inter.withWeight(1)).weight)
        assertEquals(1000, checkFontFile(inter.withWeight(1000)).weight)
    }

    @Test
    fun `a table directory that is empty, too long, cut short or repeats a table is refused as damaged`() {
        val inter = bundledBytes("Inter", 400)
        assertRefused(inter.withU16(4, 0), "table_count", HttpStatusCode.UnprocessableEntity, UNREADABLE)
        assertRefused(inter.withU16(4, 65), "table_count", HttpStatusCode.UnprocessableEntity, UNREADABLE)
        assertRefused(inter.copyOf(40), "directory_cut", HttpStatusCode.UnprocessableEntity, UNREADABLE)
        assertRefused(inter.withTag("hmtx", "head"), "table_twice", HttpStatusCode.UnprocessableEntity, UNREADABLE)
    }

    @Test
    fun `a table that runs past the end of the file is refused, even when its offset and length would overflow a 32-bit sum`() {
        val inter = bundledBytes("Inter", 400)
        val entry = inter.tableOf("glyf").entry
        assertRefused(inter.withU32(entry + 12, inter.size.toLong()), "table_outside", HttpStatusCode.UnprocessableEntity, UNREADABLE)
        assertRefused(
            inter.withU32(entry + 8, 0xFFFFFFF0L).withU32(entry + 12, 0x20L),
            "table_outside",
            HttpStatusCode.UnprocessableEntity,
            UNREADABLE
        )
        assertRefused(inter.withU32(entry + 12, 0xFFFFFFFFL), "table_outside", HttpStatusCode.UnprocessableEntity, UNREADABLE)
    }

    @Test
    fun `a file cut in half is refused as damaged`() {
        val inter = bundledBytes("Inter", 700)
        assertRefused(inter.copyOf(inter.size / 2), "table_outside", HttpStatusCode.UnprocessableEntity, UNREADABLE)
    }

    @Test
    fun `a file without one of the ten tables is refused as damaged`() {
        assertRefused(bundledBytes("Inter", 400).withTag("hmtx", "zzzz"), "missing_table", HttpStatusCode.UnprocessableEntity, UNREADABLE)
    }

    @Test
    fun `an OS 2 table shorter than 78 bytes and a head table shorter than 54 are refused as damaged`() {
        val inter = bundledBytes("Inter", 400)
        val os2 = inter.tableOf("OS/2").entry
        val head = inter.tableOf("head").entry
        assertRefused(inter.withU32(os2 + 12, 77L), "table_short", HttpStatusCode.UnprocessableEntity, UNREADABLE)
        assertRefused(inter.withU32(head + 12, 53L), "table_short", HttpStatusCode.UnprocessableEntity, UNREADABLE)
    }

    @Test
    fun `units per em outside 16 to 16384 is refused, and both ends are taken`() {
        val names = windowsNames("Plain")

        for (units in listOf(15, 16385))
            assertRefused(syntheticFont(names, unitsPerEm = units), "units_per_em", HttpStatusCode.UnprocessableEntity, UNREADABLE)

        assertEquals("Plain", checkFontFile(syntheticFont(names, unitsPerEm = 16)).family)
        assertEquals("Plain", checkFontFile(syntheticFont(names, unitsPerEm = 16384)).family)
    }

    @Test
    fun `a file with no family name, or with a name record that points outside its table, is refused`() {
        assertRefused(
            syntheticFont(listOf(NameEntry(3, 1, 4, "Only A Full Name"))),
            "no_family",
            HttpStatusCode.UnprocessableEntity,
            "The font file does not say the name of its family."
        )
        assertRefused(
            syntheticFont(emptyList()),
            "no_family",
            HttpStatusCode.UnprocessableEntity,
            "The font file does not say the name of its family."
        )
        assertRefused(
            syntheticFont(listOf(NameEntry(3, 1, 1, "Whatever"))).let { it.withU16(it.tableOf("name").offset + 6 + 10, 500) },
            "outside_table",
            HttpStatusCode.UnprocessableEntity,
            UNREADABLE
        )
    }

    @Test
    fun `the preferred family name wins over the family name, a Windows record over a Macintosh one, and white space is made plain`() {
        val preferred = syntheticFont(listOf(NameEntry(3, 1, 1, "Fable Sans Bold"), NameEntry(3, 1, 16, "Fable Sans")))
        assertEquals("Fable Sans", checkFontFile(preferred).family)

        val both = syntheticFont(listOf(NameEntry(1, 0, 1, "Mac Name"), NameEntry(3, 1, 1, "  Fable \u00A0  Sans\t")))
        assertEquals("Fable Sans", checkFontFile(both).family)

        assertEquals("Mac Name", checkFontFile(syntheticFont(listOf(NameEntry(1, 0, 1, "Mac Name"), NameEntry(3, 1, 16, "   ")))).family)
    }

    @Test
    fun `a family name of 64 characters is taken and one of 65 is refused`() {
        assertEquals("a".repeat(64), checkFontFile(syntheticFont(windowsNames("a".repeat(64)))).family)
        assertRefused(
            syntheticFont(windowsNames("a".repeat(65))),
            "family_length",
            HttpStatusCode.UnprocessableEntity,
            "The font's family name is longer than 64 characters."
        )
    }

    @Test
    fun `a font that holds no glyph, or the one that stands for a missing character, is refused as unreadable`() {
        val maxp = syntheticFont(windowsNames("Plain")).tableOf("maxp").offset + 4

        for (glyphs in listOf(0, 1))
            assertRefused(
                syntheticFont(windowsNames("Plain")).withU16(maxp, glyphs),
                "no_glyphs",
                HttpStatusCode.UnprocessableEntity,
                UNREADABLE
            )

        assertEquals("Plain", checkFontFile(syntheticFont(windowsNames("Plain")).withU16(maxp, 2)).family)

        val inter = bundledBytes("Inter", 400)
        assertRefused(inter.withU16(inter.tableOf("maxp").offset + 4, 1), "no_glyphs", HttpStatusCode.UnprocessableEntity, UNREADABLE)
    }

    @Test
    fun `a glyph count that the loca table does not bear out is refused as no glyphs, with the sentence of a font that has none`() {
        val plain = syntheticFont(windowsNames("Plain"))
        val maxp = plain.tableOf("maxp").offset + 4
        val head = plain.tableOf("head").offset + 50

        assertEquals("Plain", checkFontFile(plain).family)
        assertRefused(plain.withU16(maxp, 3), "no_glyphs", HttpStatusCode.UnprocessableEntity, UNREADABLE)
        assertRefused(plain.withU16(maxp, 65535), "no_glyphs", HttpStatusCode.UnprocessableEntity, UNREADABLE)
        assertRefused(plain.withU16(head, 1), "no_glyphs", HttpStatusCode.UnprocessableEntity, UNREADABLE)
        assertEquals("Plain", checkFontFile(plain.withU16(head, 1).withLocaLength(12)).family)
        assertEquals("Plain", checkFontFile(plain.withU16(maxp, 2).withLocaLength(6)).family)
        assertRefused(plain.withLocaLength(5), "no_glyphs", HttpStatusCode.UnprocessableEntity, UNREADABLE)
    }

    @Test
    fun `a real file whose maxp count is raised above what its loca table holds is refused, and its own count is taken`() {
        val inter = bundledBytes("Inter", 400)
        val maxp = inter.tableOf("maxp").offset + 4
        val own = (inter[maxp].toInt() and 0xFF shl 8) or (inter[maxp + 1].toInt() and 0xFF)

        assertEquals("Inter", checkFontFile(inter.withU16(maxp, own)).family)
        assertRefused(inter.withU16(maxp, 65535), "no_glyphs", HttpStatusCode.UnprocessableEntity, UNREADABLE)
        assertRefused(inter.withU16(maxp, own + 2), "no_glyphs", HttpStatusCode.UnprocessableEntity, UNREADABLE)
        assertRefused(inter.withLocaLength(4), "no_glyphs", HttpStatusCode.UnprocessableEntity, UNREADABLE)
    }

    @Test
    fun `a family name may hold letters, digits, spaces and a few signs, and a character outside them is refused by name`() {
        assertEquals("Mr. O'Neil & Co + 2-up", checkFontFile(syntheticFont(windowsNames("Mr. O'Neil & Co + 2-up"))).family)
        assertEquals("Caf\u00E9 \u65E5\u672C", checkFontFile(syntheticFont(windowsNames("Caf\u00E9 \u65E5\u672C"))).family)

        for (odd in listOf("<", ":", "/", "\"", "\u0000", "_", "\u00D7"))
            assertRefused(
                syntheticFont(windowsNames("Odd${odd}Name")),
                "family_character",
                HttpStatusCode.UnprocessableEntity,
                "The font's family name has a character the studio does not take: \"$odd\"."
            )
    }

    @Test
    fun `at most 512 name records are read, so the 512th may hold the name and the 513th is not looked at`() {
        val blank = { count: Int -> List(count) { NameEntry(3, 1, 16, "   ") } }
        val real = NameEntry(3, 1, 1, "Late Name")

        assertEquals("Late Name", checkFontFile(syntheticFont(blank(511) + real)).family)
        assertRefused(
            syntheticFont(blank(512) + real),
            "no_family",
            HttpStatusCode.UnprocessableEntity,
            "The font file does not say the name of its family."
        )
    }
}
