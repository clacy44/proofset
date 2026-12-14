package io.github.clacy44.creative.pipeline.model

import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.pipeline.render.text.FontFamilyInfo
import io.github.clacy44.creative.pipeline.render.text.brandFamilies
import io.github.clacy44.creative.pipeline.render.text.bundledFonts
import java.awt.Color
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.io.TempDir

private val exampleBrand = Path.of("examples/larkwell/brand.json")

private val goodBrand = Brand("Larkwell", "logo.png", "fonts/Inter-SemiBold.ttf", "#FFFFFF", "#FF7A1A", "bright")

class BrandTest {
    @TempDir
    lateinit var dir: Path

    private fun writeKit(brand: Brand): Path {
        Files.copy(Path.of("examples/larkwell/logo.png"), dir.resolve("logo.png"), StandardCopyOption.REPLACE_EXISTING)
        Files.createDirectories(dir.resolve("fonts"))
        Files.copy(
            Path.of("examples/fonts/Inter-SemiBold.ttf"),
            dir.resolve("fonts/Inter-SemiBold.ttf"),
            StandardCopyOption.REPLACE_EXISTING
        )
        return dir.resolve("brand.json").also { Files.writeString(it, Json.encodeToString(brand)) }
    }

    private fun problemsOf(file: Path) = assertFailsWith<InvalidInputException> { loadBrandKit(file) }.problems

    @Test
    fun `the kit loaded from the text of brand json is the kit the file form loads, and a problem in the text is reported the same way`() {
        val file = writeKit(goodBrand)
        val fromFile = loadBrandKit(file)
        val fromText = loadBrandKit(Files.readString(file), dir)
        assertEquals(fromFile.brand, fromText.brand)
        assertEquals(fromFile.logo.width to fromFile.logo.height, fromText.logo.width to fromText.logo.height)
        assertEquals(fromFile.font.fontName, fromText.font.fontName)
        // The text alone is read: the file beside it is changed afterwards and the text still loads the kit it says.
        val text = Files.readString(file)
        Files.writeString(file, "not json")
        assertEquals("Larkwell", loadBrandKit(text, dir).brand.name)
        writeKit(goodBrand.copy(accentColor = "orange"))
        assertEquals(
            problemsOf(file),
            assertFailsWith<InvalidInputException> { loadBrandKit(Files.readString(file), dir) }.problems
        )
        assertTrue(assertFailsWith<InvalidInputException> { loadBrandKit("{", dir) }.problems.single().isNotBlank())
        // Nothing is written beside brand.json to load it.
        assertEquals(
            listOf("brand.json", "fonts", "logo.png"),
            Files.list(dir).use { s -> s.map { it.fileName.toString() }.sorted().toList() }
        )
    }

    @Test
    fun `the example brand kit has a logo with a size`() {
        val logo = loadBrandKit(exampleBrand).logo
        assertTrue(logo.width > 0 && logo.height > 0)
    }

    @Test
    fun `the example brand kit colors match the file`() {
        val kit = loadBrandKit(exampleBrand)
        assertEquals(Color(0xFFFFFF), kit.textColor)
        assertEquals(Color(0xFF7A1A), kit.accentColor)
    }

    @Test
    fun `the example brand kit uses the default prompt template`() =
        assertEquals(DEFAULT_PROMPT_TEMPLATE, loadBrandKit(exampleBrand).brand.promptTemplate)

    @Test
    fun `a brand file without a promptTemplate gets the default`() {
        val file = writeKit(goodBrand)
        val json = Files.readString(file).replace(Regex(",?\"promptTemplate\":\"[^\"]*\""), "")
        Files.writeString(file, json)
        assertTrue("promptTemplate" !in Files.readString(file))
        assertEquals(DEFAULT_PROMPT_TEMPLATE, loadBrandKit(file).brand.promptTemplate)
    }

    @Test
    fun `a template with an unknown name is rejected naming it`() {
        val problem = problemsOf(writeKit(goodBrand.copy(promptTemplate = "A {mood} photo of {product}"))).single()
        assertEquals("promptTemplate uses {mood}, but only {product}, {description}, {style}, {audience} and {region} are known", problem)
    }

    @Test
    fun `a blank template is rejected`() {
        assertEquals(
            "promptTemplate must not be blank",
            problemsOf(writeKit(goodBrand.copy(promptTemplate = "  "))).single()
        )
    }

    @Test
    fun `parseHexColor accepts upper and lower case`() {
        assertEquals(Color(0xFF7A1A), parseHexColor("#FF7A1A"))
        assertEquals(Color(0xFF7A1A), parseHexColor("#ff7a1a"))
    }

    @Test
    fun `parseHexColor rejects a missing hash`() = assertNull(parseHexColor("FF7A1A"))

    @Test
    fun `parseHexColor rejects the short form`() = assertNull(parseHexColor("#FFF"))

    @Test
    fun `parseHexColor rejects non-hex digits`() = assertNull(parseHexColor("#GGGGGG"))

    @Test
    fun `parseHexColor rejects empty text`() = assertNull(parseHexColor(""))

    @Test
    fun `a bad color and a missing logo are both reported`() {
        val file = writeKit(goodBrand.copy(textColor = "red"))
        Files.delete(dir.resolve("logo.png"))
        val problems = problemsOf(file)
        assertEquals(2, problems.size, problems.toString())
        assertTrue(problems.any { "textColor" in it })
        assertTrue(problems.any { "logo" in it })
    }

    @Test
    fun `a logo path that is illegal on every system is rejected`() {
        val file = writeKit(goodBrand.copy(logo = "a\u0000b.png"))
        assertTrue(problemsOf(file).single().startsWith("logo"))
    }

    @Test
    fun `a missing brand file is rejected naming the path`() {
        val file = dir.resolve("missing.json")
        assertTrue(file.toString() in problemsOf(file).single())
    }

    @Test
    fun `invalid JSON is rejected as one short line`() {
        val file = dir.resolve("brand.json").also { Files.writeString(it, "{") }
        val problem = problemsOf(file).single()
        assertTrue(problem.startsWith("not valid JSON: "), problem)
        assertTrue('\n' !in problem, problem)
        assertTrue("JSON input" !in problem && "builder" !in problem, problem)
    }

    @Test
    fun `the exception message has the heading and an indented line per problem`() {
        val file = dir.resolve("brand.json").also { Files.writeString(it, "{") }
        val message = assertFailsWith<InvalidInputException> { loadBrandKit(file) }.message.orEmpty()
        assertTrue(message.startsWith("The brand kit is invalid:\n  - not valid JSON: "), message)
    }

    @Test
    fun `a logo that is not an image is rejected`() {
        val file = writeKit(goodBrand)
        Files.writeString(dir.resolve("logo.png"), "not an image")
        assertTrue(problemsOf(file).single().startsWith("logo"))
    }

    @Test
    fun `a font that is not TrueType is rejected`() {
        val file = writeKit(goodBrand)
        Files.writeString(dir.resolve("fonts/Inter-SemiBold.ttf"), "not a font")
        assertTrue(problemsOf(file).single().startsWith("font"))
    }

    @Test
    fun `a blank name is rejected`() {
        assertTrue(problemsOf(writeKit(goodBrand.copy(name = " "))).single().startsWith("name"))
    }

    @Test
    fun `a blank prohibited word is rejected`() {
        assertTrue(
            problemsOf(writeKit(goodBrand.copy(prohibitedWords = listOf("free", " "))))
                .single()
                .startsWith("prohibitedWords")
        )
    }

    @Test
    fun `a blank prohibited word in a locale list is rejected`() {
        val brand = goodBrand.copy(prohibitedWordsByLocale = mapOf("es-MX" to listOf("")))
        assertTrue(problemsOf(writeKit(brand)).single().startsWith("prohibitedWordsByLocale"))
    }

    @Test
    fun `the example brand kits carry the colors, typography, template and ad copy the examples describe`() {
        val migasol = loadBrandKit(Path.of("examples/migasol/brand.json")).brand
        assertEquals(BrandColors("#49271A", "#B15219", "#FDF2E2", "#49271A", "#49271A"), migasol.colors)
        assertEquals(Typography(FontRef("Outfit", 800), FontRef("Outfit", 500)), migasol.typography)
        assertEquals("arch", migasol.template)
        assertEquals(AdCopy("Encuentra tu tienda", "MigaSol es una marca ficticia creada para esta demostración."), migasol.adCopy["es-MX"])
        val larkwell = loadBrandKit(exampleBrand).brand
        assertEquals(BrandColors("#0C3B49", "#1F6F78", "#F3EFE7", "#0C3B49", "#0C3B49"), larkwell.colors)
        assertEquals("diagonal", larkwell.template)
        assertEquals(AdCopy("Shop now", "Larkwell is a fictional brand."), larkwell.adCopy["en"])
        assertEquals(setOf("en", "es-MX"), larkwell.adCopy.keys)
    }

    @Test
    fun `a brand file with none of the new fields keeps the defaults`() {
        val brand = loadBrandKit(writeKit(goodBrand))
        assertNull(brand.brand.colors)
        assertNull(brand.brand.typography)
        assertEquals("diagonal", brand.brand.template)
        assertEquals(emptyList(), brand.brand.formats)
        assertEquals(emptyMap(), brand.brand.adCopy)
        assertEquals(emptyMap(), brand.logos)
    }

    @Test
    fun `a palette color that is not #RRGGBB is rejected naming it`() {
        val colors = BrandColors("#5A2A12", "orange", "#FBF1DE", "#3B1A0A", "#3B1A0AFF")
        assertEquals(
            listOf(
                "colors.secondary must be #RRGGBB, but is \"orange\"",
                "colors.onAccent must be #RRGGBB, but is \"#3B1A0AFF\""
            ),
            problemsOf(writeKit(goodBrand.copy(colors = colors)))
        )
    }

    @Test
    fun `a logo variant is loaded beside brand_json, and one that cannot be read is rejected naming it`() {
        val file = writeKit(goodBrand.copy(logos = mapOf("mark" to "logo.png")))
        val kit = loadBrandKit(file)
        assertEquals(setOf(LogoVariant.MARK), kit.logos.keys)
        assertTrue(kit.logos.getValue(LogoVariant.MARK).width > 0)
        val problem = problemsOf(writeKit(goodBrand.copy(logos = mapOf("light" to "nope.png")))).single()
        assertTrue(problem.startsWith("logos[\"light\"] \"nope.png\" is missing or not a readable image"), problem)
    }

    @Test
    fun `a logo variant name that is not a variant is rejected`() {
        val problem = problemsOf(writeKit(goodBrand.copy(logos = mapOf("primary" to "logo.png")))).single()
        assertTrue(problem.startsWith("logos[\"primary\"] is not a logo variant; use secondary, mark, light, dark"), problem)
    }

    @Test
    fun `a blank call to action or legal line is rejected, and a missing one is not`() {
        val blank = goodBrand.copy(
            adCopy = mapOf("en" to AdCopy("  ", "Larkwell is fictional."), "es-MX" to AdCopy(null, ""))
        )
        assertEquals(
            listOf("adCopy[en].cta must not be blank", "adCopy[es-MX].legal must not be blank"),
            problemsOf(writeKit(blank))
        )
        val partial = goodBrand.copy(
            adCopy = mapOf("en" to AdCopy(cta = "Shop now"), "es-MX" to AdCopy(legal = "Ficticia."))
        )
        assertEquals(partial.adCopy, loadBrandKit(writeKit(partial)).brand.adCopy)
    }

    @Test
    fun `a malformed formats token is rejected and ids, sizes and all are accepted`() {
        val problems = problemsOf(writeKit(goodBrand.copy(formats = listOf("Story", "600*300", "5x5"))))
        assertEquals(3, problems.size, problems.toString())
        assertTrue(problems[0].startsWith("formats: \"Story\" is not a format id or WIDTHxHEIGHT"), problems[0])
        assertTrue(problems[1].startsWith("formats: \"600*300\" is not a format id"), problems[1])
        assertTrue("16 to 4096" in problems[2], problems[2])
        val fine = goodBrand.copy(formats = listOf("story", "leaderboard", "600x300"))
        assertEquals(fine.formats, loadBrandKit(writeKit(fine)).brand.formats)
        assertEquals(listOf("all"), loadBrandKit(writeKit(goodBrand.copy(formats = listOf("all")))).brand.formats)
    }

    @Test
    fun `unknown keys are still rejected`() {
        val file = writeKit(goodBrand)
        Files.writeString(file, Files.readString(file).replace("{", "{\"colors\":{},", ignoreCase = false))
        assertTrue(problemsOf(file).single().startsWith("not valid JSON"))
    }

    @Test
    fun `a typography family that is not bundled is rejected, listing the families`() {
        val brand = goodBrand.copy(typography = Typography(FontRef("Comic Sans", 400), FontRef("Outfit", 500)))
        val problem = problemsOf(writeKit(brand)).single()
        assertEquals("typography.display family \"Comic Sans\" is not one of the fonts this brand kit can use; use one of Inter, Outfit, Oswald, Playfair Display", problem)
    }

    @Test
    fun `the bundled script face is not a face a brand may name, and the message lists the four that it may`() {
        val brand = goodBrand.copy(typography = Typography(FontRef("Kaushan Script", 400), FontRef("Outfit", 500)))
        val problem = problemsOf(writeKit(brand)).single()
        assertEquals("typography.display family \"Kaushan Script\" is not one of the fonts this brand kit can use; use one of Inter, Outfit, Oswald, Playfair Display", problem)
    }

    @Test
    fun `a typography weight the family does not have is rejected, listing the weights`() {
        val brand = goodBrand.copy(typography = Typography(FontRef("Outfit", 800), FontRef("Outfit", 450)))
        val problem = problemsOf(writeKit(brand)).single()
        assertTrue(problem.startsWith("typography.text weight 450 is not available in Outfit; use one of "), problem)
        assertTrue("500, 700, 800" in problem, problem)
    }

    @Test
    fun `typography that names bundled families and their weights loads, whatever the case of the family`() {
        val brand = goodBrand.copy(typography = Typography(FontRef("outfit", 800), FontRef("Inter", 400)))
        assertEquals(brand.typography, loadBrandKit(writeKit(brand)).brand.typography)
    }

    @Test
    fun `typography may name a family that is given besides the bundled ones, with the weights it has`() {
        val given = bundledFonts().brandFamilies() + FontFamilyInfo("Fable Sans", listOf(400, 700), "kit")
        val named = goodBrand.copy(typography = Typography(FontRef("fable sans", 700), FontRef("Inter", 400)))
        val file = writeKit(named)
        assertEquals(named.typography, loadBrandKit(Files.readString(file), dir, given).brand.typography)
        // Without the family the same text is refused, and a weight the given family does not have is refused with its weights.
        val problems = assertFailsWith<InvalidInputException> { loadBrandKit(Files.readString(file), dir) }.problems
        assertTrue(problems.single().contains("fable sans"))
        val weight = writeKit(goodBrand.copy(typography = Typography(FontRef("Fable Sans", 500), FontRef("Inter", 400))))
        val problem = assertFailsWith<InvalidInputException> { loadBrandKit(Files.readString(weight), dir, given) }.problems.single()
        assertEquals("typography.display weight 500 is not available in Fable Sans; use one of 400, 700", problem)
    }

    @Test
    fun `all combined with other formats is rejected with a message that says so`() {
        val problem = problemsOf(writeKit(goodBrand.copy(formats = listOf("all", "story")))).single()
        assertEquals("formats: all cannot be combined with other formats", problem)
    }

    @Test
    fun `a formats list of all repeated loads, as all alone does`() {
        assertEquals(
            listOf("all", "all"),
            loadBrandKit(writeKit(goodBrand.copy(formats = listOf("all", "all")))).brand.formats
        )
    }
}
