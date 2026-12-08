package io.github.clacy44.creative.pipeline.generate.openai

import io.github.clacy44.creative.pipeline.generate.FakeProvider
import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.openAiRequestBody
import io.github.clacy44.creative.pipeline.model.AspectRatio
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

class OpenAiImageGeneratorTest {
    private val imageBytes = byteArrayOf(1, 2, 3, 4)
    private val imageData = Base64.getEncoder().encodeToString(imageBytes)
    private val imageReply = HttpReply(200, """{"created": 1, "data": [{"b64_json": "$imageData"}], "usage": {}}""")
    private var calls = 0

    private fun generate(vararg replies: HttpReply): ByteArray = runBlocking {
        OpenAiImageGenerator(client = FakeProvider.of { replies[calls++] }.openAi()).generate("a prompt", AspectRatio.SQUARE)
    }

    private fun requestFields(prompt: String = "a prompt", ratio: AspectRatio = AspectRatio.SQUARE) =
        Json.parseToJsonElement(openAiRequestBody("some-model", prompt, ratio)).jsonObject

    @Test
    fun `the request body carries exactly the model, prompt, size and output format`() {
        val fields = requestFields()
        assertEquals(setOf("model", "prompt", "size", "output_format"), fields.keys)
        assertEquals("some-model", fields.getValue("model").jsonPrimitive.content)
        assertEquals("a prompt", fields.getValue("prompt").jsonPrimitive.content)
        assertEquals("jpeg", fields.getValue("output_format").jsonPrimitive.content)
    }

    @Test
    fun `every ratio gets a size that is exact, a multiple of 16 and at least the output size`() {
        AspectRatio.entries.forEach { ratio ->
            val size = requestFields(ratio = ratio).getValue("size").jsonPrimitive.content
            val (width, height) = size.split("x").map { it.toInt() }
            assertEquals(size, openAiSize(ratio))
            assertEquals(0, width % 16, "width of $size")
            assertEquals(0, height % 16, "height of $size")
            assertEquals(height * ratio.width, width * ratio.height, "ratio of $size")
            assertTrue(width >= ratio.width && height >= ratio.height, "$size is smaller than the output")
        }
    }

    @Test
    fun `a prompt with quotes and a newline survives as valid JSON`() {
        val prompt = "She said \"hi\"\nthen left"
        assertEquals(prompt, requestFields(prompt).getValue("prompt").jsonPrimitive.content)
    }

    @Test
    fun `a successful reply returns the image bytes and ignores unknown fields`() {
        val body = """{"created": 1, "data": [{"b64_json": "$imageData", "revised_prompt": "x"}], "extra": {"a": 1}}"""
        assertContentEquals(imageBytes, generate(HttpReply(200, body)))
    }

    @Test
    fun `generate sends the request body for its model, prompt and ratio`() {
        var sent = ""
        runBlocking {
            OpenAiImageGenerator("some-model", client = FakeProvider.of { body ->
                sent = body
                imageReply
            }.openAi()).generate("a prompt", AspectRatio.LANDSCAPE)
        }
        assertEquals(
            Json.parseToJsonElement(openAiRequestBody("some-model", "a prompt", AspectRatio.LANDSCAPE)),
            Json.parseToJsonElement(sent)
        )
    }

    @Test
    fun `an empty data array, a missing data field and an entry without b64_json all mean no image`() {
        listOf("""{"data": []}""", """{"created": 1}""", """{"data": [{"url": "x"}]}""").forEach { body ->
            calls = 0
            val e = assertFailsWith<ImageGenerationException> { generate(HttpReply(200, body)) }
            assertEquals("OpenAI returned no image", e.message)
        }
    }

    @Test
    fun `image data that is not Base64 fails with its own message`() {
        val e = assertFailsWith<ImageGenerationException> { generate(
            HttpReply(
                200,
                """{"data": [{"b64_json": "!!!"}]}"""
            )
        ) }
        assertEquals("OpenAI sent image data that is not valid Base64", e.message)
    }

    @Test
    fun `a reply that is not JSON fails saying it could not be read`() {
        val e = assertFailsWith<ImageGenerationException> { generate(HttpReply(200, "<html>")) }
        assertEquals("OpenAI sent a reply that could not be read", e.message)
    }

    @Test
    fun `a 401 is not retried and gives the service's message`() {
        val body = """{"error": {"message": "Incorrect API key provided", "type": "invalid_request_error"}}"""
        val e = assertFailsWith<ImageGenerationException> { generate(HttpReply(401, body)) }
        assertEquals("OpenAI returned HTTP 401: Incorrect API key provided", e.message)
        assertEquals(1, calls)
    }

    @Test
    fun `a server error is sent again by the SDK, at most twice more, and a later answer is read`() {
        val busy = FakeProvider.replying(HttpReply(503, "{}"), imageReply)
        assertContentEquals(imageBytes, runBlocking { OpenAiImageGenerator(client = busy.openAi()).generate("a prompt", AspectRatio.SQUARE) })
        assertEquals(2, busy.received.size)
        val down = FakeProvider.replying(HttpReply(500, "{}"))
        assertFailsWith<ImageGenerationException> { runBlocking { OpenAiImageGenerator(client = down.openAi()).generate("a prompt", AspectRatio.SQUARE) } }
        assertEquals(3, down.received.size, "the first request and two more")
    }

    @Test
    fun `no reply is told as such, and a 429 is sent again as the SDK says`() {
        val silent = FakeProvider.replying(HttpReply(0, "x"))
        val e = assertFailsWith<ImageGenerationException> { runBlocking { OpenAiImageGenerator(client = silent.openAi()).generate("a prompt", AspectRatio.SQUARE) } }
        assertEquals("OpenAI did not reply", e.message)
        val limited = FakeProvider.replying(HttpReply(429, "{}"), imageReply)
        assertContentEquals(imageBytes, runBlocking { OpenAiImageGenerator(client = limited.openAi()).generate("a prompt", AspectRatio.SQUARE) })
    }

    @Test
    fun `its id is openai and it is not a placeholder`() {
        val generator = OpenAiImageGenerator(client = FakeProvider.replying(imageReply).openAi())
        assertEquals("openai", generator.id)
        assertFalse(generator.isPlaceholder)
    }

    @Test
    fun `it cannot use a reference photo`() = assertFalse(OpenAiImageGenerator(client = FakeProvider.replying(imageReply).openAi()).usesReference)
}
