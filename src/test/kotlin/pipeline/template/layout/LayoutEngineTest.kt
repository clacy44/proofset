package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.legacyDropKind
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.ExampleBrand
import io.github.clacy44.creative.pipeline.template.ExampleProduct
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.builtInTemplates
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.migasol
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

private fun build(template: String, formatId: String, content: CreativeContent, brand: ExampleBrand) =
    buildDocument(
        builtInTemplate(template)!!,
        builtInFormats().single { it.id == formatId },
        content,
        brand.tokens,
        exampleFonts
    )

/** The invariants the old ComposerTest held for the one composition, held here for every template and format (E.5). */
@Tag("slow")
class LayoutEngineTest {
    private val templates = builtInTemplates()
    private val formats = builtInFormats()

    @Test
    fun `text, CTA, logo and badge bounds lie inside the safe area for 4 templates x 17 presets`() {
        val problems = mutableListOf<String>()

        for (template in templates)
            for (format in formats)
                for (brand in exampleBrands)
                    for (locale in exampleLocales) {
                        val doc = (buildDocument(template, format, brand.content(brand.products[0], locale), brand.tokens, exampleFonts) as BuildResult.Built).document
                        val rendered = renderDocument(doc, brand.context(locale), 1.0)
                        val s = doc.artboard.safeArea

                        for (layer in doc.layers.filter { it is Layer.Text || it is Layer.Cta || it is Layer.Logo || it is Layer.Badge }) {
                            val b = turned(rendered.metrics.getValue(layer.id).bounds, layer)
                            val tolerance = 1.0

                            if (b.x < s.left - tolerance || b.y < s.top - tolerance || b.x + b.width > doc.artboard.width - s.right + tolerance ||
                                b.y + b.height > doc.artboard.height - s.bottom + tolerance
                            )
                                problems += "${template.id} ${format.id} ${brand.id} $locale ${layer.id}"
                        }
                    }

        assertTrue(problems.isEmpty(), problems.take(10).joinToString("\n"))
    }

    private fun turned(
        b: Box,
        layer: Layer
    ): Box {
        if (layer.rotation == 0.0)
            return b

        val cx = layer.x + layer.width / 2
        val cy = layer.y + layer.height / 2
        val a = Math.toRadians(layer.rotation)
        val corners = listOf(b.x to b.y, b.x + b.width to b.y, b.x to b.y + b.height, b.x + b.width to b.y + b.height).map { (x, y) ->
            (cx + (x - cx) * cos(a) - (y - cy) * sin(a)) to (cy + (x - cx) * sin(a) + (y - cy) * cos(a))
        }
        val x0 = corners.minOf { it.first }
        val y0 = corners.minOf { it.second }

        return Box(
            x0,
            y0,
            corners.maxOf { it.first } - x0,
            corners.maxOf { it.second } - y0
        )
    }

    @Test
    fun `on the story the logo starts below the top 14 percent and the copy ends above the bottom 20 percent`() {
        val story = formats.single { it.id == "story" }

        for (template in templates)
            for (brand in exampleBrands)
                for (locale in exampleLocales) {
                    val doc = (buildDocument(template, story, brand.content(brand.products[0], locale), brand.tokens, exampleFonts) as BuildResult.Built).document
                    val rendered = renderDocument(doc, brand.context(locale), 1.0)
                    val logo = rendered.metrics.getValue("logo").bounds
                    assertTrue(logo.y >= story.height * 0.14, "${template.id} ${brand.id}: logo at ${logo.y}")
                    doc.layers.filter { it is Layer.Text || it is Layer.Cta }.forEach {
                        val b = rendered.metrics.getValue(it.id).bounds
                        assertTrue(
                            b.y + b.height <= story.height * 0.80 + 1.0,
                            "${template.id} ${brand.id} ${it.id}: ends at ${b.y + b.height}"
                        )
                    }
                }
    }

    @Test
    fun `a longer headline is taller or set smaller than a short one`() {
        val brand = migasol
        val long = "Good mornings start here, with golden pancakes for the whole family every weekend"

        for (template in templates)
            for (formatId in listOf("social-square", "social-portrait", "half-page")) {
                val base = brand.content(brand.products[0], "en")
                val short = (build(template.id, formatId, base.copy(headline = "Hi"), brand) as BuildResult.Built)
                    .document.layers
                    .single { it.id == "headline" } as Layer.Text
                val longer = (build(template.id, formatId, base.copy(headline = long), brand) as? BuildResult.Built)
                    ?.document
                    ?.layers
                    ?.single { it.id == "headline" } as? Layer.Text
                    ?: continue // a headline this long may fail the format outright, which the next test covers
                assertTrue(longer.height > short.height || (longer.fit?.maxSize ?: longer.fontSize) < (short.fit?.maxSize ?: short.fontSize),
                    "${template.id} $formatId")
            }
    }

    @Test
    fun `an impossible headline gives Failed naming the headline`() {
        val brand = larkwell

        for (template in templates) {
            val content = brand.content(brand.products[0], "en").copy(headline = "word ".repeat(300))
            val result = build(template.id, "social-square", content, brand)
            assertTrue(result is BuildResult.Failed, "${template.id}: $result")
            assertEquals("headline", result.failure.slot)
        }
    }

    /** The strip class carries only the headline and the button: the other slots of the content have no place in it. */
    private val stripFormats = listOf("leaderboard", "large-leaderboard", "mobile-banner")

    @Test
    fun `a required legal line that the layout class has no place for fails the format and says why`() {
        val brand = migasol

        for (template in templates)
            for (formatId in stripFormats) {
                val content = brand.content(brand.products[0], "en").copy(legalRequired = true)
                assertNotNull(content.legal, "the example copy has a legal line")
                val result = build(template.id, formatId, content, brand)
                assertTrue(result is BuildResult.Failed, "${template.id} $formatId: $result")
                val failure = result.failure
                assertEquals("legal", failure.slot, "${template.id} $formatId")
                assertEquals(
                    "the layout has no place for the legal line, which the brief marks required",
                    failure.reason,
                    "${template.id} $formatId"
                )
            }
    }

    @Test
    fun `an optional slot that the layout class has no place for is recorded as left out, not silently absent`() {
        val brand = larkwell

        for (template in templates)
            for (formatId in stripFormats) {
                val content = brand.content(brand.products[0], "en").copy(
                    eyebrow = "Summer refresh",
                    subheadline = "Small treats for long summer days.",
                    legal = "Larkwell is a fictional brand.",
                    legalRequired = false
                )
                val doc = (build(template.id, formatId, content, brand) as BuildResult.Built).document
                val left = doc.origin!!.dropped.associate { it.slot to it.reason }

                for (slot in listOf("eyebrow", "subheadline", "legal")) {
                    assertTrue(doc.layers.none { it.slot == slot }, "${template.id} $formatId: $slot is not drawn")
                    assertTrue(
                        left.getValue(slot).startsWith("this layout has no place for "),
                        "${template.id} $formatId: $slot is recorded as left out: ${left[slot]}"
                    )
                }

                assertEquals("this layout has no place for the legal line", left.getValue("legal"))
            }
    }

    @Test
    fun `origin records whether the brief marks the legal line required`() {
        val brand = larkwell
        val content = brand.content(brand.products[0], "en")

        for (required in listOf(true, false)) {
            val doc = (build("diagonal", "social-square", content.copy(legalRequired = required), brand) as BuildResult.Built).document
            assertEquals(required, doc.origin!!.legalRequired, "legalRequired = $required")
        }
    }

    @Test
    fun `a badge whose words overflow even at the smallest size is left out as too small for its words`() {
        val brand = larkwell
        // three lines of 24 capital W: within the 24-character rule
        val long = listOf("WWWWWWWWWWWWWWWWWWWWWWWW", "WWWWWWWWWWWWWWWWWWWWWWWW", "WWWWWWWWWWWWWWWWWWWWWWWW")

        for (template in templates)
            for (formatId in listOf("billboard", "large-mobile-banner")) {
                val content = brand.content(brand.products[0], "en")
                val tooLong = (build(template.id, formatId, content.copy(badge = long), brand) as BuildResult.Built).document
                assertTrue(tooLong.layers.none { it.slot == "badge" }, "${template.id} $formatId: the badge is not drawn")
                assertEquals(
                    "too small for its words",
                    tooLong.origin!!.dropped.single { it.slot == "badge" }.reason,
                    "${template.id} $formatId"
                )
                // The control: short words in the same place are drawn and nothing is recorded for the badge.
                val short = (build(template.id, formatId, content.copy(badge = listOf("NEW")), brand) as BuildResult.Built).document
                assertTrue(short.layers.any { it.slot == "badge" }, "${template.id} $formatId: the short badge is drawn")
                assertTrue(
                    short.origin!!.dropped.none { it.slot == "badge" },
                    "${template.id} $formatId: ${short.origin.dropped}"
                )
            }
    }

    @Test
    fun `a slot the content does not have is not recorded as left out, and a slot the class has a place for is drawn`() {
        val brand = larkwell
        val bare = brand
            .content(brand.products[0], "en")
            .copy(eyebrow = null, subheadline = null, legal = null, badge = emptyList())
        val strip = (build("arch", "leaderboard", bare, brand) as BuildResult.Built).document
        assertTrue(strip.origin!!.dropped.isEmpty(), "nothing the content lacks is reported: ${strip.origin.dropped}")
        val story = (build("arch", "story", brand.content(brand.products[0], "en"), brand) as BuildResult.Built).document
        assertTrue(story.layers.any { it.slot == "legal" }, "arch has a place for the legal line on the story")
        assertTrue(story.origin!!.dropped.none { it.slot == "legal" })
    }

    // ---- why a slot was left out: every drop carries its kind, written where the sentence is written

    /**
     * What the example brands say, plus every optional slot filled and a badge, so that small formats have something to
     * give up.
     */
    private fun richContent(brand: ExampleBrand, product: ExampleProduct, locale: String) = brand
        .content(product, locale)
        .copy(
            eyebrow = "Summer refresh",
            subheadline = "Small treats for long summer days.",
            legal = "Larkwell is a fictional brand.",
            badge = listOf("NEW")
        )

    @Test
    fun `every slot a built-in template leaves out on a built-in format has a kind, and the legacy mapper agrees with every producer`() {
        val produced = linkedMapOf<String, DropKind>()
        val missing = mutableListOf<String>()

        for (template in templates)
            for (format in formats)
                for (brand in exampleBrands)
                    for (locale in exampleLocales)
                        for (product in brand.products) {
                            for (content in listOf(brand.content(product, locale), richContent(brand, product, locale))) {
                                val doc = (buildDocument(template, format, content, brand.tokens, exampleFonts) as? BuildResult.Built ?: continue).document

                                for (dropped in doc.origin!!.dropped)
                                    if (dropped.kind == null)
                                        missing += "${template.id} ${format.id} ${brand.id} ${dropped.slot}: ${dropped.reason}"
                                    else
                                        produced.putIfAbsent(dropped.reason, dropped.kind)
                            }
                        }

        assertTrue(missing.isEmpty(), "drops without a kind:\n" + missing.take(20).joinToString("\n"))
        assertTrue(produced.isNotEmpty(), "the sweep produced no drop at all, so it proves nothing")
        assertTrue(
            DropKind.NOT_IN_LAYOUT in produced.values && DropKind.NO_ROOM in produced.values,
            "both common kinds were produced: $produced"
        )
        // The mapper for documents saved before kinds existed is pinned to what the producers write.
        produced.forEach { (reason, kind) -> assertEquals(kind, legacyDropKind(reason), "legacyDropKind(\"$reason\")") }
    }

    @Test
    fun `the legacy mapper knows every sentence a layout writes, and calls anything else no room`() {
        assertEquals(DropKind.NO_HERO, legacyDropKind("no hero image yet"))
        assertEquals(DropKind.TOO_LONG, legacyDropKind("a badge line is longer than 24 characters"))
        assertEquals(DropKind.NO_ROOM, legacyDropKind("would cover the copy"))
        assertEquals(DropKind.NO_ROOM, legacyDropKind("too small for its words"))
        assertEquals(DropKind.NO_ROOM, legacyDropKind("the column lies outside the safe area"))
        assertEquals(DropKind.NO_ROOM, legacyDropKind("not enough room at 300 x 45 px"))
        assertEquals(DropKind.NOT_IN_LAYOUT, legacyDropKind("this layout has no place for the badge"))
        assertEquals(DropKind.NOT_IN_LAYOUT, legacyDropKind("this layout has no place for the legal line"))
        assertEquals(DropKind.NO_ROOM, legacyDropKind("some sentence nobody wrote yet"))
    }

    @Test
    fun `the strip layout's legal line is not in the layout, and no hero is no hero`() {
        val brand = larkwell

        for (template in templates)
            for (formatId in stripFormats) {
                val content = brand
                    .content(brand.products[0], "en")
                    .copy(legal = "Larkwell is a fictional brand.", legalRequired = false)
                val dropped = (build(template.id, formatId, content, brand) as BuildResult.Built).document.origin!!.dropped.single { it.slot == "legal" }
                assertEquals(DropKind.NOT_IN_LAYOUT, dropped.kind, "${template.id} $formatId")
            }

        val noHero = (build("diagonal", "social-square", brand.content(brand.products[0], "en").copy(hero = null), brand) as BuildResult.Built).document
        assertEquals(DropKind.NO_HERO, noHero.origin!!.dropped.single { it.slot == "hero" }.kind)
    }

    @Test
    fun `a badge line of 25 characters is too long, and a badge that does not fit its words is no room`() {
        val brand = larkwell
        val content = brand.content(brand.products[0], "en")
        val long = (build("diagonal", "social-square", content.copy(badge = listOf("x".repeat(25))), brand) as BuildResult.Built).document
        assertEquals(DropKind.TOO_LONG, long.origin!!.dropped.single { it.slot == "badge" }.kind)
        val words = listOf("WWWWWWWWWWWWWWWWWWWWWWWW", "WWWWWWWWWWWWWWWWWWWWWWWW", "WWWWWWWWWWWWWWWWWWWWWWWW")
        val small = (build("diagonal", "billboard", content.copy(badge = words), brand) as BuildResult.Built).document
        assertEquals(DropKind.NO_ROOM, small.origin!!.dropped.single { it.slot == "badge" }.kind)
    }
}
