package io.github.clacy44.creative.pipeline.check

import io.github.clacy44.creative.pipeline.model.Brand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private fun brand(words: List<String> = emptyList(), byLocale: Map<String, List<String>> = emptyMap()) =
    Brand(
        "Acme",
        "logo.png",
        "font.ttf",
        "#FFFFFF",
        "#000000",
        "bright",
        prohibitedWords = words,
        prohibitedWordsByLocale = byLocale
    )

private fun flaggedLocales(messages: Map<String, String>, brand: Brand) =
    legalCheck(messages, brand).map { it.locale }

private fun isFlagged(message: String, word: String) =
    legalCheck(mapOf("en" to message), brand(listOf(word))).isNotEmpty()

class LegalCheckTest {
    @Test
    fun `a clean message gives no flags`() =
        assertEquals(emptyList(), legalCheck(mapOf("en" to "Fresh and fizzy"), brand(listOf("free"))))

    @Test
    fun `a prohibited word is flagged with its locale, word and message`() =
        assertEquals(
            listOf(LegalFlag("en", "free", "Free shipping")),
            legalCheck(mapOf("en" to "Free shipping"), brand(listOf("free")))
        )

    @Test
    fun `matching ignores case`() = assertTrue(isFlagged("FREE shipping", "free"))

    @Test
    fun `freedom is not flagged by free`() = assertFalse(isFlagged("Taste freedom", "free"))

    @Test
    fun `carefree is not flagged by free`() = assertFalse(isFlagged("Carefree summer", "free"))

    @Test
    fun `risk-free is flagged by free`() = assertTrue(isFlagged("A risk-free trial", "free"))

    @Test
    fun `a word at the very start of a message is flagged`() = assertTrue(isFlagged("free gift", "free"))

    @Test
    fun `a word at the very end of a message is flagged`() = assertTrue(isFlagged("Try it for free", "free"))

    @Test
    fun `a locale-specific word flags only that locale's message`() =
        assertEquals(
            listOf("es-MX"),
            flaggedLocales(
                mapOf("en" to "Gratis now", "es-MX" to "Gratis ahora"),
                brand(byLocale = mapOf("es-MX" to listOf("gratis")))
            )
        )

    @Test
    fun `a global word flags every language's message`() =
        assertEquals(
            listOf("en", "es-MX"),
            flaggedLocales(mapOf("en" to "Best ever", "es-MX" to "Best ever"), brand(listOf("best")))
        )

    @Test
    fun `a phrase entry matches`() = assertTrue(isFlagged("Get your money back today", "money back"))

    @Test
    fun `a regex metacharacter in an entry is matched literally`() = assertFalse(isFlagged("Up 105 percent", "1.5"))

    @Test
    fun `an accented letter after an entry counts as a letter`() = assertFalse(isFlagged("Un café frío", "caf"))

    @Test
    fun `an accented letter before an entry counts as a letter`() = assertFalse(isFlagged("Con élan", "lan"))

    @Test
    fun `a word in both lists is flagged once`() =
        assertEquals(
            1,
            legalCheck(mapOf("es-MX" to "Gratis"), brand(listOf("gratis"), mapOf("es-MX" to listOf("gratis")))).size
        )

    @Test
    fun `global words are reported before locale words`() =
        assertEquals(
            listOf("free", "gratis"),
            legalCheck(
                mapOf("es-MX" to "gratis or free"),
                brand(listOf("free"), mapOf("es-MX" to listOf("gratis")))
            ).map { it.word }
        )
}
