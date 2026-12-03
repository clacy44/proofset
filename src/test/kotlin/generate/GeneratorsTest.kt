package io.github.clacy44.creative.generate

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class GeneratorsTest {
    private val key = mapOf("GEMINI_API_KEY" to "test-key")

    @Test
    fun `no key and no name gives the placeholder`() =
        assertEquals("placeholder", chooseGenerator(null, emptyMap()).id)

    @Test
    fun `a key and no name gives gemini`() =
        assertEquals("gemini", chooseGenerator(null, key).id)

    @Test
    fun `the name placeholder wins over a key`() =
        assertEquals("placeholder", chooseGenerator("placeholder", key).id)

    @Test
    fun `the name gemini without a key throws`() {
        val e = assertFailsWith<IllegalArgumentException> { chooseGenerator("gemini", emptyMap()) }
        assertContains(e.message.orEmpty(), "GEMINI_API_KEY")
    }

    @Test
    fun `a blank key counts as no key`() =
        assertEquals("placeholder", chooseGenerator(null, mapOf("GEMINI_API_KEY" to "  ")).id)
}
