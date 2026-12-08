package io.github.clacy44.creative.pipeline.generate.gemini

import io.github.clacy44.creative.pipeline.generate.FakeProvider
import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.ReferenceImage
import io.github.clacy44.creative.pipeline.generate.geminiImageRequestBody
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
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class GeminiImageGeneratorTest {
    private val imageBytes = byteArrayOf(1, 2, 3, 4)
    private val imageData = Base64.getEncoder().encodeToString(imageBytes)
    private val imageReply = HttpReply(200, successBody("""{"type": "image", "data": "$imageData"}"""))
    private var calls = 0

    private fun successBody(vararg blocks: String): String {
        val content = blocks.joinToString()
        return """{"id": "x", "status": "completed", "steps": [{"type": "model_output", "content": [$content]}], "usage": {}}"""
    }

    private fun generate(vararg replies: HttpReply): ByteArray = runBlocking {
        GeminiImageGenerator(client = FakeProvider.of { replies[calls++] }.imageClient()).generate("a prompt", AspectRatio.SQUARE)
    }

    private val reference = ReferenceImage(byteArrayOf(1, 2, 3, 4, 5), "image/jpeg")

    private fun requestFields(
        prompt: String = "a prompt",
        ratio: AspectRatio = AspectRatio.SQUARE,
        reference: ReferenceImage? = null
    ) = Json.parseToJsonElement(geminiImageRequestBody("some-model", prompt, ratio, reference)).jsonObject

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
    fun `with a reference the input is the prompt text and then the photo as Base64`() {
        val input = requestFields(reference = reference).getValue("input").jsonArray
        assertEquals(2, input.size)
        val text = input[0].jsonObject
        assertEquals(setOf("type", "text"), text.keys)
        assertEquals("text", text.getValue("type").jsonPrimitive.content)
        assertEquals("a prompt", text.getValue("text").jsonPrimitive.content)
        val image = input[1].jsonObject
        assertEquals(setOf("type", "mime_type", "data"), image.keys)
        assertEquals("image", image.getValue("type").jsonPrimitive.content)
        assertEquals("image/jpeg", image.getValue("mime_type").jsonPrimitive.content)
        assertEquals("AQIDBAU=", image.getValue("data").jsonPrimitive.content)
    }

    @Test
    fun `a large reference is Base64 with padding and no line breaks`() {
        val big = ReferenceImage(ByteArray(5000) { it.toByte() }, "image/png")
        val data = requestFields(reference = big)
            .getValue("input")
            .jsonArray[1]
            .jsonObject
            .getValue("data")
            .jsonPrimitive.content
        assertContentEquals(big.bytes, Base64.getDecoder().decode(data))
        assertFalse('\n' in data || '\r' in data)
        assertTrue(data.endsWith("="), "5000 bytes leave a remainder, so the text is padded")
    }

    @Test
    fun `a reference changes only the input`() {
        val without = requestFields()
        val with = requestFields(reference = reference)
        assertEquals(without.keys, with.keys)
        assertEquals(without.filterKeys { it != "input" }, with.filterKeys { it != "input" })
    }

    @Test
    fun `without a reference the input is the prompt string`() {
        assertEquals(
            """{"model":"some-model","input":"a prompt","response_format":{"type":"image","mime_type":"image/jpeg","aspect_ratio":"1:1","image_size":"2K"}}""",
            geminiImageRequestBody("some-model", "a prompt", AspectRatio.SQUARE, null)
        )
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
        val thoughtData = Base64.getEncoder().encodeToString(byteArrayOf(9))
        val body = """{"status": "completed", "steps": [
            {"type": "thought", "content": [{"type": "image", "data": "$thoughtData"}]},
            {"type": "model_output", "content": [
            {"type": "text", "text": "Here you go"},
            {"type": "image", "data": "$imageData", "mime_type": "image/jpeg"}]}],
            "extra": 1}"""
        assertContentEquals(imageBytes, generate(HttpReply(200, body)))
    }

    @Test
    fun `generate sends the request body for its model, prompt and ratio`() {
        var sent = ""
        runBlocking {
            GeminiImageGenerator("some-model", client = FakeProvider.of { body ->
                sent = body
                imageReply
            }.imageClient()).generate("a prompt", AspectRatio.LANDSCAPE)
        }
        assertEquals(
            Json.parseToJsonElement(geminiImageRequestBody("some-model", "a prompt", AspectRatio.LANDSCAPE)),
            Json.parseToJsonElement(sent)
        )
    }

    @Test
    fun `generate sends the reference photo in the request body`() {
        var sent = ""
        runBlocking {
            GeminiImageGenerator("some-model", client = FakeProvider.of { body ->
                sent = body
                imageReply
            }.imageClient()).generate("a prompt", AspectRatio.SQUARE, reference)
        }
        assertEquals(
            Json.parseToJsonElement(geminiImageRequestBody("some-model", "a prompt", AspectRatio.SQUARE, reference)),
            Json.parseToJsonElement(sent)
        )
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
        val body = successBody("""{"type": "image", "data": "!!!"}""")
        assertFailsWith<ImageGenerationException> { generate(HttpReply(200, body)) }
    }

    @Test
    fun `its id is gemini and it is not a placeholder`() {
        val generator = GeminiImageGenerator(client = FakeProvider.replying(imageReply).imageClient())
        assertEquals("gemini", generator.id)
        assertFalse(generator.isPlaceholder)
    }

    @Test
    fun `it can use a reference photo`() = assertTrue(GeminiImageGenerator(client = FakeProvider.replying(imageReply).imageClient()).usesReference)
}
