package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.contrastRatio as contrast
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.render.logo.LogoInk
import io.github.clacy44.creative.pipeline.render.logo.logoInkOf
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.GalleryBrand
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.builtInTemplateIds
import io.github.clacy44.creative.pipeline.template.builtInTemplates
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.galleryBrands
import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

private val defaultFormats = builtInFormats().filter { it.inDefaultSet }
private const val PLATE = "logo-plate"

private fun Layer.box() = Box(x, y, width, height)

private fun format(id: String): Format = defaultFormats.single { it.id == id }

private fun GalleryBrand.build(templateId: String, formatId: String, tokens: BrandTokens = this.tokens): BuildResult =
    buildDocument(
        builtInTemplate(templateId)!!,
        format(formatId),
        content(productIds.first(), locales.first()),
        tokens,
        exampleFonts
    )

private fun GalleryBrand.built(templateId: String, formatId: String, tokens: BrandTokens = this.tokens) = assertIs<BuildResult.Built>(build(templateId, formatId, tokens))

/** The same brand with no knowledge of its logo's colors, which is how every brand was laid out before the plate. */
private fun BrandTokens.withoutInks() = BrandTokens(colors, display, text, logos, logoAspects, revision)

/** A transparent picture with a bar of [color] across it: a wordmark with no background of its own. */
private fun wordmark(color: Color): BufferedImage {
    val image = BufferedImage(400, 100, BufferedImage.TYPE_INT_ARGB)
    val g = image.createGraphics()
    g.color = color
    g.fillRect(40, 30, 320, 40)
    g.dispose()
    return image
}

/** The receiver with a second logo, [variant], in [color]. */
private fun BrandTokens.withVariant(variant: LogoVariant, color: Color): BrandTokens {
    val image = wordmark(color)
    val ink: LogoInk = assertNotNull(logoInkOf(image))

    return BrandTokens(
        colors,
        display,
        text,
        logos + (variant to "logo/${variant.name.lowercase()}"),
        logoAspects + (variant to image.width.toDouble() / image.height),
        revision,
        logoInks + (variant to ink)
    )
}

@Tag("slow")
class LogoReadableTest {
    @Test
    fun `the gallery logos that vanish on a primary panel are set on a plate in the brand's surface or ink color`() {
        for (brand in galleryBrands) {
            val doc = brand.built("diagonal", "social-square").document
            val plate = assertIs<Layer.Shape>(doc.layers.single { it.id == PLATE }, brand.id)
            val logo = doc.layers.single { it.id == "logo" } as Layer.Logo
            assertEquals(doc.layers.indexOf(plate) + 1, doc.layers.indexOf(logo), "${brand.id}: the plate is directly under the logo")
            val color = (plate.fill as Fill.Solid).color
            assertTrue(color == "brand:surface" || color == "brand:ink", "${brand.id}: $color")
            val ink = brand.tokens.logoInks.getValue(logo.variant)
            val seen = ink.shares.filter { contrast(it.color, resolveColor(color, brand.tokens)) >= 3.0 }.sumOf { it.share }
            assertTrue(seen > 0.5, "${brand.id}: the logo is seen on its plate: $seen")
            val p = plate.box()
            val l = logo.box()
            assertTrue(
                p.x <= l.x && p.y <= l.y && p.x + p.width >= l.x + l.width && p.y + p.height >= l.y + l.height,
                "${brand.id}: the plate holds the logo"
            )
            assertEquals(p.height / 2, plate.cornerRadius, 1e-6, "${brand.id}: Diagonal's button is a pill, so the plate is")
        }
    }

    @Test
    fun `a logo on the page color needs no plate, and the primary variant stays`() {
        for (brand in galleryBrands)
            for (template in listOf("arch", "orbit")) {
                val doc = brand.built(template, "social-square").document
                assertNull(doc.layers.firstOrNull { it.id == PLATE }, "${brand.id} $template")
                assertEquals(LogoVariant.PRIMARY, (doc.layers.single { it.id == "logo" } as Layer.Logo).variant)
            }
    }

    @Test
    fun `the example brands never get a plate or another logo variant on any standard design at any default size`() {
        var built = 0

        for (brand in exampleBrands)
            for (template in builtInTemplates())
                for (format in defaultFormats)
                    for (locale in exampleLocales) {
                        val doc = assertIs<BuildResult.Built>(
                            buildDocument(
                                template,
                                format,
                                brand.content(brand.products.first(), locale),
                                brand.tokens,
                                exampleFonts
                            )
                        ).document
                        built++
                        assertNull(doc.layers.firstOrNull { it.id == PLATE }, "${brand.id} ${template.id} ${format.id}")
                        assertEquals(LogoVariant.PRIMARY, (doc.layers.single { it.id == "logo" } as Layer.Logo).variant)
                    }

        assertEquals(2 * builtInTemplateIds.size * 15 * 2, built)
    }

    @Test
    fun `the plate changes nothing else, every other layer is where it is without a plate`() {
        var plated = 0

        for (brand in galleryBrands)
            for (template in builtInTemplates())
                for (format in defaultFormats) {
                    val with = brand.build(template.id, format.id)
                    val without = brand.build(template.id, format.id, brand.tokens.withoutInks())
                    assertEquals(
                        without is BuildResult.Built,
                        with is BuildResult.Built,
                        "${brand.id} ${template.id} ${format.id}: the plate decides nothing about whether a size builds"
                    )

                    if (with !is BuildResult.Built || without !is BuildResult.Built)
                        continue

                    if (with.document.layers.any { it.id == PLATE })
                        plated++

                    assertEquals(
                        without.document.layers,
                        with.document.layers.filter { it.id != PLATE },
                        "${brand.id} ${template.id} ${format.id}"
                    )
                    assertEquals(without.document.origin, with.document.origin)
                }

        assertTrue(plated > 100, "plates set: $plated")
    }

    @Test
    fun `the plate keeps off the copy and the badge, and stays inside the artboard`() {
        for (brand in galleryBrands)
            for (template in builtInTemplates())
                for (format in defaultFormats) {
                    val doc = (brand.build(template.id, format.id) as? BuildResult.Built)?.document ?: continue
                    val plate = doc.layers.firstOrNull { it.id == PLATE }?.box() ?: continue
                    val where = "${brand.id} ${template.id} ${format.id}"
                    assertTrue(plate.x >= 0.0 && plate.y >= 0.0 && plate.x + plate.width <= format.width + 1e-6 && plate.y + plate.height <= format.height + 1e-6, "$where: inside the artboard")
                    val ctx = brand.context(brand.locales.first())

                    for (layer in doc.layers.filter { it is Layer.Text || it is Layer.Cta || it is Layer.Badge }) {
                        val drawn = measureLayer(layer, ctx).bounds
                        assertTrue(!drawn.overlaps(plate), "$where: ${layer.id} is under the plate")
                    }
                }
    }

    @Test
    fun `a kit variant that can be read is used before any plate is set`() {
        val brand = galleryBrands.single { it.id == "ember-hill-coffee" }
        val tokens = brand.tokens.withVariant(LogoVariant.LIGHT, Color(0xF4, 0xEB, 0xDD))
        val doc = brand.built("diagonal", "social-square", tokens).document
        assertEquals(LogoVariant.LIGHT, (doc.layers.single { it.id == "logo" } as Layer.Logo).variant)
        assertNull(doc.layers.firstOrNull { it.id == PLATE })
        val onPage = brand.built("arch", "social-square", tokens).document
        assertEquals(
            LogoVariant.PRIMARY,
            (onPage.layers.single { it.id == "logo" } as Layer.Logo).variant,
            "on a ground it can be read on, the primary stays"
        )
    }

    @Test
    fun `when no variant can be read the plate is set behind the logo the floor chose`() {
        val brand = galleryBrands.single { it.id == "ember-hill-coffee" }
        val tokens = brand.tokens.withVariant(LogoVariant.DARK, Color(0x3B, 0x24, 0x17))
        val doc = brand.built("diagonal", "social-square", tokens).document
        assertEquals(LogoVariant.PRIMARY, (doc.layers.single { it.id == "logo" } as Layer.Logo).variant)
        assertNotNull(doc.layers.firstOrNull { it.id == PLATE })
    }

    @Test
    fun `a logo over a picture is left alone, because there is no flat ground to judge it on`() {
        val brand = galleryBrands.single { it.id == "ember-hill-coffee" }
        val doc = brand.built("diagonal", "half-page").document
        assertNull(doc.layers.firstOrNull { it.id == PLATE }, "Diagonal's tall sizes put the logo on the picture")
    }

    @Test
    fun `the thresholds sit in the measured gap between a logo that vanishes and one that shows`() {
        // Measured on the gallery: the share of a logo's ink that stands out by 3 to 1 is at most 0.27 on the brand's
        // primary color (the panel it vanishes on) and at least 0.73 on its surface color (the ground it shows on);
        // the limit of one half lies between.
        for (brand in galleryBrands) {
            val ink = brand.tokens.logoInks.getValue(LogoVariant.PRIMARY)
            assertTrue(!ink.carriesGround, brand.id)
            fun seen(role: String) = ink.shares
                .filter { contrast(it.color, brand.tokens.colors.getValue(role)) >= 3.0 }
                .sumOf { it.share }
            assertTrue(seen("primary") <= 0.3, "${brand.id} on primary: ${seen("primary")}")
            assertTrue(seen("surface") >= 0.7, "${brand.id} on surface: ${seen("surface")}")
        }

        for (brand in exampleBrands)
            assertTrue(
                brand.tokens.logoInks.getValue(LogoVariant.PRIMARY).carriesGround,
                "${brand.id}'s logo is a badge with its own ground"
            )
    }
}
