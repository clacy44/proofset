package io.github.clacy44.creative.localize

import io.github.clacy44.creative.model.Brief
import io.github.clacy44.creative.model.Market
import io.github.clacy44.creative.model.Product
import io.github.clacy44.creative.report.MessageSource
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
    products = listOf(Product("a", "A", "First"), Product("b", "B", "Second")),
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
    fun `isEnglish is true for en and en-US`() {
        assertTrue(isEnglish("en"))
        assertTrue(isEnglish("en-US"))
        assertTrue(isEnglish("EN-us"))
    }

    @Test
    fun `isEnglish is false for es-MX`() = assertFalse(isEnglish("es-MX"))
}
