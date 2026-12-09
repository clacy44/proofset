package io.github.clacy44.creative.pipeline.generate

import io.github.clacy44.creative.pipeline.generate.gemini.GeminiImageGenerator
import io.github.clacy44.creative.pipeline.generate.gemini.geminiClient
import io.github.clacy44.creative.pipeline.generate.gemini.geminiImageGenerator
import io.github.clacy44.creative.pipeline.generate.gemini.imageRetry
import io.github.clacy44.creative.pipeline.generate.openai.OpenAiImageGenerator
import io.github.clacy44.creative.pipeline.generate.openai.openAiImageGenerator
import io.github.clacy44.creative.pipeline.model.AspectRatio
import io.github.clacy44.creative.studio.picture.providerFailureMessage
import java.net.SocketTimeoutException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * The limits of an image call that the SDKs do not keep for us: a reply of more than the cap is refused and is one
 * request (an SDK sends an I/O error again, and the refusal must not look like one), and a call that is sent bytes
 * without end is ended at its time limit. Each provider is tried with a production factory where the production limit
 * is cheap to reach, and otherwise with a small cap.
 */
class ImageReplyLimitTest {
    private val tooLargeSentence = " sent a reply that was too large"

    /** A reply of 4000 bytes that begins as the provider's JSON does and declares no length. */
    private fun longReply(opening: String) = HttpReply(200, opening + "A".repeat(4000), unsized = true)

    private suspend fun assertRefusedOnce(generator: ImageGenerator, sentence: String, requests: () -> Int) {
        val e = assertFailsWith<ImageGenerationException> {
            withTimeout(60.seconds) { generator.generate("a prompt", AspectRatio.SQUARE) }
        }
        assertEquals(sentence, providerFailureMessage(generator, e))
        assertEquals(1, requests(), "a reply that is too large is not asked for again")
    }

    @Test
    fun `a Gemini image reply that declares more than the cap is refused and is one request`() = runBlocking {
        HoldingServer.declaring(MAX_IMAGE_REPLY_BYTES + 1).use { server ->
            val generator = geminiImageGenerator(TEST_KEY, "m", server.baseUrl)
            assertRefusedOnce(generator, "Gemini$tooLargeSentence") { server.requests }
        }
    }

    @Test
    fun `an OpenAI image reply that declares more than the cap is refused and is one request`() = runBlocking {
        HoldingServer.declaring(MAX_IMAGE_REPLY_BYTES + 1).use { server ->
            val generator = openAiImageGenerator(TEST_KEY, "m", server.baseUrl + "/v1")
            assertRefusedOnce(generator, "OpenAI$tooLargeSentence") { server.requests }
        }
    }

    @Test
    fun `a Gemini image reply that goes on past the cap with no declared length is refused and is one request`() =
        runBlocking {
            val provider = FakeProvider.replying(longReply("{\"output\":[{\"text\":\""))
            val generator = GeminiImageGenerator(client = provider.imageClient(maxReplyBytes = 1000))
            assertRefusedOnce(generator, "Gemini$tooLargeSentence") { provider.received.size }
        }

    @Test
    fun `an OpenAI image reply that goes on past the cap with no declared length is refused and is one request`() =
        runBlocking {
            val provider = FakeProvider.replying(longReply("{\"data\":[{\"b64_json\":\""))
            val generator = OpenAiImageGenerator(client = provider.openAi(maxReplyBytes = 1000))
            assertRefusedOnce(generator, "OpenAI$tooLargeSentence") { provider.received.size }
        }

    @Test
    fun `a Gemini image call that is sent a byte at a time is ended at its time limit, not at the end of the reply`() =
        runBlocking {
            HoldingServer.trickling(100.milliseconds).use { server ->
                // Each read is answered within the SDK's time-out (3 s): only a limit on the whole call ends it. The limit is
                // long enough for a first call of the JVM to have sent its request, which loads the SDK's classes.
                val client = geminiClient(TEST_KEY, server.baseUrl, imageRetry(Duration.ZERO), timeout = 3.seconds)
                val generator = GeminiImageGenerator(client = client)
                val started = TimeSource.Monotonic.markNow()
                assertFailsWith<SocketTimeoutException> { generator.generate("a prompt", AspectRatio.SQUARE) }
                assertTrue(started.elapsedNow() < 20.seconds, "the call ended at its limit: " + started.elapsedNow())
                assertTrue(server.awaitLetGo(1, 5.seconds), "the connection was closed")
                delay(500.milliseconds)
                assertEquals(1, server.requests, "a call that timed out is not sent again")
            }
        }
}
