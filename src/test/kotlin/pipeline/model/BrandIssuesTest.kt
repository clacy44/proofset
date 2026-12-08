package io.github.clacy44.creative.pipeline.model

import io.github.clacy44.creative.pipeline.document.style.FontRef
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.io.TempDir

/**
 * Every problem the brand loader finds carries the field of brand.json it is about and a kind, made where the sentence
 * is made.
 */
class BrandIssuesTest {
    @TempDir
    lateinit var dir: Path

    private val good = Brand("Larkwell", "logo.png", "fonts/Inter-SemiBold.ttf", "#FFFFFF", "#FF7A1A", "bright")

    private fun load(brand: Brand): InvalidInputException {
        Files.copy(
            Path.of("examples/larkwell/logo.png"),
            dir.resolve("logo.png"),
            StandardCopyOption.REPLACE_EXISTING
        )
        Files.createDirectories(dir.resolve("fonts"))
        Files.copy(
            Path.of("examples/fonts/Inter-SemiBold.ttf"),
            dir.resolve("fonts/Inter-SemiBold.ttf"),
            StandardCopyOption.REPLACE_EXISTING
        )
        return assertFailsWith<InvalidInputException> { loadBrandKit(Json.encodeToString(brand), dir) }
    }

    private fun InvalidInputException.shape() = issues.map { Triple(it.field, it.kind, it.key ?: it.index) }

    @Test
    fun `the issues and the problems are parallel, so the command line's lines are the same sentences`() {
        val e = load(
            good.copy(
                name = " ",
                imageStyle = "",
                textColor = "white",
                accentColor = "orange",
                promptTemplate = "{nope}"
            )
        )
        assertEquals(e.problems, e.issues.map { it.message })
        assertEquals(
            listOf(
                Triple("name", ProblemKind.BLANK, null),
                Triple("imageStyle", ProblemKind.BLANK, null),
                Triple("promptTemplate", ProblemKind.UNKNOWN, null),
                Triple("textColor", ProblemKind.INVALID, null),
                Triple("accentColor", ProblemKind.INVALID, null)
            ),
            e.shape()
        )
    }

    @Test
    fun `a palette color, a typeface, a format token, an ad copy line and a prohibited word each name their field and key`() {
        val e = load(
            good.copy(
                colors = BrandColors("#112233", "red", "#FFFFFF", "#000000", "#FFFFFF"),
                typography = Typography(FontRef("Inter", 300), FontRef("Nope", 400)),
                formats = listOf("story", "banner!", "5x5"),
                adCopy = mapOf("es-MX" to AdCopy(cta = "", legal = " ")),
                prohibitedWords = listOf(" "),
                prohibitedWordsByLocale = mapOf("es-MX" to listOf(""))
            )
        )
        assertEquals(e.problems, e.issues.map { it.message })
        assertEquals(
            listOf(
                Triple("colors.secondary", ProblemKind.INVALID, null),
                Triple("typography.display", ProblemKind.UNKNOWN, null),
                Triple("typography.text", ProblemKind.UNKNOWN, null),
                Triple("adCopy.cta", ProblemKind.BLANK, "es-MX"),
                Triple("adCopy.legal", ProblemKind.BLANK, "es-MX"),
                Triple("formats", ProblemKind.INVALID, 1),
                Triple("formats", ProblemKind.INVALID, 2),
                Triple("prohibitedWords", ProblemKind.BLANK, null),
                Triple("prohibitedWordsByLocale", ProblemKind.BLANK, "es-MX")
            ),
            e.shape()
        )
    }

    @Test
    fun `a logo or a font that cannot be read, and a logo variant that is not one, say which`() {
        val e = load(
            good.copy(
                logo = "gone.png",
                font = "fonts/gone.ttf",
                logos = mapOf("dark" to "gone.png", "sparkly" to "logo.png")
            )
        )
        assertEquals(e.problems, e.issues.map { it.message })
        assertEquals(
            listOf(
                Triple("logo", ProblemKind.INVALID, null),
                Triple("font", ProblemKind.INVALID, null),
                Triple("logos", ProblemKind.INVALID, "dark"),
                Triple("logos", ProblemKind.INVALID, "sparkly")
            ),
            e.shape()
        )
    }

    @Test
    fun `brand json that is not json is one problem about the file as a whole`() {
        val e = assertFailsWith<InvalidInputException> { loadBrandKit("{", dir) }
        assertEquals(e.problems, e.issues.map { it.message })
        assertEquals("" to ProblemKind.INVALID, e.issues.single().let { it.field to it.kind })
    }
}
