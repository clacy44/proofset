package io.github.clacy44.creative.pipeline.generate

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class GeneratorsTest {
    private val geminiKey = mapOf("GEMINI_API_KEY" to "test-key")
    private val openAiKey = mapOf("OPENAI_API_KEY" to "test-key")

    @Test
    fun `no key and no name gives the placeholder`() = assertEquals("placeholder", chooseGenerator(null, emptyMap()).id)

    @Test
    fun `a key and no name gives gemini`() = assertEquals("gemini", chooseGenerator(null, geminiKey).id)

    @Test
    fun `the name placeholder wins over a key`() = assertEquals("placeholder", chooseGenerator(GeneratorName.PLACEHOLDER, geminiKey).id)

    @Test
    fun `the name gemini without a key throws`() {
        val e = assertFailsWith<IllegalArgumentException> { chooseGenerator(GeneratorName.GEMINI, emptyMap()) }
        assertContains(e.message.orEmpty(), "GEMINI_API_KEY")
    }

    @Test
    fun `only an OpenAI key and no name gives openai`() = assertEquals("openai", chooseGenerator(null, openAiKey).id)

    @Test
    fun `both keys and no name gives gemini`() = assertEquals("gemini", chooseGenerator(null, geminiKey + openAiKey).id)

    @Test
    fun `the name openai without its key throws`() {
        val e = assertFailsWith<IllegalArgumentException> { chooseGenerator(GeneratorName.OPENAI, geminiKey) }
        assertContains(e.message.orEmpty(), "OPENAI_API_KEY")
    }

    @Test
    fun `the name openai with its key gives openai even when a Gemini key is also set`() =
        assertEquals("openai", chooseGenerator(GeneratorName.OPENAI, geminiKey + openAiKey).id)

    @Test
    fun `a blank OpenAI key counts as no key`() = assertEquals("placeholder", chooseGenerator(null, mapOf("OPENAI_API_KEY" to " ")).id)

    @Test
    fun `a blank key counts as no key`() = assertEquals("placeholder", chooseGenerator(null, mapOf("GEMINI_API_KEY" to "  ")).id)

    @Test
    fun `a picture model that is not a model name is never sent, for either provider, and the message does not quote it`() {
        for ((name, keys, setting) in listOf(
            Triple(GeneratorName.GEMINI, geminiKey, "GEMINI_IMAGE_MODEL"),
            Triple(GeneratorName.OPENAI, openAiKey, "OPENAI_IMAGE_MODEL")
        )) {
            for (bad in listOf("Not A Model", "x".repeat(65), "has/slash")) {
                val e = assertFailsWith<IllegalArgumentException> { chooseGenerator(name, keys + (setting to bad)) }

                assertContains(e.message.orEmpty(), setting)
                assertFalse(e.message.orEmpty().contains(bad), "the message does not quote the name")
            }
        }
    }

    @Test
    fun `a picture model that is a model name is used, with its surrounding blanks left off, and a blank one is the default`() {
        assertEquals("gemini-pic-9", chooseGenerator(GeneratorName.GEMINI, geminiKey + ("GEMINI_IMAGE_MODEL" to " gemini-pic-9 ")).model)
        assertEquals("gpt-pic-9", chooseGenerator(GeneratorName.OPENAI, openAiKey + ("OPENAI_IMAGE_MODEL" to "gpt-pic-9")).model)
        assertEquals(
            chooseGenerator(GeneratorName.GEMINI, geminiKey).model,
            chooseGenerator(GeneratorName.GEMINI, geminiKey + ("GEMINI_IMAGE_MODEL" to "  ")).model
        )
    }
}
