package io.github.clacy44.creative.generate

import io.github.clacy44.creative.model.AspectRatio
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class GeminiImageGeneratorTest {
    private val imageBytes = byteArrayOf(1, 2, 3, 4)
    private val imageData = Base64.getEncoder().encodeToString(imageBytes)
    private val imageReply = HttpReply(200, successBody("""{"type": "image", "data": "$imageData"}"""))
    private var calls = 0

    private fun successBody(vararg blocks: String) =
        """{"id": "x", "status": "completed", "steps": [{"type": "model_output", "content": [${blocks.joinToString()}]}], "usage": {}}"""

    private fun generate(vararg replies: HttpReply): ByteArray = runBlocking {
        GeminiImageGenerator(retryWait = Duration.ZERO) { replies[calls++] }.generate("a prompt", AspectRatio.SQUARE)
    }

    private fun requestFields(prompt: String = "a prompt", ratio: AspectRatio = AspectRatio.SQUARE) =
        Json.parseToJsonElement(geminiRequestBody("some-model", prompt, ratio)).jsonObject

    @Test
    fun `the request body carries the model, the prompt and the image format`() {
        val fields = requestFields()
        val format = fields.getValue("response_format").jsonObject
        assertEquals("some-model", fields.getValue("model").jsonPrimitive.content)
        assertEquals("a prompt", fields.getValue("input").jsonPrimitive.content)
        assertEquals("image", format.getValue("type").jsonPrimitive.content)
        assertEquals("image/jpeg", format.getValue("mime_type").jsonPrimitive.content)
        assertEquals("2K", format.getValue("image_size").jsonPrimitive.content)
    }

    @Test
    fun `the request body carries each ratio label as aspect_ratio`() {
        AspectRatio.entries.forEach { ratio ->
            val format = requestFields(ratio = ratio).getValue("response_format").jsonObject
            assertEquals(ratio.label, format.getValue("aspect_ratio").jsonPrimitive.content)
        }
    }

    @Test
    fun `a prompt with quotes and a newline survives as valid JSON`() {
        val prompt = "She said \"hi\"\nthen left"
        assertEquals(prompt, requestFields(prompt).getValue("input").jsonPrimitive.content)
    }

    @Test
    fun `a successful reply returns the image bytes and ignores other content`() {
        val body = """{"steps": [{"type": "thought", "content": [{"type": "image", "data": "${Base64.getEncoder().encodeToString(byteArrayOf(9))}"}]}, {"type": "model_output", "content": [
            {"type": "text", "text": "Here you go"},
            {"type": "image", "data": "$imageData", "mime_type": "image/jpeg"}]}],
            "extra": 1}"""
        assertContentEquals(imageBytes, generate(HttpReply(200, body)))
    }

    @Test
    fun `generate sends the request body for its model, prompt and ratio`() {
        var sent = ""
        runBlocking {
            GeminiImageGenerator("some-model", Duration.ZERO) { body ->
                sent = body
                imageReply
            }.generate("a prompt", AspectRatio.LANDSCAPE)
        }
        assertEquals(geminiRequestBody("some-model", "a prompt", AspectRatio.LANDSCAPE), sent)
    }

    @Test
    fun `a 429 followed by a 200 succeeds on the second call`() {
        assertContentEquals(imageBytes, generate(HttpReply(429, "{}"), imageReply))
        assertEquals(2, calls)
    }

    @Test
    fun `three 500 replies fail naming the status after exactly three calls`() {
        val e = assertFailsWith<ImageGenerationException> { generate(HttpReply(500, "oops"), HttpReply(500, "oops"), HttpReply(500, "oops")) }
        assertTrue("HTTP 500" in e.message.orEmpty())
        assertEquals(3, calls)
    }

    @Test
    fun `three replies with no reply at all fail saying Gemini did not reply`() {
        val timedOut = HttpReply(0, "timed out")
        val e = assertFailsWith<ImageGenerationException> { generate(timedOut, timedOut, timedOut) }
        assertTrue("Gemini did not reply" in e.message.orEmpty())
        assertTrue("timed out" in e.message.orEmpty())
        assertEquals(3, calls)
    }

    @Test
    fun `a 400 is not retried and carries the service's error message`() {
        val e = assertFailsWith<ImageGenerationException> {
            generate(HttpReply(400, """{"error": {"code": "INVALID", "message": "Prompt was blocked"}}"""))
        }
        assertTrue("HTTP 400" in e.message.orEmpty())
        assertTrue("Prompt was blocked" in e.message.orEmpty())
        assertEquals(1, calls)
    }

    @Test
    fun `a 400 with the error wrapped in an array gives the message alone`() {
        val body = """
            [{
              "error": {
                "code": 400,
                "message": "API key not valid. Please pass a valid API key.",
                "status": "INVALID_ARGUMENT"
              }
            }]
        """.trimIndent()
        val e = assertFailsWith<ImageGenerationException> { generate(HttpReply(400, body)) }
        assertEquals("Gemini returned HTTP 400: API key not valid. Please pass a valid API key.", e.message)
    }

    @Test
    fun `a 200 without an image fails and quotes the model's text`() {
        val e = assertFailsWith<ImageGenerationException> {
            generate(HttpReply(200, successBody("""{"type": "text", "text": "I cannot draw that"}""")))
        }
        assertTrue("I cannot draw that" in e.message.orEmpty())
    }

    @Test
    fun `a reply that is not JSON fails`() {
        assertFailsWith<ImageGenerationException> { generate(HttpReply(200, "<html>")) }
    }

    @Test
    fun `image data that is not Base64 fails`() {
        assertFailsWith<ImageGenerationException> { generate(HttpReply(200, successBody("""{"type": "image", "data": "!!!"}"""))) }
    }

    @Test
    fun `no reply at all is retried`() {
        assertContentEquals(imageBytes, generate(HttpReply(0, "timed out"), imageReply))
        assertEquals(2, calls)
    }

    @Test
    fun `its id is gemini and it is not a placeholder`() {
        val generator = GeminiImageGenerator { imageReply }
        assertEquals("gemini", generator.id)
        assertFalse(generator.isPlaceholder)
    }
}
