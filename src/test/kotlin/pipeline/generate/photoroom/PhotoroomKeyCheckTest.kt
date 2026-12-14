package io.github.clacy44.creative.pipeline.generate.photoroom

import io.github.clacy44.creative.pipeline.generate.FakeProvider
import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.KeyReply
import io.github.clacy44.creative.pipeline.generate.TEST_KEY
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class PhotoroomKeyCheckTest {

    private fun probe(reply: HttpReply): Pair<KeyReply, FakeProvider> {
        val provider = FakeProvider.replying(reply)

        return runBlocking { probePhotoroomKey(TEST_KEY, provider.baseUrl + "/v2/account") } to provider
    }

    @Test
    fun `the check is one read of the account with the key in its header and nothing else`() {
        val (_, provider) = probe(HttpReply(200, """{"images":{"available":83,"subscription":100},"plan":"basic"}"""))
        val request = provider.received.single()

        assertEquals("GET", request.method)
        assertEquals("/v2/account", request.path)
        assertNull(request.query)
        assertEquals(listOf(TEST_KEY), request.header("x-api-key"))
        assertEquals("", request.body)
        assertEquals(listOf(TEST_KEY), request.everything.filter { TEST_KEY in it })
    }

    @Test
    fun `a basic account says how many images are left`() {
        val (reply, _) = probe(HttpReply(200, """{"images":{"available":83,"subscription":100},"plan":"basic"}"""))

        assertEquals(200, reply.status)
        assertTrue(reply.listed)
        assertEquals(83, reply.imagesLeft)
    }

    @Test
    fun `an account of another shape is an accepted key that does not say how many images are left`() {
        val bodies = listOf("""{"balance":{},"plan":"enterprise"}""", """{"images":{"available":"many"}}""", """{"images":{"available":-1}}""", "{}")

        for (body in bodies) {
            val (reply, _) = probe(HttpReply(200, body))

            assertEquals(200, reply.status, body)
            assertTrue(reply.listed, body)
            assertNull(reply.imagesLeft, body)
        }
    }

    @Test
    fun `a 200 that is not a JSON object is a reply that cannot be read`() {
        for (body in listOf("", "not json", "[]", "83")) {
            val url = FakeProvider.replying(HttpReply(200, body)).baseUrl + "/v2/account"

            assertFailsWith<ImageGenerationException>(body) { runBlocking { probePhotoroomKey(TEST_KEY, url) } }
        }
    }

    @Test
    fun `a refusal keeps its status and a code word only when it is one`() {
        val unauthorized = probe(HttpReply(401, """{"error":{"message":"Unauthorized"}}""")).first
        assertEquals(401, unauthorized.status)
        assertNull(unauthorized.codeWord)
        assertFalse(unauthorized.listed)

        val missing = probe(HttpReply(400, """{"detail":"x","status_code":400,"type":"missing_image"}""")).first
        assertEquals(400, missing.status)
        assertEquals("missing_image", missing.codeWord)

        val payment = probe(HttpReply(402, """{"detail":"API credits exhausted","status_code":402,"type":"payment-error"}""")).first
        assertEquals(402, payment.status)
        assertNull(payment.codeWord)

        assertNull(probe(HttpReply(403, "")).first.codeWord)
    }

    @Test
    fun `a key a header cannot carry is refused before anything is sent, without the key in the message`() {
        val provider = FakeProvider.replying(HttpReply(200, "{}"))
        val key = "phr-key-with-a-\u00A0-in-it-1234567890"
        val failure = assertFailsWith<ImageGenerationException> { runBlocking { probePhotoroomKey(key, provider.baseUrl + "/v2/account") } }

        assertFalse(failure.message.orEmpty().contains("phr-key"), "the key is not in the message")
        assertTrue(provider.received.isEmpty())
    }

    @Test
    fun `no reply is status 0`() {
        val reply = runBlocking { probePhotoroomKey(TEST_KEY, "http://127.0.0.1:1/v2/account") }

        assertEquals(0, reply.status)
        assertTrue(reply.noReply)
    }
}
