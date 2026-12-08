package io.github.clacy44.creative.pipeline.render.text

import io.github.clacy44.creative.pipeline.document.FontRef
import io.github.clacy44.creative.pipeline.model.BrandKit
import io.github.clacy44.creative.pipeline.model.loadBrandKit
import io.github.clacy44.creative.pipeline.render.bundledFonts
import io.github.clacy44.creative.pipeline.render.color.brandTokens
import io.github.clacy44.creative.pipeline.render.migasolTokens
import io.github.clacy44.creative.pipeline.render.testFonts
import java.awt.Font
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val SPANISH = "Aquí empiezan las buenas mañanas"

class FontsTest {
    private val manifest = Json.parseToJsonElement(
        FontsTest::class.java.getResourceAsStream("/fonts/fonts.json")!!.readBytes().decodeToString()
    ).jsonObject["fonts"]!!.jsonArray.map { it.jsonObject }

    @Test
    fun `every manifest entry loads, has its license beside it and is registered`() {
        assertTrue(manifest.size >= 12)
        val families = testFonts.families().associate { it.family to it.weights }
        for (entry in manifest) {
            val file = entry["file"]!!.jsonPrimitive.content
            FontsTest::class.java.getResourceAsStream("/fonts/$file")!!.use { Font.createFont(Font.TRUETYPE_FONT, it) }
            assertNotNull(
                FontsTest::class.java.getResource("/fonts/" + entry["license"]!!.jsonPrimitive.content),
                "license for $file"
            )
            assertTrue(entry["weight"]!!.jsonPrimitive.content.toInt() in families.getValue(entry["family"]!!.jsonPrimitive.content))
        }
    }

    @Test
    fun `the required families and weights are bundled`() {
        val families = testFonts.families().associate { it.family to it.weights }
        assertEquals(listOf(400, 500, 600, 700, 800, 900), families["Inter"])
        assertEquals(listOf(500, 700, 800), families["Outfit"])
        assertTrue(families["Oswald"]!!.containsAll(listOf(500, 600, 700)))
        assertTrue(families["Playfair Display"]!!.containsAll(listOf(400, 700, 900)))
        assertTrue(testFonts.families().all { it.source == "bundled" })
    }

    @Test
    fun `the Spanish sample has no missing glyph in any family`() {
        for (family in testFonts.families()) {
            for (weight in family.weights) {
                val font = testFonts.resolve(FontRef(family.family, weight), migasolTokens)
                assertFalse(font.fallback)
                assertEquals(-1, font.font.canDisplayUpTo(SPANISH), "${family.family} $weight")
            }
        }
    }

    @Test
    fun `the nearest weight is used and a tie goes to the heavier one`() {
        // Outfit has 500, 700 and 800: 400 -> 500, 600 is a tie between 500 and 700 -> 700, 900 -> 800.
        val tokens = migasolTokens
        fun weightOf(w: Int) = testFonts.resolve(FontRef("Outfit", w), tokens).font.fontName
        assertEquals(weightOf(500), weightOf(400))
        assertEquals(weightOf(700), weightOf(600))
        assertEquals(weightOf(800), weightOf(900))
        assertNotEquals(weightOf(700), weightOf(500))
    }

    @Test
    fun `an unknown family falls back to Inter and says so`() {
        val resolved = testFonts.resolve(FontRef("Comic Nope", 700), migasolTokens)
        assertTrue(resolved.fallback)
        assertEquals(testFonts.resolve(FontRef("Inter", 700), migasolTokens).font.fontName, resolved.font.fontName)
    }

    @Test
    fun `brand typography tokens resolve to the brand family with the weight asked for`() {
        val display = testFonts.resolve(FontRef("brand:display", 800), migasolTokens)
        assertFalse(display.fallback)
        assertEquals(testFonts.resolve(FontRef("Outfit", 800), migasolTokens).font.fontName, display.font.fontName)
    }

    @Test
    fun `a brand without typography registers its own font as the family brand`() {
        val kit = loadBrandKit(
            Path.of("examples/larkwell/brand.json")
        )
        val plain = BrandKit(kit.brand.copy(typography = null), kit.logo, kit.font, kit.textColor, kit.accentColor)
        val tokens = brandTokens(plain)
        val registry = bundledFonts()
        assertTrue(registry.resolve(FontRef("brand:display", 800), tokens).fallback) // not registered yet
        registry.registerBrandFont(plain)
        val resolved = registry.resolve(FontRef("brand:display", 800), tokens)
        assertFalse(resolved.fallback)
        assertEquals(plain.font.fontName, resolved.font.fontName)
        assertEquals("brand", registry.families().first { it.family == "brand" }.source)
    }
}
