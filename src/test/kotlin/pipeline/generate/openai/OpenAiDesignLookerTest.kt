package io.github.clacy44.creative.pipeline.generate.openai

import io.github.clacy44.creative.pipeline.generate.FakeProvider
import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.generate.LookClean
import io.github.clacy44.creative.pipeline.generate.LookFailed
import io.github.clacy44.creative.pipeline.generate.LookFault
import io.github.clacy44.creative.pipeline.generate.LookFinding
import io.github.clacy44.creative.pipeline.generate.LookFound
import io.github.clacy44.creative.pipeline.generate.LookRateLimited
import io.github.clacy44.creative.pipeline.generate.LookResult
import io.github.clacy44.creative.pipeline.generate.LookUnusable
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** The looker at finished renders of a design on the OpenAI Responses API, over scripted replies: no network is touched. */
class OpenAiDesignLookerTest {
    private val sizes = listOf("Half-page 300x600", "Portrait social 1080x1350", "Square social 1080x1080")
    private val pictures = listOf(1, 2, 3).map { n -> PromptPicture(ByteArray(300) { (it * 17 + n * 5).toByte() }, "image/png", "look $n: secret label $n") }

    private fun reply(text: String, status: String = "completed", incomplete: String? = null) = HttpReply(200, buildJsonObject {
        put("id", "resp_1")
        put("object", "response")
        put("created_at", 1)
        put("status", status)
        put("output", buildJsonArray {
            add(buildJsonObject {
                put("type", "message")
                put("id", "msg_1")
                put("status", "completed")
                put("role", "assistant")
                put("content", buildJsonArray { add(buildJsonObject { put("type", "output_text"); put("text", text); put("annotations", buildJsonArray { }) }) })
            })
        })
        incomplete?.let { put("incomplete_details", buildJsonObject { put("reason", it) }) }
    }.toString())

    private fun look(provider: FakeProvider): LookResult = runBlocking {
        OpenAiDesignLooker("some-model", client = provider.openAiText()).look(pictures, sizes)
    }

    @Test
    fun `the request holds the model, the system text, the prompt word for word, the three pictures in order, low effort, the output budget and no schema`() {
        val provider = FakeProvider.replying(reply("""{"faults":[]}"""))
        look(provider)
        val body = Json.parseToJsonElement(provider.received.single().body).jsonObject
        assertEquals(setOf("model", "instructions", "input", "store", "max_output_tokens", "reasoning"), body.keys)
        assertEquals("You check finished advertising creatives for four visible faults. Answer only JSON.", body.getValue("instructions").jsonPrimitive.content)
        assertEquals("low", body.getValue("reasoning").jsonObject.getValue("effort").jsonPrimitive.content)
        assertEquals(8192, body.getValue("max_output_tokens").jsonPrimitive.content.toInt())
        val content = body.getValue("input").jsonArray.single().jsonObject.getValue("content").jsonArray.map { it.jsonObject }
        assertEquals(listOf("input_text", "input_image", "input_image", "input_image"), content.map { it.getValue("type").jsonPrimitive.content })
        assertEquals(
            Files.readString(Path.of("src/test/resources/look-prompts/look-user-three-sizes.txt")),
            content[0].getValue("text").jsonPrimitive.content
        )
        assertEquals(
            pictures.map { "data:image/png;base64," + Base64.getEncoder().encodeToString(it.bytes) },
            content.drop(1).map { it.getValue("image_url").jsonPrimitive.content }
        )
        assertFalse(provider.received.single().body.contains("secret label"))
    }

    @Test
    fun `no fault is clean, and named faults are found in the order given with none twice`() {
        assertIs<LookClean>(look(FakeProvider.replying(reply("""{"faults":[]}"""))))
        val found = assertIs<LookFound>(
            look(FakeProvider.replying(reply("""{"faults":[{"picture":2,"fault":"sliver"},{"picture":1,"fault":"emptyEnd"},{"picture":2,"fault":"sliver"}]}""")))
        )
        assertEquals(listOf(LookFinding(2, LookFault.SLIVER), LookFinding(1, LookFault.EMPTY_END)), found.findings)
        assertEquals("completed", found.facts.status)
    }

    @Test
    fun `an answer that is no list of faults, or names one that is not on the list, is unusable`() {
        assertEquals("The answer was not the expected form.", assertIs<LookUnusable>(look(FakeProvider.replying(reply("""{"found":[]}""")))).sentence)
        assertEquals(
            "The answer named a fault or a picture that is not on the list.",
            assertIs<LookUnusable>(look(FakeProvider.replying(reply("""{"faults":[{"picture":9,"fault":"sliver"}]}""")))).sentence
        )
    }

    @Test
    fun `a cut-off answer, a declined one and a status that is no answer are told by the studio's own sentences`() {
        assertEquals("The answer was cut off before its end.", assertIs<LookUnusable>(look(FakeProvider.replying(reply("{", "incomplete", "max_output_tokens")))).sentence)
        assertEquals("OpenAI declined to look at these pictures.", assertIs<LookUnusable>(look(FakeProvider.replying(reply("", "incomplete", "content_filter")))).sentence)
        assertEquals("OpenAI returned status failed", assertIs<LookFailed>(look(FakeProvider.replying(reply("{}", "failed")))).sentence)
    }

    @Test
    fun `a 429 is a rate limit and is sent once, and a failed reply is told by its status line`() {
        val limited = FakeProvider.replying(HttpReply(429, "{}"))
        assertIs<LookRateLimited>(look(limited))
        assertEquals(1, limited.received.size)
        assertEquals("OpenAI returned HTTP 400", assertIs<LookFailed>(look(FakeProvider.replying(HttpReply(400, """{"error":{"message":"x"}}""")))).sentence)
        val server = FakeProvider.replying(HttpReply(500, "{}"))
        assertEquals("OpenAI returned HTTP 500", assertIs<LookFailed>(look(server)).sentence)
        assertEquals(3, server.received.size)
    }

    @Test
    fun `nothing to look at is a failed look that sends nothing`() {
        val provider = FakeProvider.replying(reply("{}"))
        val client = provider.openAiText()
        assertEquals("There is nothing to look at.", assertIs<LookFailed>(runBlocking { OpenAiDesignLooker("m", client = client).look(emptyList(), emptyList()) }).sentence)
        assertEquals("There is nothing to look at.", assertIs<LookFailed>(runBlocking { OpenAiDesignLooker("m", client = client).look(pictures, sizes.dropLast(1)) }).sentence)
        assertEquals(0, provider.received.size)
    }

    @Test
    fun `its id is openai and its level is low`() {
        val looker = OpenAiDesignLooker("m", client = FakeProvider.replying(reply("{}")).openAiText())
        assertEquals("openai", looker.id)
        assertEquals("low", looker.thinkingLevel)
    }
}
