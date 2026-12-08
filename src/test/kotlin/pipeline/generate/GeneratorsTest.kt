package io.github.clacy44.creative.pipeline.generate

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class GeneratorsTest {
    private val geminiKey = mapOf("GEMINI_API_KEY" to "test-key")
    private val openAiKey = mapOf("OPENAI_API_KEY" to "test-key")

    @Test
    fun `no key and no name gives the placeholder`() =
        assertEquals("placeholder", chooseGenerator(null, emptyMap()).id)

    @Test
    fun `a key and no name gives gemini`() =
        assertEquals("gemini", chooseGenerator(null, geminiKey).id)

    @Test
    fun `the name placeholder wins over a key`() =
        assertEquals("placeholder", chooseGenerator(GeneratorName.PLACEHOLDER, geminiKey).id)

    @Test
    fun `the name gemini without a key throws`() {
        val e = assertFailsWith<IllegalArgumentException> { chooseGenerator(GeneratorName.GEMINI, emptyMap()) }
        assertContains(e.message.orEmpty(), "GEMINI_API_KEY")
    }

    @Test
    fun `only an OpenAI key and no name gives openai`() =
        assertEquals("openai", chooseGenerator(null, openAiKey).id)

    @Test
    fun `both keys and no name gives gemini`() =
        assertEquals("gemini", chooseGenerator(null, geminiKey + openAiKey).id)

    @Test
    fun `the name openai without its key throws`() {
        val e = assertFailsWith<IllegalArgumentException> { chooseGenerator(GeneratorName.OPENAI, geminiKey) }
        assertContains(e.message.orEmpty(), "OPENAI_API_KEY")
    }

    @Test
    fun `the name openai with its key gives openai even when a Gemini key is also set`() =
        assertEquals("openai", chooseGenerator(GeneratorName.OPENAI, geminiKey + openAiKey).id)

    @Test
    fun `a blank OpenAI key counts as no key`() =
        assertEquals("placeholder", chooseGenerator(null, mapOf("OPENAI_API_KEY" to " ")).id)

    @Test
    fun `a blank key counts as no key`() =
        assertEquals("placeholder", chooseGenerator(null, mapOf("GEMINI_API_KEY" to "  ")).id)
}
