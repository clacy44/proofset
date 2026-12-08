package io.github.clacy44.creative.pipeline.generate.impl

import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.MAX_QUOTED_CHARACTERS
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException

class HttpTest {
    private var calls = 0

    private fun sendStatuses(vararg statuses: Int): HttpReply = runBlocking {
        sendWithRetries(Duration.ZERO) {
            calls++
            HttpReply(statuses[calls - 1], "reply $calls")
        }
    }

    @Test
    fun `a 200 is returned after one call`() {
        assertEquals(200, sendStatuses(200).status)
        assertEquals(1, calls)
    }

    @Test
    fun `a 404 is returned after one call`() {
        assertEquals(404, sendStatuses(404).status)
        assertEquals(1, calls)
    }

    @Test
    fun `two 503 replies then a 200 return the 200 after three calls`() {
        assertEquals(200, sendStatuses(503, 503, 200).status)
        assertEquals(3, calls)
    }

    @Test
    fun `three 503 replies return the last one after three calls`() {
        assertEquals(HttpReply(503, "reply 3"), sendStatuses(503, 503, 503))
        assertEquals(3, calls)
    }

    private val wrappedError = """
        [{
          "error": {
            "code": 400,
            "message": "API key not valid. Please pass a valid API key.",
            "status": "INVALID_ARGUMENT",
            "details": [ { "reason": "API_KEY_INVALID", "domain": "googleapis.com" } ]
          }
        }]
    """.trimIndent()

    @Test
    fun `a bare error object gives its message`() {
        val reply = HttpReply(400, """{"error": {"message": "Prompt was blocked"}}""")
        assertEquals("Acme returned HTTP 400: Prompt was blocked", failureMessage("Acme", reply))
    }

    @Test
    fun `an error object wrapped in a pretty-printed array gives its message`() {
        assertEquals("API key not valid. Please pass a valid API key.", errorMessageIn(wrappedError))
        assertEquals(
            "Acme returned HTTP 400: API key not valid. Please pass a valid API key.",
            failureMessage("Acme", HttpReply(400, wrappedError))
        )
    }

    @Test
    fun `status 0 says the provider did not reply and gives the reason`() {
        assertEquals("Acme did not reply: timed out", failureMessage("Acme", HttpReply(0, "timed out")))
    }

    @Test
    fun `a multi-line body that is not JSON is quoted on one line and cut short`() {
        val body = "first line\n\n   second line\n" + "x".repeat(1000)
        val message = failureMessage("Acme", HttpReply(500, body))
        assertTrue(message.startsWith("Acme returned HTTP 500: first line second line xxx"), message)
        assertTrue('\n' !in message, message)
        assertTrue(message.length <= "Acme returned HTTP 500: ".length + MAX_QUOTED_CHARACTERS, message)
    }

    @Test
    fun `a blank body gives the problem alone`() {
        assertEquals("Acme returned HTTP 502", failureMessage("Acme", HttpReply(502, "  \n ")))
    }

    @Test
    fun `JSON without an error message falls back to quoting the body`() {
        assertNull(errorMessageIn("""{"error": "text"}"""))
        assertNull(errorMessageIn("[]"))
        assertEquals("Acme returned HTTP 400: []", failureMessage("Acme", HttpReply(400, "[]")))
        val body = """{"error": "text"}"""
        assertEquals("Acme returned HTTP 400: $body", failureMessage("Acme", HttpReply(400, body)))
    }

    private val imageBytes = byteArrayOf(1, 2, 3, 4)
    private val imageReply = HttpReply(200, Base64.getEncoder().encodeToString(imageBytes))

    // The reply body is the Base64 text itself unless a test gives its own way of reading it.
    private fun fetchImage(vararg replies: HttpReply, imageData: (String) -> String = { it }): ByteArray = runBlocking {
        requestImage("Acme", Duration.ZERO, imageData) { replies[calls++] }
    }

    private fun failureOf(vararg replies: HttpReply, imageData: (String) -> String = { it }): String? =
        assertFailsWith<ImageGenerationException> { fetchImage(*replies, imageData = imageData) }.message

    @Test
    fun `a 429 followed by a 200 returns the decoded image after two calls`() {
        assertContentEquals(imageBytes, fetchImage(HttpReply(429, "{}"), imageReply))
        assertEquals(2, calls)
    }

    @Test
    fun `three 500 replies fail naming the status after exactly three calls`() {
        val oops = HttpReply(500, "oops")
        assertEquals("Acme returned HTTP 500: oops", failureOf(oops, oops, oops))
        assertEquals(3, calls)
    }

    @Test
    fun `three replies with no reply at all fail saying the provider did not reply`() {
        val timedOut = HttpReply(0, "timed out")
        assertEquals("Acme did not reply: timed out", failureOf(timedOut, timedOut, timedOut))
        assertEquals(3, calls)
    }

    @Test
    fun `a 400 is not retried and carries the service's error message`() {
        val body = """{"error": {"message": "Prompt was blocked"}}"""
        assertEquals("Acme returned HTTP 400: Prompt was blocked", failureOf(HttpReply(400, body)))
        assertEquals(1, calls)
    }

    @Test
    fun `a SerializationException from imageData becomes the could-not-be-read message`() {
        val message = failureOf(imageReply) { throw SerializationException("unexpected token") }
        assertEquals("Acme sent a reply that could not be read: unexpected token", message)
    }

    @Test
    fun `image data that is not Base64 fails with its own message`() {
        assertEquals("Acme sent image data that is not valid Base64", failureOf(HttpReply(200, "!!!")))
    }

    @Test
    fun `an ImageGenerationException from imageData passes through with its own message`() {
        assertEquals(
            "Acme returned no image",
            failureOf(imageReply) { throw ImageGenerationException("Acme returned no image") }
        )
    }
}
