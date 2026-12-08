package io.github.clacy44.creative.pipeline.hero

import io.github.clacy44.creative.pipeline.model.AspectRatio
import io.github.clacy44.creative.pipeline.model.Brand
import io.github.clacy44.creative.pipeline.model.Brief
import io.github.clacy44.creative.pipeline.model.Market
import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.pipeline.model.promptPlaceholders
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
        products = listOf(product)
    )
    private val brand = Brand(
        "Larkwell",
        "logo.png",
        "font.ttf",
        "#FFFFFF",
        "#FF7A1A",
        imageStyle = "bright natural light"
    )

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
            assertTrue(
                prompt(it).endsWith("No text, lettering, logos or watermarks anywhere in the image."),
                prompt(it)
            )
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

    private val noText = "No text, lettering, logos or watermarks anywhere in the image."
    private val squareComposition =
        "The product is small in the frame, filling no more than a third of its height. " +
            "Composition: product centred with clear space on every side, as this image may also be cropped tall or wide."

    @Test
    fun `the default template gives the original prompt word for word`() {
        val citrus = Product(
            "citrus-water",
            "Citrus Sparkling Water",
            "Lightly sparkling water with lemon and lime, in a slim can"
        )
        val citrusBrief = brief.copy(
            audience = "Active adults aged 25 to 40 who buy on-the-go drinks and snacks",
            products = listOf(citrus)
        )
        val citrusBrand = brand.copy(
            imageStyle = "bright natural light, clean background, premium product photography"
        )
        assertEquals(
            "A product photograph of Citrus Sparkling Water: Lightly sparkling water with lemon and lime, in a slim can. " +
                "Style: bright natural light, clean background, premium product photography. " +
                "For Active adults aged 25 to 40 who buy on-the-go drinks and snacks in Mexico. " +
                "The product is small in the frame, filling no more than a third of its height. " +
                "Composition: product centred with clear space on every side, as this image may also be cropped tall or wide. " +
                "No text, lettering, logos or watermarks anywhere in the image.",
            heroPrompt(citrus, citrusBrief, citrusBrand, AspectRatio.SQUARE)
        )
    }

    @Test
    fun `only the square prompt carries the size rule`() {
        assertContains(prompt(AspectRatio.SQUARE), "no more than a third")
        assertTrue("no more than a third" !in prompt(AspectRatio.PORTRAIT))
        assertTrue("no more than a third" !in prompt(AspectRatio.LANDSCAPE))
    }

    @Test
    fun `a custom template is used and its placeholders are filled`() {
        val custom = brand.copy(
            promptTemplate = "Moody shot of {product} ({description}), {style}, aimed at {audience}, {region}."
        )
        assertTrue(
            heroPrompt(product, brief, custom, AspectRatio.SQUARE).startsWith(
                "Moody shot of Citrus Sparkling Water (Lightly sparkling water in a slim can), bright natural light, " +
                    "aimed at Active adults aged 25 to 40, Mexico. "
            )
        )
    }

    @Test
    fun `whatever the template says the prompt ends with the composition and no-text sentences`() {
        val custom = brand.copy(promptTemplate = "Just a mug.")
        assertEquals(
            "Just a mug. $squareComposition $noText",
            heroPrompt(product, brief, custom, AspectRatio.SQUARE)
        )
    }

    @Test
    fun `placeholder text inside a description is inserted as it is`() {
        val tricky = product.copy(description = "a tin marked {region}")
        val text = heroPrompt(tricky, brief, brand, AspectRatio.SQUARE)
        assertContains(text, "Citrus Sparkling Water: a tin marked {region}. Style:")
    }

    @Test
    fun `every known placeholder is filled`() {
        val all = brand.copy(promptTemplate = promptPlaceholders.joinToString(" ") { "{$it}" })
        val text = heroPrompt(product, brief, all, AspectRatio.SQUARE)
        assertTrue('{' !in text && '}' !in text, text)
    }

    private val referenceIntro = "The attached photograph shows the product. " +
        "Keep the product exactly as it is in that photograph: the same shape, packaging, colours and lettering."
    private val referenceNoText = "Add no text, lettering, logos or watermarks beyond what is already on the product."

    @Test
    fun `with a reference the prompt starts with the photograph sentences and ends with the lettering sentence`() {
        AspectRatio.entries.forEach {
            val text = heroPrompt(product, brief, brand, it, withReference = true)
            assertTrue(text.startsWith("$referenceIntro "), text)
            assertTrue(text.endsWith(" $referenceNoText"), text)
        }
    }

    @Test
    fun `with a reference the prompt keeps the creative and composition parts and drops the no-text sentence`() {
        val custom = brand.copy(promptTemplate = "Just a mug.")
        assertEquals(
            "$referenceIntro Just a mug. $squareComposition $referenceNoText",
            heroPrompt(product, brief, custom, AspectRatio.SQUARE, withReference = true)
        )
        assertTrue(noText !in heroPrompt(product, brief, brand, AspectRatio.SQUARE, withReference = true))
    }

    @Test
    fun `with a reference every shape keeps its own composition sentence`() {
        val portrait = heroPrompt(product, brief, brand, AspectRatio.PORTRAIT, withReference = true)
        assertContains(
            portrait,
            "Composition: tall vertical frame, product in the upper two thirds, lower third uncluttered."
        )
        assertContains(
            heroPrompt(product, brief, brand, AspectRatio.SQUARE, withReference = true),
            "no more than a third"
        )
    }

    @Test
    fun `saying no reference gives the same text as leaving it out`() =
        AspectRatio.entries.forEach {
            assertEquals(prompt(it), heroPrompt(product, brief, brand, it, withReference = false))
        }

    @Test
    fun `is identical for identical inputs`() =
        assertEquals(
            prompt(AspectRatio.PORTRAIT),
            heroPrompt(product.copy(), brief.copy(), brand.copy(), AspectRatio.PORTRAIT)
        )

    @Test
    fun `heroPromptFrom with the filled template is byte-identical to heroPrompt, with and without a reference`() {
        AspectRatio.entries.forEach { shape ->
            listOf(false, true).forEach { withReference ->
                assertEquals(
                    heroPrompt(product, brief, brand, shape, withReference),
                    heroPromptFrom(fillPromptTemplate(product, brief, brand), shape, withReference)
                )
            }
        }
    }

    @Test
    fun `an edited creative part keeps the composition and no-text sentences`() {
        AspectRatio.entries.forEach { shape ->
            val edited = heroPromptFrom("A tin of tea on a stone ledge, moody light.", shape)
            assertTrue(edited.startsWith("A tin of tea on a stone ledge, moody light. "), edited)
            assertTrue(edited.endsWith("No text, lettering, logos or watermarks anywhere in the image."), edited)
            assertContains(edited, if (shape == AspectRatio.SQUARE) "clear space on every side" else "uncluttered")
        }
    }

    private val backdropComposition = "Composition: an empty backdrop with no product, no people and no single focal object; " +
        "even detail so words can sit on any part of it."

    @Test
    fun `a backdrop prompt is the creative part, then the empty-backdrop sentence, then the no-text sentence, for every shape`() {
        AspectRatio.entries.forEach {
            assertEquals("A calm teal wash. $backdropComposition $noText", backdropPromptFrom("A calm teal wash.", it))
        }
    }

    @Test
    fun `a backdrop prompt asks for no product and carries neither the product composition nor the reference sentences`() {
        val text = backdropPromptFrom(backdropCreative(product, brief, brand), AspectRatio.SQUARE)
        assertTrue("no more than a third" !in text && "uncluttered" !in text && "attached photograph" !in text, text)
        assertContains(text, "no product, no people and no single focal object")
    }

    @Test
    fun `the default backdrop creative part names the image style, the product and the audience`() {
        assertEquals(
            "Bright natural light. A backdrop for an advertisement of Citrus Sparkling Water for Active adults aged 25 to 40.",
            backdropCreative(product, brief, brand)
        )
    }

    @Test
    fun `an image style that already ends in a full stop is not given a second one in the backdrop creative part`() {
        val text = backdropCreative(product, brief, brand.copy(imageStyle = "bright natural light. "))
        assertTrue(text.startsWith("Bright natural light. A backdrop"), text)
        assertTrue(".." !in text, text)
    }

    @Test
    fun `a lower-case image style is given a capital letter at the start of the backdrop creative part`() {
        assertTrue(
            backdropCreative(product, brief, brand.copy(imageStyle = "soft studio light")).startsWith(
                "Soft studio light. A backdrop"
            )
        )
    }

    @Test
    fun `an image style whose first word has a capital after its first letter or is in capitals is kept as written in the backdrop creative part`() {
        listOf("iPhone-shot, natural light", "eBay-style flat lay", "HDR city light", "Warm light").forEach { style ->
            assertEquals(
                "$style. A backdrop for an advertisement of Citrus Sparkling Water for Active adults aged 25 to 40.",
                backdropCreative(product, brief, brand.copy(imageStyle = style))
            )
        }
    }

    @Test
    fun `an audience that ends in a full stop or a space gives one full stop at the end of the backdrop creative part`() {
        listOf("Active adults.", "Active adults. ", "Active adults ", "Active adults...").forEach { audience ->
            assertEquals(
                "Bright natural light. A backdrop for an advertisement of Citrus Sparkling Water for Active adults.",
                backdropCreative(product, brief.copy(audience = audience), brand)
            )
        }
    }

    @Test
    fun `the audience keeps its case as written in the backdrop creative part`() {
        val text = backdropCreative(product, brief.copy(audience = "Italian tourists and iPhone owners"), brand)
        assertTrue(text.endsWith(" for Italian tourists and iPhone owners."), text)
    }

    @Test
    fun `the hero prompt is unchanged by the backdrop sentences`() {
        assertTrue(backdropComposition !in prompt(AspectRatio.SQUARE))
    }

    private val logoIntro = "The attached image is the brand's logo. " +
        "Print it exactly as drawn, once, upright and legible, on the front of the product's packaging; keep its colours and proportions."
    private val logoNoText = "Add no other text, lettering or watermarks."
    private val aloneComposition = "Composition: the product alone, whole and upright, seen from the front, centred and filling about two thirds of the frame's height, " +
        "on a flat background of one pure colour, green (#00B140), lit evenly from edge to edge: no gradient, no texture, no floor line, " +
        "no shadow, no reflection, no props and no other object. Use that colour nowhere on the product."

    @Test
    fun `with the logo as the reference the square prompt is the logo sentence, the creative part, the composition and the closing sentence`() {
        val custom = brand.copy(promptTemplate = "Just a mug.")
        assertEquals(
            "$logoIntro Just a mug. $squareComposition $logoNoText",
            heroPrompt(product, brief, custom, AspectRatio.SQUARE, PromptReference.LOGO)
        )
        assertEquals(
            "$logoIntro Just a mug. $squareComposition $logoNoText",
            heroPromptFrom("Just a mug.", AspectRatio.SQUARE, PromptReference.LOGO)
        )
    }

    @Test
    fun `with the logo as the reference every shape starts and ends with the logo sentences and keeps its own composition`() {
        AspectRatio.entries.forEach {
            val text = heroPrompt(product, brief, brand, it, PromptReference.LOGO)
            assertTrue(text.startsWith("$logoIntro "), text)
            assertTrue(text.endsWith(" $logoNoText"), text)
            assertTrue(noText !in text && referenceNoText !in text && referenceIntro !in text, text)
        }
        assertContains(
            heroPrompt(product, brief, brand, AspectRatio.PORTRAIT, PromptReference.LOGO),
            "Composition: tall vertical frame, product in the upper two thirds"
        )
    }

    @Test
    fun `the product alone with the logo as the reference has the logo sentences around its own composition`() {
        assertEquals(
            "$logoIntro Fizz. A drink. $aloneComposition $logoNoText",
            productAlonePromptFrom("Fizz. A drink.", "green", "#00B140", PromptReference.LOGO)
        )
    }

    @Test
    fun `the none and photo references give exactly the text the boolean forms always gave`() {
        val custom = brand.copy(promptTemplate = "Just a mug.")
        AspectRatio.entries.forEach { shape ->
            assertEquals(
                heroPrompt(product, brief, custom, shape),
                heroPrompt(product, brief, custom, shape, PromptReference.NONE)
            )
            assertEquals(
                heroPrompt(product, brief, custom, shape, withReference = true),
                heroPrompt(product, brief, custom, shape, PromptReference.PHOTO)
            )
            assertEquals(
                heroPromptFrom("Just a mug.", shape, false),
                heroPromptFrom("Just a mug.", shape, PromptReference.NONE)
            )
            assertEquals(
                heroPromptFrom("Just a mug.", shape, true),
                heroPromptFrom("Just a mug.", shape, PromptReference.PHOTO)
            )
        }
        assertEquals(
            "Just a mug. $squareComposition $noText",
            heroPrompt(product, brief, custom, AspectRatio.SQUARE, PromptReference.NONE)
        )
        assertEquals(
            "$referenceIntro Just a mug. $squareComposition $referenceNoText",
            heroPrompt(product, brief, custom, AspectRatio.SQUARE, PromptReference.PHOTO)
        )
        assertEquals(
            "Fizz. A drink. $aloneComposition $noText",
            productAlonePromptFrom("Fizz. A drink.", "green", "#00B140", PromptReference.NONE)
        )
        assertEquals(
            "$referenceIntro Fizz. A drink. $aloneComposition $referenceNoText",
            productAlonePromptFrom("Fizz. A drink.", "green", "#00B140", PromptReference.PHOTO)
        )
        assertEquals(
            productAlonePromptFrom("Fizz. A drink.", "green", "#00B140", true),
            productAlonePromptFrom("Fizz. A drink.", "green", "#00B140", PromptReference.PHOTO)
        )
    }
}
