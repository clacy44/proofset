package io.github.clacy44.creative.pipeline.generate

import io.github.clacy44.creative.pipeline.generate.gemini.listGeminiModels
import io.github.clacy44.creative.pipeline.generate.openai.listOpenAiModels
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

private const val KEY_HEADER = "x-goog-api-key"

/**
 * The model listings of the studio, tried against a server of this machine that keeps what it was sent: each is a GET
 * with the key in the provider's header and nowhere else, no body, and the pages of the provider's own list.
 */
class ModelListOnWireTest {
    private val geminiFirst = HttpReply(
        200,
        """{"models":[{"name":"models/a","supportedGenerationMethods":["generateContent"],"thinking":true}],"nextPageToken":"t"}"""
    )
    private val geminiLast = HttpReply(200, """{"models":[{"name":"models/b","supportedGenerationMethods":["embedContent"]}]}""")
    private val openAiList = HttpReply(200, """{"object":"list","data":[{"id":"gpt-x","object":"model","created":1,"owned_by":"o"}]}""")

    private fun geminiPage(from: Int, next: Boolean): HttpReply {
        val models = (from until from + 100).joinToString(",") {
            """{"name":"models/m$it","supportedGenerationMethods":["generateContent"]}"""
        }
        return HttpReply(200, """{"models":[$models]""" + (if (next) ""","nextPageToken":"t$from"}""" else "}"))
    }

    @Test
    fun `Gemini is asked with one GET a page of a hundred, the key in its header only, and the next page with the token of the first`() {
        val provider = FakeProvider.replying(geminiFirst, geminiLast)

        val listing = runBlocking { listGeminiModels(TEST_KEY, provider.baseUrl) }

        assertEquals(200, listing.reply.status)
        assertEquals(listOf("a", "b"), listing.models.map { it.name })
        assertEquals(listOf("generateContent"), listing.models[0].actions)
        assertEquals(true, listing.models[0].thinking)
        assertEquals(listOf("embedContent"), listing.models[1].actions)
        assertNull(listing.models[1].thinking)
        assertEquals(2, provider.received.size, "one request for each page")

        val (first, second) = provider.received

        assertEquals("GET", first.method)
        assertTrue(first.path.endsWith("/models"), first.path)
        assertTrue("pageSize=100" in first.query.orEmpty(), first.query)
        assertFalse("pageToken" in first.query.orEmpty(), first.query)
        assertTrue("pageToken=t" in second.query.orEmpty(), second.query)

        for (request in provider.received) {
            assertEquals(listOf(TEST_KEY), request.header(KEY_HEADER))
            assertEquals(listOf(TEST_KEY), request.everything.filter { TEST_KEY in it }, "the key is in no other place of the request")
            assertEquals("", request.body)
        }
    }

    @Test
    fun `OpenAI is asked with one GET, the key as a bearer token only, and a model has an id and nothing of what it can do`() {
        val provider = FakeProvider.replying(openAiList)

        val listing = runBlocking { listOpenAiModels(TEST_KEY, provider.baseUrl + "/v1") }

        assertEquals(200, listing.reply.status)
        assertEquals(listOf("gpt-x"), listing.models.map { it.name })
        assertNull(listing.models.single().actions)
        assertNull(listing.models.single().thinking)

        val request = provider.received.single()

        assertEquals("GET", request.method)
        assertTrue(request.path.endsWith("/models"), request.path)
        assertEquals(listOf("Bearer $TEST_KEY"), request.header("Authorization"))
        assertEquals(listOf("Bearer $TEST_KEY"), request.everything.filter { TEST_KEY in it })
        assertEquals("", request.body)
    }

    @Test
    fun `a refusal is a listing with its status and no models, tried once, and the key is nowhere but its header`() {
        val gemini = FakeProvider.replying(HttpReply(401, """{"error":{"code":401,"message":"No.","status":"UNAUTHENTICATED"}}"""))
        val openAi = FakeProvider.replying(
            HttpReply(401, """{"error":{"message":"No.","type":"invalid_request_error","code":"invalid_api_key"}}""")
        )

        val refusedByGemini = runBlocking { listGeminiModels(TEST_KEY, gemini.baseUrl) }
        val refusedByOpenAi = runBlocking { listOpenAiModels(TEST_KEY, openAi.baseUrl + "/v1") }

        for ((listing, provider) in listOf(refusedByGemini to gemini, refusedByOpenAi to openAi)) {
            assertEquals(401, listing.reply.status)
            assertEquals(emptyList(), listing.models.map { it.name })
            assertEquals(1, provider.received.size, "one try")
            assertEquals(1, provider.received.single().everything.count { TEST_KEY in it })
        }

        assertEquals("UNAUTHENTICATED", refusedByGemini.reply.codeWord)
    }

    @Test
    fun `a listing is cut at the most models it reads, and the pages after that are not asked for`() {
        val gemini = FakeProvider.replying(*(0 until 6).map { geminiPage(it * 100, next = true) }.toTypedArray())

        assertEquals(MAX_LISTED_MODELS, runBlocking { listGeminiModels(TEST_KEY, gemini.baseUrl) }.models.size)
        assertEquals(5, gemini.received.size, "five pages of a hundred make five hundred")

        val data = (0 until 600).joinToString(",") { """{"id":"m$it","object":"model","created":1,"owned_by":"o"}""" }
        val openAi = FakeProvider.replying(HttpReply(200, """{"object":"list","data":[$data]}"""))

        assertEquals(MAX_LISTED_MODELS, runBlocking { listOpenAiModels(TEST_KEY, openAi.baseUrl + "/v1") }.models.size)
    }

    @Test
    fun `a reply that is too large or is not a listing is not read, for each provider`() {
        val large = HttpReply(200, """{"models":[{"name":"models/""" + "x".repeat(300 * 1024) + """"}]}""")
        val notListing = HttpReply(200, "not json")

        for (reply in listOf(large, notListing)) {
            val gemini = FakeProvider.replying(reply).baseUrl
            val openAi = FakeProvider.replying(reply).baseUrl + "/v1"

            assertFailsWith<ImageGenerationException> { runBlocking { listGeminiModels(TEST_KEY, gemini) } }
            assertFailsWith<ImageGenerationException> { runBlocking { listOpenAiModels(TEST_KEY, openAi) } }
        }
    }

    @Test
    fun `a key a header cannot carry is reported without the key, before any request`() {
        val failure = assertFailsWith<ImageGenerationException> { runBlocking { listGeminiModels("AIzaSy01234\n56789abc") } }

        assertFalse(failure.message.orEmpty().contains("AIzaSy"), "the key is not in the message")
        assertFailsWith<ImageGenerationException> { runBlocking { listOpenAiModels("AIzaSy01234\n56789abc") } }
    }

    @Test
    fun `an OpenAI 200 with no list in it is not a listing, as the key check reads it, and a list that is there and empty is an empty list`() {
        val noList = FakeProvider.replying(HttpReply(200, """{"object":"list"}""")).baseUrl + "/v1"

        assertFailsWith<ImageGenerationException> { runBlocking { listOpenAiModels(TEST_KEY, noList) } }

        val empty = runBlocking { listOpenAiModels(TEST_KEY, FakeProvider.replying(HttpReply(200, """{"object":"list","data":[]}""")).baseUrl + "/v1") }

        assertEquals(200, empty.reply.status)
        assertEquals(emptyList(), empty.models.map { it.name })
    }

    @Test
    fun `a Gemini 200 with no model in it is not a listing, as the key check reads it`() {
        val noList = FakeProvider.replying(HttpReply(200, "{}")).baseUrl

        assertFailsWith<ImageGenerationException> { runBlocking { listGeminiModels(TEST_KEY, noList) } }
    }
}
