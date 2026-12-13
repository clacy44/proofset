package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.encodeDocument
import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.TextAccent
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.format.customFormat
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.argb
import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.render.color.neededContrast
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import java.awt.Color
import java.util.Locale
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

private val candidates = listOf("brand:accent", "brand:secondary")

/**
 * The color the words of a template item sit on, read from the color the compiler gives words on it (a copy of the
 * rule of plan/PlanAccent.kt, so that this file stands by itself).
 */
private fun groundOf(words: String): String = when (words) {
    "brand:onPrimary" -> "brand:primary"
    "brand:onAccent" -> "brand:accent"
    "brand:ink" -> "brand:surface"
    "brand:surface" -> "brand:ink"
    else -> error("no ground for " + words)
}

/**
 * The receiver with its headline asking for [line]: the brand's accent, then its secondary color, on [ground] or on
 * what the words sit on.
 */
private fun Template.withAccent(line: AccentLine, ground: String? = null): Template = copy(
    layouts = layouts.mapValues { (_, layout) ->
        layout.copy(stacks = layout.stacks.map { stack ->
            stack.copy(items = stack.items.map { item ->
                if (item.slot != "headline") item
                else item.copy(
                    style = item.style.copy(accent = AccentSpec(line, candidates, ground ?: groundOf(item.style.color)))
                )
            })
        })
    }
)

private fun formatOf(width: Int, height: Int): Format = builtInFormats().firstOrNull { it.width == width && it.height == height } ?: customFormat(width, height)

private fun build(template: Template, format: Format, brand: ExampleBrand = migasol): CreativeDocument {
    val content = campaignContent(brand, CopyVariant.STUDIO, briefOf(brand).products.first(), "en")
    return (buildDocument(template, format, content, brand.tokens, exampleFonts) as BuildResult.Built).document
}

private fun headlineOf(document: CreativeDocument) = document.layers.filterIsInstance<Layer.Text>().single { it.slot == "headline" }

private fun withoutAccent(document: CreativeDocument) =
    document.copy(layers = document.layers.map { if (it is Layer.Text) it.copy(accent = null) else it })

class HeadlineAccentTest {
    private val sizes = listOf(formatOf(1080, 1920), formatOf(1080, 1080), formatOf(300, 600))

    @Test
    fun `a headline on the primary color takes the brand's accent color, in three sizes, and nothing else in the document changes`() {
        val plain = builtInTemplate("diagonal")!!
        val accented = plain.withAccent(AccentLine.LAST)

        for (format in sizes) {
            val without = build(plain, format)
            val with = build(accented, format)
            assertEquals("brand:onPrimary", headlineOf(with).color, format.id)
            assertEquals(TextAccent(AccentLine.LAST, "brand:accent"), headlineOf(with).accent, format.id)
            assertEquals(without, withoutAccent(with), format.id)
        }
    }

    @Test
    fun `a headline on the surface color, where the accent does not stand out, takes the secondary color in every size, and no geometry moves`() {
        val plain = builtInTemplate("arch")!!
        val accented = plain.withAccent(AccentLine.FIRST)

        for (brand in listOf(migasol, larkwell))
            for (format in builtInFormats()) {
                val without = build(plain, format, brand)
                val with = build(accented, format, brand)
                val headline = headlineOf(with)
                assertEquals("brand:ink", headline.color, brand.id + " " + format.id)
                assertEquals(TextAccent(AccentLine.FIRST, "brand:secondary"), headline.accent, brand.id + " " + format.id)
                assertEquals(without, withoutAccent(with), brand.id + " " + format.id)
            }
    }

    @Test
    fun `where neither the accent nor the secondary color stands out the headline is drawn in one color and every size is still built`() {
        val plain = builtInTemplate("arch")!!
        // The words are claimed to sit on the accent color itself: no color of the brand stands out against that,
        // whatever the template really draws.
        val accented = plain.withAccent(AccentLine.LAST, ground = "brand:accent")

        for (format in builtInFormats()) {
            val with = build(accented, format)
            assertNull(headlineOf(with).accent, format.id)
            assertEquals(encodeDocument(build(plain, format)), encodeDocument(with), format.id)
        }
    }

    @Test
    fun `an accent changes neither the problems nor the notes of the proof of a template`() {
        val plain = builtInTemplate("diagonal")!!
        val campaign = proofCampaignOf(migasol)
        runBlocking {
            val without = proveTemplate(plain, campaign)
            val with = proveTemplate(plain.withAccent(AccentLine.LAST), campaign)
            assertEquals(without.problems, with.problems)
            assertEquals(without.notes, with.notes)
            assertEquals(without.dropped, with.dropped)
            assertEquals(without.squeezed, with.squeezed)
        }
    }

    @Test
    fun `the first of the colors that stands out and is not the color of the words is the one drawn, and a color the brand cannot resolve is passed over`() {
        val tokens = migasol.tokens
        fun pick(colors: List<String>, on: String, words: String, size: Double = 40.0, weight: Int = 800) =
            headlineAccent(AccentSpec(AccentLine.LAST, colors, on), words, size, weight, tokens)?.color
        assertEquals("brand:accent", pick(candidates, "brand:primary", "brand:onPrimary"))
        assertEquals("brand:secondary", pick(candidates, "brand:surface", "brand:ink"))
        assertNull(pick(candidates, "brand:accent", "brand:onAccent"))
        // the color of the words themselves is never the accent, whatever its contrast
        assertEquals("brand:secondary", pick(listOf("brand:ink", "brand:secondary"), "brand:surface", "brand:ink"))
        assertNull(pick(listOf("brand:ink"), "brand:surface", "brand:ink"))
        // a ground or a color that cannot be resolved gives no accent and does not throw
        assertNull(pick(candidates, "brand:nope", "brand:ink"))
        assertEquals("brand:secondary", pick(listOf("brand:nope", "brand:secondary"), "brand:surface", "brand:ink"))
        assertNull(pick(emptyList(), "brand:surface", "brand:ink"))
    }

    @Test
    fun `the contrast the accent needs is the one the review applies to words of that size and weight`() {
        val tokens = migasol.tokens
        fun passes(foreground: String, ground: String, size: Double, weight: Int) =
            headlineAccent(AccentSpec(AccentLine.LAST, listOf(foreground), ground), "#000001", size, weight, tokens) != null
        val white = "#FFFFFF"
        val mid = "#767676"
        val pale = "#949494"
        val ratioMid = contrastRatio(resolveColor(mid, tokens), resolveColor(white, tokens))
        val ratioPale = contrastRatio(resolveColor(pale, tokens), resolveColor(white, tokens))
        assertEquals(ratioMid >= neededContrast(12.0, 400), passes(mid, white, 12.0, 400))
        assertTrue(passes(mid, white, 12.0, 400), "4.54 passes at 12 px, where 4.5 is needed: " + ratioMid)
        assertEquals(ratioPale >= neededContrast(24.0, 400), passes(pale, white, 24.0, 400))
        assertTrue(passes(pale, white, 24.0, 400), "about 3.0 passes at 24 px: " + ratioPale)
        assertTrue(!passes(pale, white, 12.0, 400), "about 3.0 fails at 12 px")
    }

    @Test
    fun `the last line of the accented diagonal headline is drawn in the accent color in three sizes and the first line is not`() {
        val accented = builtInTemplate("diagonal")!!.withAccent(AccentLine.LAST)
        val ctx = RenderContext(
            migasol.tokens,
            exampleFonts,
            flatHeroes(migasol, Color(0x80, 0x80, 0x80)),
            Locale.forLanguageTag("en")
        )
        val target = Color(0xEE, 0xA3, 0x2E)
        fun near(c: Color) = abs(c.red - target.red) <= 40 && abs(c.green - target.green) <= 40 && abs(c.blue - target.blue) <= 40

        for (format in sizes) {
            val document = build(accented, format)
            val headline = headlineOf(document)
            val rendered = renderDocument(document, ctx)
            val text = assertNotNull(rendered.metrics.getValue("headline").text)
            assertTrue(text.lines >= 2, format.id + ": lines " + text.lines)

            fun inBand(index: Int): Int {
                val top = (text.baselines[index] - 0.7 * text.fontSize).toInt().coerceAtLeast(0)
                var count = 0

                for (y in top..text.baselines[index].toInt())
                    for (x in headline.x.toInt() until (headline.x + headline.width).toInt())
                        if (near(Color(rendered.image.argb(x, y))))
                            count++

                return count
            }

            assertTrue(inBand(text.lines - 1) > 20, format.id + ": accent pixels in the last line")
            assertEquals(0, inBand(0), format.id + ": accent pixels in the first line")
        }
    }

    @Test
    fun `the middle line of the accented diagonal headline is drawn in the accent color where the headline has three lines, and a headline on fewer lines is drawn in one color`() {
        val accented = builtInTemplate("diagonal")!!.withAccent(AccentLine.MIDDLE)
        val ctx = RenderContext(
            migasol.tokens,
            exampleFonts,
            flatHeroes(migasol, Color(0x80, 0x80, 0x80)),
            Locale.forLanguageTag("en")
        )
        val target = Color(0xEE, 0xA3, 0x2E)
        fun near(c: Color) = abs(c.red - target.red) <= 40 && abs(c.green - target.green) <= 40 && abs(c.blue - target.blue) <= 40
        var threeLines = 0

        for (format in sizes) {
            val document = build(accented, format)
            val headline = headlineOf(document)
            val rendered = renderDocument(document, ctx)
            val text = assertNotNull(rendered.metrics.getValue("headline").text)

            fun inBand(index: Int): Int {
                val top = (text.baselines[index] - 0.7 * text.fontSize).toInt().coerceAtLeast(0)
                var count = 0

                for (y in top..text.baselines[index].toInt())
                    for (x in headline.x.toInt() until (headline.x + headline.width).toInt())
                        if (near(Color(rendered.image.argb(x, y))))
                            count++

                return count
            }

            if (text.lines >= 3) {
                threeLines++
                assertEquals(TextAccent(AccentLine.MIDDLE, "brand:accent"), headline.accent, format.id)
                assertTrue(inBand(text.lines / 2) > 20, format.id + ": accent pixels in the middle line")

                for (other in (0 until text.lines).filter { it != text.lines / 2 })
                    assertEquals(0, inBand(other), format.id + ": accent pixels in line " + other)
            } else
                for (line in 0 until text.lines)
                    assertEquals(0, inBand(line), format.id + ": accent pixels in line " + line)
        }

        assertTrue(threeLines > 0, "no size set the headline on three lines")
    }
}
