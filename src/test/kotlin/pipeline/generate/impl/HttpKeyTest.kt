package io.github.clacy44.creative.pipeline.generate.impl

import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.ProviderFailure
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class HttpKeyTest {
    @Test
    fun `a key a header cannot carry is reported without the key, before anything is sent`() {
        for (key in listOf("AIzaSy\u201Cquoted\u201D0123456789", "AIzaSy01234\n56789abc", "AIzaSy01234\u0000789abc", "AIzaSy01234\u00A0789abc")) {
            val failure = assertFailsWith<ImageGenerationException> {
                runBlocking { postJson("https://example.invalid/never-sent", mapOf("x-goog-api-key" to key), "{}", "Gemini") }
            }
            assertEquals("Gemini: the API key contains characters an HTTP header cannot carry", failure.message)
            assertTrue(!failure.message.orEmpty().contains("AIzaSy"), "the key is not in the message")
        }
    }

    @Test
    fun `a failed reply is described by a cause that holds no part of the reply except the service's own message`() {
        val failure = assertFailsWith<ImageGenerationException> {
            runBlocking {
                requestImage("Gemini", kotlin.time.Duration.ZERO, { it }, { HttpReply(400, """{"error":{"message":"API key not valid"},"debug":"https://x.example/?key=SECRET"}""") })
            }
        }
        val cause = failure.cause as ProviderFailure
        assertEquals("Gemini returned HTTP 400", cause.summary)
        assertEquals("API key not valid", cause.reason)
    }
}
