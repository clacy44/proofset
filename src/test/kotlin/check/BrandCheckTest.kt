package io.github.clacy44.creative.check

import io.github.clacy44.creative.compose.Composition
import io.github.clacy44.creative.compose.compose
import io.github.clacy44.creative.model.AspectRatio
import io.github.clacy44.creative.model.BrandKit
import io.github.clacy44.creative.model.loadBrandKit
import java.awt.Color
import java.awt.Rectangle
import java.awt.image.BufferedImage
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val brand = loadBrandKit(Path.of("brand/brand.json"))
private const val MESSAGE = "Refresh your everyday"
private val BLUE_HERO = Color(40, 90, 160) // neither the accent nor the text colour

private fun solid(color: Color): BufferedImage {
    val image = BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB)
    val g = image.createGraphics()
    g.color = color
    g.fillRect(0, 0, image.width, image.height)
    g.dispose()
    return image
}

private fun creative(ratio: AspectRatio = AspectRatio.SQUARE, hero: Color = Color.WHITE, kit: BrandKit = brand) =
    compose(solid(hero), ratio, MESSAGE, kit)

private fun kitWith(textColor: Color = brand.textColor, accentColor: Color = brand.accentColor) =
    BrandKit(brand.brand, brand.logo, brand.font, textColor, accentColor)

private fun result(name: String, composition: Composition, kit: BrandKit = brand) =
    brandChecks(composition, kit).single { it.name == name }

class BrandCheckTest {
    @Test
    fun `a normal creative passes all three checks on every ratio`() {
        AspectRatio.entries.forEach { ratio ->
            val results = brandChecks(creative(ratio, BLUE_HERO), brand)
            assertTrue(results.all { it.passed }, "$ratio: $results")
        }
    }

    @Test
    fun `the results come in the order logo, accent colour, text contrast`() {
        assertEquals(listOf("logo_present", "brand_color_used", "text_contrast"), brandChecks(creative(), brand).map { it.name })
    }

    @Test
    fun `logo_present fails when the logo region is painted over`() {
        val composition = creative()
        val g = composition.image.createGraphics()
        g.color = Color.MAGENTA
        val box = composition.logoBox
        g.fillRect(box.x, box.y, box.width, box.height)
        g.dispose()
        assertFalse(result("logo_present", composition).passed)
    }

    @Test
    fun `brand_color_used fails when the accent colour is nowhere in the image`() {
        val green = kitWith(accentColor = Color(10, 200, 10))
        assertFalse(result("brand_color_used", creative(), green).passed)
    }

    @Test
    fun `text_contrast fails when the text colour is close to the scrim`() {
        val dark = kitWith(textColor = Color(40, 40, 40))
        assertFalse(result("text_contrast", creative(kit = dark), dark).passed)
    }

    @Test
    fun `text_contrast passes on a pure white hero with white text`() {
        assertTrue(result("text_contrast", creative(hero = Color.WHITE)).passed)
    }

    @Test
    fun `each result's detail states the measured number and the limit`() {
        brandChecks(creative(), brand).forEach {
            assertEquals(2, Regex("""\d+\.\d+""").findAll(it.detail).count(), it.detail)
        }
    }

    @Test
    fun `text_contrast fails when the text box has no background pixels`() {
        val composition = Composition(solid(Color.WHITE), Rectangle(0, 0, 10, 10), Rectangle(0, 0, 1, 1))
        val check = result("text_contrast", composition)
        assertFalse(check.passed)
        assertTrue("no background" in check.detail)
    }

    @Test
    fun `white on black has a contrast ratio of 21 to 1`() {
        assertEquals(21.0, contrastRatio(Color.WHITE, Color.BLACK), 1e-9)
    }
}
