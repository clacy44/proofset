package io.github.clacy44.creative.pipeline.format

import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.model.Brand
import io.github.clacy44.creative.pipeline.model.InvalidInputException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class FormatTest {
    @TempDir
    lateinit var dir: Path

    private val brand = Brand(
        name = "B",
        logo = "logo.png",
        font = "f.ttf",
        textColor = "#FFFFFF",
        accentColor = "#000000",
        imageStyle = "s"
    )

    private fun byId(id: String) = builtInFormats().first { it.id == id }

    @Test
    fun `there are seventeen presets and fifteen are in the default set`() {
        assertEquals(17, builtInFormats().size)
        assertEquals(15, builtInFormats().count { it.inDefaultSet })
        assertEquals(listOf("web-hero", "email-banner"), builtInFormats().filterNot { it.inDefaultSet }.map { it.id })
        assertEquals(builtInFormats().size, builtInFormats().map { it.id }.distinct().size)
    }

    @Test
    fun `every preset is valid and its class matches the table in C6`() {
        val expected = mapOf(
            "social-square" to AspectClass.SQUARE,
            "social-portrait" to AspectClass.PORTRAIT,
            "story" to AspectClass.TALL,
            "social-landscape" to AspectClass.LANDSCAPE,
            "widescreen" to AspectClass.LANDSCAPE,
            "medium-rectangle" to AspectClass.SQUARE,
            "large-rectangle" to AspectClass.SQUARE,
            "leaderboard" to AspectClass.STRIP,
            "large-leaderboard" to AspectClass.STRIP,
            "billboard" to AspectClass.WIDE,
            "half-page" to AspectClass.TALL,
            "wide-skyscraper" to AspectClass.SKYSCRAPER,
            "skyscraper" to AspectClass.SKYSCRAPER,
            "mobile-banner" to AspectClass.STRIP,
            "large-mobile-banner" to AspectClass.WIDE,
            "web-hero" to AspectClass.WIDE,
            "email-banner" to AspectClass.WIDE
        )
        assertEquals(expected.keys, builtInFormats().map { it.id }.toSet())
        builtInFormats().forEach { f ->
            assertEquals(expected.getValue(f.id), aspectClassOf(f), "class of ${f.id}")
            assertEquals(emptyList(), formatProblems(f), "problems of ${f.id}")
        }
    }

    @Test
    fun `each size from C8 is exact`() {
        val sizes = mapOf(
            "social-square" to (1080 to 1080), "social-portrait" to (1080 to 1350), "story" to (1080 to 1920),
            "social-landscape" to (1200 to 628), "widescreen" to (1920 to 1080), "medium-rectangle" to (300 to 250),
            "large-rectangle" to (336 to 280), "leaderboard" to (728 to 90), "large-leaderboard" to (970 to 90),
            "billboard" to (970 to 250), "half-page" to (300 to 600), "wide-skyscraper" to (160 to 600),
            "skyscraper" to (120 to 600), "mobile-banner" to (320 to 50), "large-mobile-banner" to (320 to 100),
            "web-hero" to (1920 to 640), "email-banner" to (600 to 200)
        )
        sizes.forEach { (id, wh) -> assertEquals(wh, byId(id).width to byId(id).height, id) }
    }

    @Test
    fun `class boundaries are inclusive at the lower bound`() {
        assertEquals(AspectClass.SKYSCRAPER, aspectClassOf(34, 100))
        assertEquals(AspectClass.TALL, aspectClassOf(35, 100))
        assertEquals(AspectClass.TALL, aspectClassOf(64, 100))
        assertEquals(AspectClass.PORTRAIT, aspectClassOf(65, 100))
        assertEquals(AspectClass.PORTRAIT, aspectClassOf(89, 100))
        assertEquals(AspectClass.SQUARE, aspectClassOf(90, 100))
        assertEquals(AspectClass.SQUARE, aspectClassOf(129, 100))
        assertEquals(AspectClass.LANDSCAPE, aspectClassOf(130, 100))
        assertEquals(AspectClass.LANDSCAPE, aspectClassOf(219, 100))
        assertEquals(AspectClass.WIDE, aspectClassOf(220, 100))
        assertEquals(AspectClass.WIDE, aspectClassOf(499, 100))
        assertEquals(AspectClass.STRIP, aspectClassOf(500, 100))
    }

    @Test
    fun `the story safe area keeps the platform bars clear`() {
        val s = safeAreaOf(byId("story"))
        assertEquals(0.14 * 1920 + 0.06 * 1080, s.top, 1e-6)
        assertEquals(0.20 * 1920 + 0.06 * 1080, s.bottom, 1e-6)
        assertEquals(0.06 * 1080, s.left, 1e-6)
        assertEquals(0.06 * 1080, s.right, 1e-6)
    }

    @Test
    fun `the default safe area is 6 percent of the shorter side, at least 4 px`() {
        assertEquals(64.8, safeAreaOf(byId("social-square")).top, 1e-9)
        assertEquals(4.0, defaultSafeArea(320, 50).top, 1e-9) // 6 percent of 50 is 3
        assertEquals(5.4, defaultSafeArea(728, 90).left, 1e-9)
        assertEquals(null, byId("social-square").safeArea)
    }

    @Test
    fun `no flag and no brand list gives the default set`() {
        assertEquals(builtInFormats().filter { it.inDefaultSet }, selectFormats(null, brand))
    }

    @Test
    fun `the brand's formats are used when there is no flag, and a flag wins over them`() {
        val b = brand.copy(formats = listOf("story", "billboard"))
        assertEquals(listOf("story", "billboard"), selectFormats(null, b).map { it.id })
        assertEquals(listOf("leaderboard"), selectFormats("leaderboard", b).map { it.id })
    }

    @Test
    fun `all gives every preset, ids keep the order asked, and size tokens make custom formats`() {
        assertEquals(17, selectFormats("all", brand).size)
        val picked = selectFormats("leaderboard, story,600x300,story", brand)
        assertEquals(listOf("leaderboard", "story", "custom-600x300"), picked.map { it.id })
        val custom = picked.last()
        assertEquals(FormatGroup.CUSTOM, custom.group)
        assertEquals(600 to 300, custom.width to custom.height)
        assertEquals(AspectClass.LANDSCAPE, aspectClassOf(custom)) // 600 / 300 = 2.0
        assertEquals(defaultSafeArea(600, 300), safeAreaOf(custom))
    }

    @Test
    fun `an unknown id, a malformed token and an out-of-range size are named in the error`() {
        val ex = assertFailsWith<InvalidInputException> { selectFormats("story,nope,12x", brand) }
        assertEquals(2, ex.problems.size)
        assertTrue(ex.problems.any { "\"nope\"" in it })
        assertTrue(ex.problems.any { "\"12x\"" in it })
        assertTrue(
            assertFailsWith<InvalidInputException> { selectFormats("10x10", brand) }
                .problems
                .single()
                .contains("16 to 4096")
        )
    }

    @Test
    fun `custom formats load from a JSON list, and a missing file gives none`() {
        assertEquals(emptyList(), loadCustomFormats(dir.resolve("formats.json")))
        val file = dir.resolve("formats.json")
        Files.writeString(
            file,
            """[{"id":"promo-tile","name":"Promo tile","group":"custom","width":500,"height":500}]"""
        )
        val loaded = loadCustomFormats(file)
        assertEquals(listOf("promo-tile"), loaded.map { it.id })
        assertTrue(loaded.single().inDefaultSet)
        assertEquals(loaded, selectFormats("promo-tile", brand, builtInFormats() + loaded))
    }

    @Test
    fun `bad custom formats are rejected with every problem`() {
        val file = dir.resolve("formats.json")
        Files.writeString(
            file,
            """[{"id":"Bad Id","name":"x","group":"custom","width":8,"height":500},
               {"id":"story","name":"dup","group":"custom","width":500,"height":500},
               {"id":"ok","name":"ok","group":"social","width":500,"height":500}]"""
        )
        val ex = assertFailsWith<InvalidInputException> { loadCustomFormats(file) }
        assertTrue(ex.problems.any { "Bad Id" in it && "hyphens" in it })
        assertTrue(ex.problems.any { "16 to 4096" in it })
        assertTrue(ex.problems.any { "\"story\" is already used" in it })
        assertTrue(ex.problems.any { "must be in group custom" in it })
        Files.writeString(file, "[{\"id\": ")
        assertFalse(assertFailsWith<InvalidInputException> { loadCustomFormats(file) }.problems.isEmpty())
    }

    @Test
    fun `the preset file lists ids in the table order`() {
        assertContentEquals(
            listOf("social-square", "social-portrait", "story", "social-landscape", "widescreen"),
            builtInFormats().take(5).map { it.id }
        )
    }

    @Test
    fun `all combined with other formats says so, and does not call all unknown`() {
        val problem = assertFailsWith<InvalidInputException> { selectFormats("story,all", brand) }.problems.single()
        assertEquals("all cannot be combined with other formats: use all alone, or list the formats you want", problem)
        assertEquals(
            "The format list is invalid:\n  - $problem",
            assertFailsWith<InvalidInputException> { selectFormats("all,story", brand) }.message
        )
    }

    @Test
    fun `all repeated is just all, and all with another format is still refused`() {
        assertEquals(builtInFormats(), selectFormats("all,all", brand))
        assertEquals(builtInFormats(), selectFormats(null, brand.copy(formats = listOf("all", "all"))))
        assertFailsWith<InvalidInputException> { selectFormats("all,all,story", brand) }
    }
}
