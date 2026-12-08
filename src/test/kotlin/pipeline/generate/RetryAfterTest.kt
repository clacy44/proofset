package io.github.clacy44.creative.pipeline.generate

import io.github.clacy44.creative.pipeline.generate.gemini.GeminiOutcome
import io.github.clacy44.creative.pipeline.generate.gemini.geminiImageRequest
import io.github.clacy44.creative.pipeline.generate.openai.openAiRequest
import io.github.clacy44.creative.pipeline.model.AspectRatio
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking

/**
 * A server that answers 503 with "Retry-After: 0" to every request is asked as often as the retry rule says, three
 * times, and not twice for each try: OkHttp itself would send a request again at once on that header.
 */
class RetryAfterTest {
    private val busy = HttpReply(503, "busy", mapOf("Retry-After" to "0", "Retry-After-Ms" to "0"))
    private val request = geminiImageRequest("m", "a prompt", AspectRatio.SQUARE)

    @Test
    fun `a Gemini text call that is told to retry at once is sent three times`() = runBlocking {
        val provider = FakeProvider.replying(busy)
        val outcome = provider.textClient().askText(request, 60.seconds)
        assertTrue(outcome is GeminiOutcome.Failed && outcome.status == 503, "the control: the call failed on the 503")
        assertEquals(3, provider.received.size)
    }

    @Test
    fun `a Gemini image call that is told to retry at once is sent three times`() = runBlocking {
        val provider = FakeProvider.replying(busy)
        assertFailsWith<ImageGenerationException> { provider.imageClient().interaction(request) }
        assertEquals(3, provider.received.size)
    }

    @Test
    fun `an OpenAI image call that is told to retry at once is sent three times`() = runBlocking {
        val provider = FakeProvider.replying(busy)
        assertFailsWith<ImageGenerationException> {
            provider.openAi().imageData(openAiRequest("m", "a prompt", AspectRatio.SQUARE))
        }
        assertEquals(3, provider.received.size)
    }
}
