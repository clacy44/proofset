package io.github.clacy44.creative.pipeline.generate

import io.github.clacy44.creative.pipeline.generate.gemini.GeminiOutcome
import io.github.clacy44.creative.pipeline.generate.gemini.geminiImageRequest
import io.github.clacy44.creative.pipeline.generate.gemini.geminiLayoutWriter
import io.github.clacy44.creative.pipeline.generate.gemini.probeGeminiKey
import io.github.clacy44.creative.pipeline.generate.openai.openAiImageGenerator
import io.github.clacy44.creative.pipeline.generate.openai.openAiRequest
import io.github.clacy44.creative.pipeline.generate.openai.probeOpenAiKey
import io.github.clacy44.creative.pipeline.model.AspectRatio
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * A call whose job is cancelled ends at once: the request is not waiting for its provider (which here never answers),
 * its connection is closed, and no request is sent after it. The clients are the real ones, with their production time
 * limits and retries.
 */
class CancelTest {
    private val geminiText =
        """{"status":"completed","steps":[{"type":"model_output","content":[{"type":"text","text":"hi"}]}]}"""
    private val openAiImage = """{"created":1,"data":[{"b64_json":"AQID"}]}"""

    private fun cancelledCallEndsAtOnce(call: suspend (baseUrl: String) -> Unit) = runBlocking {
        HoldingServer().use { server ->
            val job = launch(Dispatchers.Default) { call(server.baseUrl) }
            assertTrue(server.awaitRequests(1, 30.seconds), "the request arrived")
            delay(200.milliseconds)
            val cancelled = TimeSource.Monotonic.markNow()
            job.cancelAndJoin()
            assertTrue(cancelled.elapsedNow() < 2.seconds, "the cancel ended the call: " + cancelled.elapsedNow())
            assertTrue(server.awaitLetGo(1, 5.seconds), "the connection was closed")
            // The join above proves the cancel; this wait only shows a retry, which comes after the SDK's first wait
            // (about half a second for OpenAI, 2 s for the Gemini text client).
            delay(2_500.milliseconds)
            assertEquals(1, server.requests, "no request was sent after the cancel")
        }
    }

    @Test
    fun `a cancelled OpenAI image call ends at once and sends nothing more`() = cancelledCallEndsAtOnce { url ->
        openAiImageGenerator(TEST_KEY, "m", "$url/v1").generate("a prompt", AspectRatio.SQUARE, null)
    }

    @Test
    fun `a cancelled OpenAI key check ends at once`() =
        cancelledCallEndsAtOnce { url -> probeOpenAiKey(TEST_KEY, "$url/v1") }

    @Test
    fun `a cancelled Gemini text call ends at once and sends nothing more`() = cancelledCallEndsAtOnce { url ->
        geminiLayoutWriter(TEST_KEY, "m", baseUrl = url).write("the rules", "the request")
    }

    @Test
    fun `a cancelled Gemini key check ends at once`() = cancelledCallEndsAtOnce { url -> probeGeminiKey(TEST_KEY, url) }

    private suspend fun FakeProvider.awaitReceived(count: Int) {
        withTimeout(30.seconds) {
            while (received.size < count) delay(10.milliseconds)
        }
    }

    private fun cancelledWhileWaitingForTheNextTry(provider: FakeProvider, call: suspend () -> Unit) = runBlocking {
        val job = launch(Dispatchers.Default) { call() }
        provider.awaitReceived(1)
        delay(500.milliseconds)
        assertTrue(job.isActive, "the call is waiting for its next try")
        assertEquals(1, provider.received.size, "the control: no second request has been sent yet")
        val cancelled = TimeSource.Monotonic.markNow()
        job.cancelAndJoin()
        assertTrue(cancelled.elapsedNow() < 2.seconds, "the cancel ended the wait, it was " + cancelled.elapsedNow())
        delay(1.seconds)
        assertEquals(1, provider.received.size, "no request was sent after the cancel")
    }

    @Test
    fun `a Gemini call cancelled while it waits between two tries ends at once and sends nothing more`() {
        val provider = FakeProvider.replying(HttpReply(503, "busy"))
        val client = provider.textClient(retryWait = 30.seconds)
        cancelledWhileWaitingForTheNextTry(provider) {
            client.askText(geminiImageRequest("m", "a prompt", AspectRatio.SQUARE), 120.seconds)
        }
    }

    @Test
    fun `an OpenAI call cancelled while it waits between two tries ends at once and sends nothing more`() {
        val provider = FakeProvider.replying(HttpReply(503, "busy", mapOf("Retry-After-Ms" to "30000")))
        val client = provider.openAi()
        cancelledWhileWaitingForTheNextTry(provider) {
            client.imageData(openAiRequest("m", "a prompt", AspectRatio.SQUARE))
        }
    }

    /** One call of a client is stopped while another call of the same client is in flight: the other is answered. */
    private fun cancelLeavesOtherCallsAnswered(provider: FakeProvider, call: suspend (prompt: String) -> Boolean) =
        runBlocking {
            val stopped = launch(Dispatchers.Default) { call("SLOW") }
            provider.awaitReceived(1)
            val other = async(Dispatchers.Default) { call("OTHER") }
            provider.awaitReceived(2)
            stopped.cancelAndJoin()
            assertTrue(other.await(), "the other call was answered after the first was cancelled")
        }

    private fun slowThenQuick(reply: HttpReply) = FakeProvider.of { body ->
        delay(if ("SLOW" in body) 20.seconds else 1_500.milliseconds)
        reply
    }

    @Test
    fun `a cancelled Gemini call leaves a concurrent call of the same client answered`() {
        val provider = slowThenQuick(HttpReply(200, geminiText))
        val client = provider.textClient()
        cancelLeavesOtherCallsAnswered(provider) { prompt ->
            client.askText(geminiImageRequest("m", prompt, AspectRatio.SQUARE), 60.seconds) is GeminiOutcome.Answer
        }
    }

    @Test
    fun `a cancelled OpenAI call leaves a concurrent call of the same client answered`() {
        val provider = slowThenQuick(HttpReply(200, openAiImage))
        val client = provider.openAi()
        cancelLeavesOtherCallsAnswered(provider) { prompt ->
            client.imageData(openAiRequest("m", prompt, AspectRatio.SQUARE)) == "AQID"
        }
    }
}
