package io.github.clacy44.creative.model

import java.awt.Color
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.io.TempDir

private val exampleBrand = Path.of("brand/brand.json")

private val goodBrand = Brand("Larkwell", "logo.png", "fonts/Inter-SemiBold.ttf", "#FFFFFF", "#FF7A1A", "bright")

class BrandTest {
    @TempDir
    lateinit var dir: Path

    private fun writeKit(brand: Brand): Path {
        Files.copy(Path.of("brand/logo.png"), dir.resolve("logo.png"))
        Files.createDirectories(dir.resolve("fonts"))
        Files.copy(Path.of("brand/fonts/Inter-SemiBold.ttf"), dir.resolve("fonts/Inter-SemiBold.ttf"))
        return dir.resolve("brand.json").also { Files.writeString(it, Json.encodeToString(brand)) }
    }

    private fun problemsOf(file: Path) = assertFailsWith<InvalidInputException> { loadBrandKit(file) }.problems

    @Test
    fun `the example brand kit has a logo with a size`() {
        val logo = loadBrandKit(exampleBrand).logo
        assertTrue(logo.width > 0 && logo.height > 0)
    }

    @Test
    fun `the example brand kit colours match the file`() {
        val kit = loadBrandKit(exampleBrand)
        assertEquals(Color(0xFFFFFF), kit.textColor)
        assertEquals(Color(0xFF7A1A), kit.accentColor)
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
    fun `a bad colour and a missing logo are both reported`() {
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
        assertTrue(problemsOf(writeKit(goodBrand.copy(prohibitedWords = listOf("free", " ")))).single().startsWith("prohibitedWords"))
    }

    @Test
    fun `a blank prohibited word in a locale list is rejected`() {
        val brand = goodBrand.copy(prohibitedWordsByLocale = mapOf("es-MX" to listOf("")))
        assertTrue(problemsOf(writeKit(brand)).single().startsWith("prohibitedWordsByLocale"))
    }
}
