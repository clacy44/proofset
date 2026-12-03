package io.github.clacy44.creative.generate

import io.github.clacy44.creative.model.AspectRatio
import io.github.clacy44.creative.model.Brand
import io.github.clacy44.creative.model.Brief
import io.github.clacy44.creative.model.Market
import io.github.clacy44.creative.model.Product
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HeroPromptTest {
    private val product = Product("citrus-water", "Citrus Sparkling Water", "Lightly sparkling water in a slim can")
    private val brief = Brief(
        campaignId = "summer",
        market = Market("Mexico", "es-MX"),
        audience = "Active adults aged 25 to 40",
        message = "Refresh your everyday",
        products = listOf(product),
    )
    private val brand = Brand("Larkwell", "logo.png", "font.ttf", "#FFFFFF", "#FF7A1A", imageStyle = "bright natural light")

    private fun prompt(shape: AspectRatio) = heroPrompt(product, brief, brand, shape)

    @Test
    fun `names the product and its description`() {
        assertContains(prompt(AspectRatio.SQUARE), "Citrus Sparkling Water")
        assertContains(prompt(AspectRatio.SQUARE), "Lightly sparkling water in a slim can")
    }

    @Test
    fun `contains the brand style`() = assertContains(prompt(AspectRatio.SQUARE), "bright natural light")

    @Test
    fun `contains the audience`() = assertContains(prompt(AspectRatio.SQUARE), "Active adults aged 25 to 40")

    @Test
    fun `contains the region`() = assertContains(prompt(AspectRatio.SQUARE), "Mexico")

    @Test
    fun `ends with the no-text sentence`() {
        AspectRatio.entries.forEach {
            assertTrue(prompt(it).endsWith("No text, lettering, logos or watermarks anywhere in the image."), prompt(it))
        }
    }

    @Test
    fun `differs between the three shapes`() =
        assertEquals(3, AspectRatio.entries.map(::prompt).toSet().size)

    @Test
    fun `asks for clear space where the message will go`() {
        assertContains(prompt(AspectRatio.PORTRAIT), "lower third uncluttered")
        assertContains(prompt(AspectRatio.LANDSCAPE), "lower third uncluttered")
        assertContains(prompt(AspectRatio.SQUARE), "clear space on every side")
    }

    @Test
    fun `is identical for identical inputs`() =
        assertEquals(
            prompt(AspectRatio.PORTRAIT),
            heroPrompt(product.copy(), brief.copy(), brand.copy(), AspectRatio.PORTRAIT),
        )
}
