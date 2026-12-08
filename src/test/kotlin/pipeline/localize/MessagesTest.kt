package io.github.clacy44.creative.pipeline.localize

import io.github.clacy44.creative.pipeline.model.Brief
import io.github.clacy44.creative.pipeline.model.Market
import io.github.clacy44.creative.pipeline.model.Product
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private fun brief(locale: String, translations: Map<String, String>) = Brief(
    campaignId = "summer-refresh",
    market = Market("Mexico", locale),
    audience = "Active adults",
    message = "Refresh your everyday",
    translations = translations,
    products = listOf(Product("a", "A", "First"), Product("b", "B", "Second"))
)

class MessagesTest {
    @Test
    fun `English comes first and is the brief's own message`() {
        val messages = localizedMessages(brief("es-MX", mapOf("es-MX" to "Refresca tu día")))
        assertEquals("en", messages.keys.first())
        assertEquals(LocalizedMessage("Refresh your everyday", MessageSource.SUPPLIED), messages.getValue("en"))
    }

    @Test
    fun `a supplied translation for the market is included`() {
        val messages = localizedMessages(brief("es-MX", mapOf("es-MX" to "Refresca tu día")))
        assertEquals(listOf("en", "es-MX"), messages.keys.toList())
        assertEquals(LocalizedMessage("Refresca tu día", MessageSource.SUPPLIED), messages.getValue("es-MX"))
    }

    @Test
    fun `a market without a translation gives English only`() =
        assertEquals(listOf("en"), localizedMessages(brief("es-MX", emptyMap())).keys.toList())

    @Test
    fun `an English market gives English only`() =
        assertEquals(listOf("en"), localizedMessages(brief("en-US", mapOf("en-US" to "Refresh"))).keys.toList())

    @Test
    fun `every other translation follows the market's language, in the order of the map`() {
        val messages = localizedMessages(
            brief(
                "es-MX",
                linkedMapOf(
                    "fr-FR" to "Rafraichis ton jour",
                    "es-MX" to "Refresca tu día",
                    "de-DE" to "Erfrische deinen Tag"
                )
            )
        )
        assertEquals(listOf("en", "es-MX", "fr-FR", "de-DE"), messages.keys.toList())
        assertEquals(LocalizedMessage("Rafraichis ton jour", MessageSource.SUPPLIED), messages.getValue("fr-FR"))
        assertEquals(LocalizedMessage("Erfrische deinen Tag", MessageSource.SUPPLIED), messages.getValue("de-DE"))
    }

    @Test
    fun `an English market with translations for two other languages gives English and both`() {
        val messages = localizedMessages(
            brief("en-US", linkedMapOf("es-MX" to "Refresca tu día", "fr-FR" to "Rafraichis ton jour"))
        )
        assertEquals(listOf("en", "es-MX", "fr-FR"), messages.keys.toList())
    }

    @Test
    fun `a market whose own translation is missing still gets the other languages`() =
        assertEquals(
            listOf("en", "fr-FR"),
            localizedMessages(brief("es-MX", mapOf("fr-FR" to "Rafraichis ton jour"))).keys.toList()
        )

    @Test
    fun `a blank translation of another language is skipped`() {
        val messages = localizedMessages(
            brief(
                "es-MX",
                linkedMapOf(
                    "es-MX" to "Refresca tu día",
                    "fr-FR" to "  ",
                    "de-DE" to "",
                    "it-IT" to "Rinfresca la giornata"
                )
            )
        )
        assertEquals(listOf("en", "es-MX", "it-IT"), messages.keys.toList())
    }

    @Test
    fun `the tag en as a translations key is not a second English`() {
        val messages = localizedMessages(
            brief(
                "es-MX",
                linkedMapOf("en" to "Another English headline", "es-MX" to "Refresca tu día", "EN" to "Shouting")
            )
        )
        assertEquals(listOf("en", "es-MX"), messages.keys.toList())
        assertEquals("Refresh your everyday", messages.getValue("en").text, "the English text is the brief's message")
    }

    @Test
    fun `the English market's own translation is not a language of its own, but an English variant of another tag is`() {
        val messages = localizedMessages(
            brief("en-US", linkedMapOf("en-US" to "Refresh", "en-GB" to "Refresh, mate", "es-MX" to "Refresca"))
        )
        assertEquals(listOf("en", "en-GB", "es-MX"), messages.keys.toList())
    }

    @Test
    fun `no language appears twice, whatever the letter case of its tag`() {
        val messages = localizedMessages(
            brief(
                "es-MX",
                linkedMapOf(
                    "es-MX" to "Refresca tu día",
                    "ES-mx" to "Otra vez",
                    "fr-FR" to "Rafraichis",
                    "FR-fr" to "Encore"
                )
            )
        )
        assertEquals(listOf("en", "es-MX", "fr-FR"), messages.keys.toList())
        assertEquals("Refresca tu día", messages.getValue("es-MX").text, "the first spelling wins")
    }

    @Test
    fun `a blank key is not a language`() =
        assertEquals(listOf("en"), localizedMessages(brief("en-US", mapOf("" to "Text", " " to "Text"))).keys.toList())

    @Test
    fun `isEnglish is true for en and en-US`() {
        assertTrue(isEnglish("en"))
        assertTrue(isEnglish("en-US"))
        assertTrue(isEnglish("EN-us"))
    }

    @Test
    fun `isEnglish is false for es-MX`() = assertFalse(isEnglish("es-MX"))
}
