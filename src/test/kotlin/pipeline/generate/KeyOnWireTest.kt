package io.github.clacy44.creative.pipeline.generate

import io.github.clacy44.creative.pipeline.generate.gemini.geminiClient
import io.github.clacy44.creative.pipeline.generate.gemini.geminiDesignLooker
import io.github.clacy44.creative.pipeline.generate.gemini.geminiImageGenerator
import io.github.clacy44.creative.pipeline.generate.gemini.geminiLayoutWriter
import io.github.clacy44.creative.pipeline.generate.gemini.geminiSubjectLocator
import io.github.clacy44.creative.pipeline.generate.gemini.geminiTranslator
import io.github.clacy44.creative.pipeline.generate.gemini.probeGeminiKey
import io.github.clacy44.creative.pipeline.generate.gemini.textRetry
import io.github.clacy44.creative.pipeline.generate.openai.openAiClient
import io.github.clacy44.creative.pipeline.generate.openai.openAiImageGenerator
import io.github.clacy44.creative.pipeline.generate.openai.probeOpenAiKey
import io.github.clacy44.creative.pipeline.model.AspectRatio
import io.github.clacy44.creative.pipeline.translate.CopyField
import io.github.clacy44.creative.pipeline.translate.TranslationRequest
import io.github.clacy44.creative.studio.picture.providerFailureMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * The key of a provider is sent in one header of each request and is nowhere else in it: not in the address, not in
 * the body, not in another header, and not in the name of a header. Each client is tried against a server of this
 * machine that keeps what it was sent.
 */
class KeyOnWireTest {
    private val gemini = HttpReply(200, """{"status":"completed","steps":[{"type":"model_output","content":[{"type":"text","text":"{}"},{"type":"image","data":"AQID","mime_type":"image/jpeg"}]}]}""")
    private val openAi = HttpReply(200, """{"created":1,"data":[{"b64_json":"AQID"}]}""")

    private fun assertKeyInOneHeader(request: Received, header: String, value: String) {
        assertEquals(listOf(value), request.header(header), "the key is the value of $header")
        val places = request.everything.filter { TEST_KEY in it }
        assertEquals(listOf(value), places, "the key is in no other place of the request: address, body, other headers, header names")
        assertEquals(1, request.headers.filter { (_, values) -> values.any { TEST_KEY in it } }.size)
        assertTrue(request.body.isNotEmpty() || request.method == "GET", "the control: the body that was searched is the request")
    }

    @Test
    fun `the Gemini text callers send the key in x-goog-api-key and nowhere else`() {
        val photograph = byteArrayOf(1, 2, 3)
        val calls = listOf<suspend (String) -> Unit>(
            { url -> geminiLayoutWriter(TEST_KEY, "m", baseUrl = url).write("rules", "request") },
            { url -> geminiSubjectLocator(TEST_KEY, "m", { false }, url).locate(photograph, "Can", "A can.") },
            { url -> geminiDesignLooker(TEST_KEY, "m", url).look(listOf(PromptPicture(photograph, "image/png", "a")), listOf("Tall 1x2")) },
            { url -> geminiTranslator(TEST_KEY, "m", url).translate(TranslationRequest(
                    source = linkedMapOf(CopyField.HEADLINE to listOf("Hello")),
                    sourceLocale = "en",
                    targetLocale = "es-MX",
                    region = "Mexico",
                    audience = "Adults",
                    tone = "Warm",
                    namesToKeep = emptyList(),
                    wordsToAvoid = emptyList()
                )) }
        )
        for (call in calls) {
            val provider = FakeProvider.replying(gemini)
            runBlocking { call(provider.baseUrl) }
            assertKeyInOneHeader(provider.received.single(), "x-goog-api-key", TEST_KEY)
        }
    }

    @Test
    fun `the Gemini image generator sends the key in x-goog-api-key and nowhere else`() {
        val provider = FakeProvider.replying(gemini)
        runBlocking { geminiImageGenerator(TEST_KEY, "m", provider.baseUrl).generate("a prompt", AspectRatio.SQUARE) }
        assertKeyInOneHeader(provider.received.single(), "x-goog-api-key", TEST_KEY)
    }

    @Test
    fun `the OpenAI client sends the key as a bearer token in Authorization and nowhere else`() {
        val provider = FakeProvider.replying(openAi)
        runBlocking { openAiImageGenerator(TEST_KEY, "m", provider.baseUrl + "/v1").generate("a prompt", AspectRatio.SQUARE, null) }
        val request = provider.received.single()
        assertEquals(listOf("Bearer $TEST_KEY"), request.header("Authorization"))
        assertEquals(listOf("Bearer $TEST_KEY"), request.everything.filter { TEST_KEY in it })
        assertEquals(1, request.headers.filter { (_, values) -> values.any { TEST_KEY in it } }.size)
    }

    @Test
    fun `the key checks send the key in one header and nowhere else`() {
        val listing = FakeProvider.replying(HttpReply(200, """{"models":[{"name":"models/a"}]}"""))
        assertTrue(runBlocking { probeGeminiKey(TEST_KEY, listing.baseUrl) }.listed)
        assertKeyInOneHeader(listing.received.single(), "x-goog-api-key", TEST_KEY)
        assertEquals("GET", listing.received.single().method)
        val models = FakeProvider.replying(HttpReply(200, """{"object":"list","data":[]}"""))
        assertTrue(runBlocking { probeOpenAiKey(TEST_KEY, models.baseUrl + "/v1") }.listed)
        val request = models.received.single()
        assertEquals(listOf("Bearer $TEST_KEY"), request.header("Authorization"))
        assertEquals(listOf("Bearer $TEST_KEY"), request.everything.filter { TEST_KEY in it })
    }

    @Test
    fun `a key a header cannot carry is reported without the key, before any client is built`() {
        for (key in listOf("AIzaSy\u201Cquoted\u201D0123456789", "AIzaSy01234\n56789abc", "AIzaSy01234\u0000789abc", "AIzaSy01234\u00A0789abc")) {
            val failures = listOf(
                assertFailsWith<ImageGenerationException> { geminiClient(key, retry = textRetry()) },
                assertFailsWith<ImageGenerationException> { openAiClient(key) },
                assertFailsWith<ImageGenerationException> { runBlocking { probeGeminiKey(key) } },
                assertFailsWith<ImageGenerationException> { runBlocking { probeOpenAiKey(key) } }
            )
            for (failure in failures) {
                assertTrue(failure.message.orEmpty().endsWith("the API key contains characters an HTTP header cannot carry"), failure.message)
                assertFalse(failure.message.orEmpty().contains("AIzaSy"), "the key is not in the message")
            }
        }
    }

    // A failing call, a retried call, and a redirect: the key is where it was, and only there.

    // The service's reply to a failed request: its own words (which a person is told, with the key taken out of them by
    // the studio) and, elsewhere in the body, the key again.
    private val keyedError = HttpReply(
        401,
        """{"error":{"code":401,"message":"The key $TEST_KEY is not valid","status":"UNAUTHENTICATED","details":["$TEST_KEY"]}}"""
    )

    private fun assertNothingOfTheSdkKept(e: Throwable) {
        for (cause in generateSequence(e) { it.cause }) {
            assertTrue(cause.javaClass.name.startsWith("io.github.clacy44."), "an exception of the SDK is kept: ${cause.javaClass.name}")
        }
        assertEquals(emptyList(), e.suppressed.toList())
    }

    @Test
    fun `a failed call keeps no exception of the SDK, and what a person is told has no key though the reply repeats it`() {
        val calls = listOf<suspend (String) -> Throwable>(
            { url -> assertFailsWith<ImageGenerationException> { geminiImageGenerator(TEST_KEY, "m", url).generate("a prompt", AspectRatio.SQUARE) } },
            { url -> assertFailsWith<ImageGenerationException> { openAiImageGenerator(TEST_KEY, "m", "$url/v1").generate("a prompt", AspectRatio.SQUARE, null) } },
            { url -> assertFailsWith<ImageGenerationException> { geminiLayoutWriter(TEST_KEY, "m", baseUrl = url).write("the rules", "the request") } }
        )
        for (call in calls) {
            val provider = FakeProvider.replying(keyedError)
            val e = runBlocking { call(provider.baseUrl) }
            assertNothingOfTheSdkKept(e)
            // Only the service's own message is repeated, and the studio takes the configured key out of it.
            assertFalse("details" in e.message.orEmpty())
            val told = providerFailureMessage("provider", e, listOf(TEST_KEY))
            assertFalse(TEST_KEY in told, told)
        }
    }

    @Test
    fun `a reply with no error message in it is told by its start with the key taken out, and keeps no exception of the SDK`() {
        val noBody = HttpReply(502, """{"unrelated":"$TEST_KEY"}""")
        val provider = FakeProvider.replying(noBody)
        val e = assertFailsWith<ImageGenerationException> { runBlocking { geminiImageGenerator(TEST_KEY, "m", provider.baseUrl).generate("a prompt", AspectRatio.SQUARE) } }
        assertNothingOfTheSdkKept(e)
        // The start of a body that has no error message is the reason a person is told, and the studio takes the key out.
        assertTrue(e.message.orEmpty().startsWith("Gemini returned HTTP 502"), e.message)
        assertFalse(TEST_KEY in providerFailureMessage("provider", e, listOf(TEST_KEY)))
    }

    @Test
    fun `a retried call sends the key in one header of each of its three requests`() {
        val provider = FakeProvider.replying(HttpReply(503, "busy"), HttpReply(503, "busy"), gemini)
        runBlocking { geminiImageGenerator(TEST_KEY, "m", provider.baseUrl).generate("a prompt", AspectRatio.SQUARE) }
        assertEquals(3, provider.received.size)
        for (request in provider.received) assertKeyInOneHeader(request, "x-goog-api-key", TEST_KEY)
        val openAiProvider = FakeProvider.replying(HttpReply(503, "busy"), HttpReply(503, "busy"), openAi)
        runBlocking { openAiImageGenerator(TEST_KEY, "m", openAiProvider.baseUrl + "/v1").generate("a prompt", AspectRatio.SQUARE, null) }
        assertEquals(3, openAiProvider.received.size)
        for (request in openAiProvider.received) assertEquals(listOf("Bearer $TEST_KEY"), request.everything.filter { TEST_KEY in it })
    }

    @Test
    fun `a redirect is not followed, and the key goes nowhere it points`() {
        val elsewhere = FakeProvider.replying(gemini)
        val redirecting = FakeProvider.replying(HttpReply(307, "", mapOf("Location" to elsewhere.baseUrl + "/v1beta/interactions")))
        val e = assertFailsWith<ImageGenerationException> {
            runBlocking { geminiImageGenerator(TEST_KEY, "m", redirecting.baseUrl).generate("a prompt", AspectRatio.SQUARE) }
        }
        assertEquals("Gemini returned HTTP 307", e.message)
        assertEquals(1, redirecting.received.size)
        assertTrue(elsewhere.received.isEmpty(), "the redirect target received nothing")
        val openAiElsewhere = FakeProvider.replying(openAi)
        val openAiRedirecting = FakeProvider.replying(HttpReply(307, "", mapOf("Location" to openAiElsewhere.baseUrl + "/v1/images/generations")))
        assertFailsWith<ImageGenerationException> {
            runBlocking { openAiImageGenerator(TEST_KEY, "m", openAiRedirecting.baseUrl + "/v1").generate("a prompt", AspectRatio.SQUARE, null) }
        }
        assertTrue(openAiElsewhere.received.isEmpty(), "the redirect target received nothing")
    }
}
