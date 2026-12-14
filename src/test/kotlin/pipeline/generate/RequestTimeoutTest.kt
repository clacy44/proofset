package io.github.clacy44.creative.pipeline.generate

import io.github.clacy44.creative.pipeline.generate.gemini.GeminiImageGenerator
import io.github.clacy44.creative.pipeline.generate.gemini.geminiClient
import io.github.clacy44.creative.pipeline.generate.gemini.imageRetry
import io.github.clacy44.creative.pipeline.generate.openai.OpenAiImageGenerator
import io.github.clacy44.creative.pipeline.generate.openai.openAiClient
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

private const val REFUSED = """{"error": {"message": "refused"}}"""

/** Makes one call that its provider refuses at once, which loads the Gemini SDK's classes. */
private suspend fun loadGeminiClasses() {
    val client = FakeProvider.replying(HttpReply(400, REFUSED)).imageClient()
    assertFailsWith<ImageGenerationException> { GeminiImageGenerator(client = client).generate("a prompt", AspectRatio.SQUARE) }
}

/** Makes one call that its provider refuses at once, which loads the OpenAI SDK's classes. */
private suspend fun loadOpenAiClasses() {
    val client = FakeProvider.replying(HttpReply(400, REFUSED)).openAi()
    assertFailsWith<ImageGenerationException> { OpenAiImageGenerator(client = client).generate("a prompt", AspectRatio.SQUARE) }
}

/**
 * A request that gets no reply in its time is a time-out, which is thrown as one, ends the connection, and is sent once.
 * The server is one that never answers, and the SDK clients have their production retries.
 */
class RequestTimeoutTest {
    @Test
    fun `a Gemini image request that is not answered in time is a time-out and is sent once`() = runBlocking {
        HoldingServer().use { server ->
            // A refused call first loads the SDK's classes, so the timed call has only its request to send within its limit.
            loadGeminiClasses()
            val client = geminiClient(TEST_KEY, server.baseUrl, imageRetry(Duration.ZERO), timeout = 3.seconds)
            val started = TimeSource.Monotonic.markNow()
            assertFailsWith<SocketTimeoutException> {
                GeminiImageGenerator(client = client).generate("a prompt", AspectRatio.SQUARE)
            }
            assertTrue(started.elapsedNow() < 30.seconds, "the call did not wait for the server")
            assertTrue(server.awaitRequests(1, 5.seconds), "the request reached the server within its limit")
            assertTrue(server.awaitLetGo(1, 5.seconds), "the connection was closed")
            delay(1.seconds)
            assertEquals(1, server.requests, "a request that timed out is not sent again")
        }
    }

    @Test
    fun `an OpenAI image request that is not answered in time is a time-out and is sent once, whatever the SDK's retries`() =
        runBlocking {
            HoldingServer().use { server ->
                // The production retry count: the SDK would send a timed out request twice more if it saw the time-out.
                // A refused call first loads the SDK's classes, so the timed call has only its request to send within its limit.
                loadOpenAiClasses()
                val client = openAiClient(TEST_KEY, server.baseUrl + "/v1", timeout = 3.seconds)
                val generator = OpenAiImageGenerator(client = client)
                val started = TimeSource.Monotonic.markNow()
                val e = assertFailsWith<SocketTimeoutException> { generator.generate("a prompt", AspectRatio.SQUARE) }
                assertTrue(started.elapsedNow() < 30.seconds, "the call did not wait for the server")
                assertTrue(server.awaitRequests(1, 5.seconds), "the request reached the server within its limit")
                assertTrue(server.awaitLetGo(1, 5.seconds), "the connection was closed")
                delay(1_500.milliseconds)
                assertEquals(1, server.requests, "a request that timed out is not sent again")
                assertEquals("openai did not answer in time.", providerFailureMessage(generator, e))
            }
        }
}
