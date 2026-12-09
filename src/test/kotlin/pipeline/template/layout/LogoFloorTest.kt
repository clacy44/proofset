package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.format.customFormat
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.builtInTemplates
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.migasol
import java.nio.file.Files
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

private const val FLOOR = 16.0
private val defaultFormats = builtInFormats().filter { it.inDefaultSet }

/**
 * The migasol brand with a logo of the given shape, and a mark variant when asked; it has no logo colors, so only the
 * floor is in play.
 */
private fun tokensWithLogo(aspect: Double, mark: Boolean = false): BrandTokens {
    val base = migasol.tokens
    val logos = mutableMapOf(LogoVariant.PRIMARY to "logo/primary")
    val aspects = mutableMapOf(LogoVariant.PRIMARY to aspect)

    if (mark) {
        logos[LogoVariant.MARK] = "logo/mark"
        aspects[LogoVariant.MARK] = 1.0
    }

    return BrandTokens(base.colors, base.display, base.text, logos, aspects, base.revision)
}

private fun build(template: Template, format: Format, tokens: BrandTokens): BuildResult =
    buildDocument(template, format, migasol.content(migasol.products.first(), "en"), tokens, exampleFonts)

/**
 * The box the engine gave the logo before the floor was changed: the template's box in the logo's own shape, moved into
 * the safe area.
 */
private fun templateBox(template: Template, format: Format, aspect: Double): Box {
    val spec = template.layouts.getValue(aspectClassOf(format.width, format.height)).logo
    val frame = frameOf(format)
    return moveInside(frame.box(spec, aspect), frame.safe, aspect, spec.anchor)
}

private fun BuildResult.Built.logo() = document.layers.filterIsInstance<Layer.Logo>().single()

private fun Layer.Logo.box() = Box(x, y, width, height)

/**
 * Every layer box of the example brands on every standard design at every default size, as the engine laid them out
 * before the logo floor and the logo plate.
 */
@Tag("slow")
class LogoFloorTest {
    @Test
    fun `the golden file is written when asked`() {
        if (System.getenv("LOGO_FLOOR_WRITE_GOLDEN") != "1") return
        Files.createDirectories(logoFloorGolden.parent)
        Files.write(logoFloorGolden, exampleBoxSnapshot())
    }

    @Test
    fun `the example brands are laid out as before, to the thousandth of a pixel, on every design and size`() {
        if (System.getenv("LOGO_FLOOR_WRITE_GOLDEN") == "1")
            return

        val before = readLogoFloorGolden()
        val after = exampleBoxSnapshot()
        assertEquals(before.size, after.size)
        assertTrue(
            before.none { "REFUSED" in it },
            "the example brands were never refused, so the file holds no refusal"
        )
        val changed = before.indices.filter { before[it] != after[it] }.map { "before: ${before[it]}\nafter:  ${after[it]}" }
        assertEquals(emptyList<String>(), changed.take(3), "${changed.size} of ${before.size} builds changed")
    }

    @Test
    fun `a logo that fits is placed exactly where it was, whatever its shape`() {
        val moved = mutableListOf<String>()
        var fitted = 0

        for (aspect in listOf(1.0, 1.5, 2.0, 3.0, 4.0, 6.0))
            for (template in builtInTemplates())
                for (format in defaultFormats) {
                    val old = templateBox(template, format, aspect)

                    if (old.height < FLOOR)
                        continue

                    fitted++

                    when (val result = build(template, format, tokensWithLogo(aspect))) {
                        is BuildResult.Built -> if (result.logo().box() != old || result.logo().variant != LogoVariant.PRIMARY) moved += "${template.id} ${format.id} $aspect"
                        is BuildResult.Failed -> if (result.failure.slot == "logo") moved += "${template.id} ${format.id} $aspect refused: ${result.failure.reason}"
                    }
                }

        assertTrue(fitted > 200, "the property is tried on many sizes, not a few: $fitted")
        assertEquals(emptyList<String>(), moved)
    }

    @Test
    fun `a wide logo that was under the floor is widened to 16 px and stays in the safe area`() {
        var widened = 0

        for (template in builtInTemplates())
            for (format in defaultFormats) {
                val old = templateBox(template, format, 6.0)

                if (old.height >= FLOOR)
                    continue

                val result = build(template, format, tokensWithLogo(6.0))

                if (result is BuildResult.Failed) {
                    assertNotEquals("logo", result.failure.slot, "${template.id} ${format.id}: ${result.failure.reason}")
                    continue
                }

                widened++
                val logo = assertIs<BuildResult.Built>(result).logo()
                assertEquals(FLOOR, logo.height, 1e-6, "${template.id} ${format.id}")
                assertEquals(LogoVariant.PRIMARY, logo.variant)
                assertEquals(6.0, logo.width / logo.height, 1e-6, "the logo keeps its shape")
                val safe = frameOf(format).safe
                assertTrue(logo.x >= safe.x - 1e-6 && logo.y >= safe.y - 1e-6, "${template.id} ${format.id}: inside at the start")
                assertTrue(logo.x + logo.width <= safe.x + safe.width + 1e-6 && logo.y + logo.height <= safe.y + safe.height + 1e-6, "${template.id} ${format.id}: inside at the end")
            }

        assertTrue(widened >= 10, "sizes widened: $widened")
    }

    @Test
    fun `the copy is laid out around a widened logo and never on it`() {
        val template = builtInTemplate("diagonal")!!
        val format = defaultFormats.single { it.id == "leaderboard" }
        val built = assertIs<BuildResult.Built>(build(template, format, tokensWithLogo(6.0)))
        val logo = built.logo().box()
        val ctx = migasol.context("en")
        val copy = built.document.layers.filter { it is Layer.Text || it is Layer.Cta }
        assertTrue(copy.isNotEmpty())

        for (layer in copy) {
            val drawn = measureLayer(layer, ctx).bounds
            assertTrue(!drawn.overlaps(logo), "${layer.id} lies on the logo")
        }
    }

    @Test
    fun `the mark variant is used when the kit has one and the primary logo would be under the floor`() {
        val template = builtInTemplates().first()
        for (format in defaultFormats) {
            if (templateBox(template, format, 6.0).height >= FLOOR)
                continue

            val result = build(template, format, tokensWithLogo(6.0, mark = true))

            if (result is BuildResult.Failed)
                continue

            assertEquals(LogoVariant.MARK, assertIs<BuildResult.Built>(result).logo().variant, format.id)
        }
        val fits = build(template, defaultFormats.single { it.id == "social-square" }, tokensWithLogo(6.0, mark = true))
        assertEquals(LogoVariant.PRIMARY, assertIs<BuildResult.Built>(fits).logo().variant, "a primary logo that fits stays")
    }

    @Test
    fun `a logo too wide to reach 16 px inside the safe area is refused as before, with the same sentence`() {
        val template = builtInTemplate("diagonal")!!
        val format = defaultFormats.single { it.id == "mobile-banner" }
        val old = templateBox(template, format, 200.0)
        val failed = assertIs<BuildResult.Failed>(build(template, format, tokensWithLogo(200.0)))
        assertEquals("logo", failed.failure.slot)
        assertEquals("the logo would be ${old.height.roundToInt()} px tall; the minimum is 16 px", failed.failure.reason)
        assertEquals(FLOOR, failed.failure.neededPx)
        assertEquals(old.height, failed.failure.availablePx!!, 1e-9)
    }

    @Test
    fun `a widened logo that leaves the copy too little room is set against the top of its box`() {
        val brand = galleryBrands.single { it.id == "zoomy-loops" }
        val format = defaultFormats.single { it.id == "large-mobile-banner" }
        val built = assertIs<BuildResult.Built>(
            buildDocument(
                builtInTemplate("diagonal")!!,
                format,
                brand.content(brand.productIds.first(), "en"),
                brand.tokens,
                exampleFonts
            )
        )
        val logo = built.logo()
        assertEquals(FLOOR, logo.height, 1e-6)
        assertEquals(frameOf(format).safe.y, logo.y, 1e-6, "the logo sits at the top of the safe area")
    }

    /** The built layer of the slot [slot]. */
    private fun BuildResult.Built.text(slot: String) = document.layers.filterIsInstance<Layer.Text>().single { it.slot == slot }

    @Test
    fun `a widened logo whose copy fits neither under it nor under it raised has the copy beside it`() {
        val brand = galleryBrands.single { it.id == "strideon" }
        val format = defaultFormats.single { it.id == "mobile-banner" }
        val content = limitCopy(brand.content(brand.productIds.first(), "en"))
        val built = assertIs<BuildResult.Built>(
            buildDocument(builtInTemplate("diagonal")!!, format, content, brand.tokens, exampleFonts)
        )
        val logo = built.logo()
        val headline = built.text("headline")
        assertTrue(
            headline.x >= logo.x + logo.width + SIDE_CLEARANCE * frameOf(format).u,
            "the headline starts at ${headline.x}, the logo ends at ${logo.x + logo.width}"
        )
        val logoTop = logo.y
        val logoBottom = logo.y + logo.height
        assertTrue(
            headline.y < logoBottom && logoTop < headline.y + headline.height,
            "the headline lies beside the logo, not under it"
        )
        assertTrue(headline.fontSize >= 10.0, "the headline keeps its 10 px minimum: ${headline.fontSize}")
        assertEquals(emptyList<String>(), overlapProblems(built.document, brand.context("en"), format))
    }

    @Test
    fun `a headline that fits nowhere at 10 px on a strip under 60 px tall is set down to 8 px, and only there`() {
        val brand = galleryBrands.single { it.id == "happy-haystack" }
        val content = limitCopy(brand.content(brand.productIds.first(), "en"))
        val strip = defaultFormats.single { it.id == "mobile-banner" }
        val built = assertIs<BuildResult.Built>(
            buildDocument(builtInTemplate("diagonal")!!, strip, content, brand.tokens, exampleFonts)
        )
        val headline = built.text("headline")
        assertTrue(
            headline.fontSize >= 8.0 && headline.fontSize < 10.0,
            "the headline is set at ${headline.fontSize} px"
        )
        assertTrue("headline" in built.document.origin?.squeezed.orEmpty().map { it.slot }, "the squeeze is reported")
        assertEquals(emptyList<String>(), overlapProblems(built.document, brand.context("en"), strip))
        val leaderboard = defaultFormats.single { it.id == "leaderboard" }
        val wide = assertIs<BuildResult.Built>(
            buildDocument(builtInTemplate("diagonal")!!, leaderboard, content, brand.tokens, exampleFonts)
        )
        assertTrue(wide.text("headline").fontSize >= 10.0, "a strip 90 px tall keeps the 10 px minimum: ${wide.text("headline").fontSize}")
        val wideClass = customFormat(150, 50)
        assertEquals(AspectClass.WIDE, aspectClassOf(wideClass))
        val narrow = buildDocument(builtInTemplate("diagonal")!!, wideClass, content, brand.tokens, exampleFonts)

        if (narrow is BuildResult.Built)
            assertTrue(narrow.text("headline").fontSize >= 10.0, "a wide class format under 60 px tall keeps the 10 px minimum: ${narrow.text("headline").fontSize}")
    }
}
