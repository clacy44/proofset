package io.github.clacy44.creative.pipeline.generate.openai

import io.github.clacy44.creative.pipeline.generate.AnswerSchema
import io.github.clacy44.creative.pipeline.generate.FakeProvider
import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.LayoutCallFacts
import io.github.clacy44.creative.pipeline.generate.LayoutCutOff
import io.github.clacy44.creative.pipeline.generate.LayoutDeclined
import io.github.clacy44.creative.pipeline.generate.LayoutNone
import io.github.clacy44.creative.pipeline.generate.LayoutReply
import io.github.clacy44.creative.pipeline.generate.LayoutText
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import io.github.clacy44.creative.pipeline.generate.SchemaDroppedFailure
import io.github.clacy44.creative.pipeline.generate.TEST_KEY
import io.github.clacy44.creative.pipeline.generate.gemini.RateLimitedFailure
import io.github.clacy44.creative.pipeline.generate.providerFailure
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** The writer of layout plans on the OpenAI Responses API, over scripted replies: no network is touched. */
class OpenAiLayoutWriterTest {
    /** The plan a recorded Gemini answer holds, as the text the model wrote. */
    private fun resource(name: String): String {
        val recorded = (javaClass.getResourceAsStream("/layout-answers/$name.json") ?: error("no recorded answer $name")).use { String(it.readAllBytes(), Charsets.UTF_8) }

        return Json.parseToJsonElement(recorded).jsonObject.getValue("steps").jsonArray.first().jsonObject
            .getValue("content").jsonArray.first().jsonObject.getValue("text").jsonPrimitive.content
    }

    private fun message(text: String) = buildJsonObject {
        put("type", "message")
        put("id", "msg_1")
        put("status", "completed")
        put("role", "assistant")
        put("content", buildJsonArray { add(buildJsonObject { put("type", "output_text"); put("text", text); put("annotations", buildJsonArray { }) }) })
    }

    private fun refusal(text: String) = buildJsonObject {
        put("type", "message")
        put("id", "msg_1")
        put("status", "completed")
        put("role", "assistant")
        put("content", buildJsonArray { add(buildJsonObject { put("type", "refusal"); put("refusal", text) }) })
    }

    private fun response(vararg output: JsonObject, status: String = "completed", incomplete: String? = null, usage: String? = null): HttpReply {
        val body = buildJsonObject {
            put("id", "resp_1")
            put("object", "response")
            put("created_at", 1)
            put("status", status)
            put("model", "some-model")
            put("output", buildJsonArray { output.forEach { add(it) } })
            incomplete?.let { put("incomplete_details", buildJsonObject { put("reason", it) }) }
        }.toString()
        return HttpReply(200, if (usage == null) body else body.dropLast(1) + ",\"usage\":" + usage + "}")
    }

    private fun reply(text: String, status: String = "completed", usage: String? = null) = response(message(text), status = status, usage = usage)

    private class Script(private vararg val replies: HttpReply) {
        val bodies = mutableListOf<String>()
        fun send(body: String): HttpReply = replies[minOf(bodies.size, replies.size - 1)].also { bodies += body }
    }

    private fun writerOf(script: Script, thinking: String = "medium"): OpenAiLayoutWriter {
        val provider = FakeProvider.of { script.send(it) }
        return OpenAiLayoutWriter("some-model", thinking = thinking, client = provider.openAiText())
    }

    private fun write(script: Script): LayoutReply = runBlocking { writerOf(script).write("the rules", "the request") }

    private fun fail(script: Script): ImageGenerationException = assertFailsWith { write(script) }

    private fun summaryOf(e: Throwable): String = assertNotNull(e.providerFailure).summary

    private fun bodyOf(script: Script, at: Int = 0): JsonObject = Json.parseToJsonElement(script.bodies[at]).jsonObject

    // The request.

    @Test
    fun `the request names the model, holds the instructions and the prompt apart, asks for the strict schema and keeps nothing on the provider's side`() {
        val script = Script(reply("{}"))
        write(script)
        val body = bodyOf(script)
        assertEquals(setOf("model", "instructions", "input", "store", "max_output_tokens", "reasoning", "text"), body.keys)
        assertEquals("some-model", body.getValue("model").jsonPrimitive.content)
        assertEquals("the rules", body.getValue("instructions").jsonPrimitive.content)
        assertEquals("the request", body.getValue("input").jsonPrimitive.content)
        assertEquals("false", body.getValue("store").jsonPrimitive.content)
        assertEquals(65536, body.getValue("max_output_tokens").jsonPrimitive.content.toInt())
        assertEquals("medium", body.getValue("reasoning").jsonObject.getValue("effort").jsonPrimitive.content)
        val format = body.getValue("text").jsonObject.getValue("format").jsonObject
        assertEquals("json_schema", format.getValue("type").jsonPrimitive.content)
        assertEquals("layout_plan", format.getValue("name").jsonPrimitive.content)
        assertEquals("true", format.getValue("strict").jsonPrimitive.content)
        assertEquals(openAiPlanSchema(), format.getValue("schema").jsonObject)
    }

    @Test
    fun `the key goes in the Authorization header and nowhere else, and the request goes to the responses path of the base address`() {
        val provider = FakeProvider.replying(reply("{}"))
        runBlocking { OpenAiLayoutWriter("some-model", client = provider.openAiText()).write("the rules", "the request") }
        val received = provider.received.single()
        assertEquals("/v1/responses", received.path)
        assertEquals(listOf("Bearer $TEST_KEY"), received.header("Authorization"))
        assertTrue(received.everything.filterNot { it == "Bearer $TEST_KEY" }.none { it.contains(TEST_KEY) })
    }

    @Test
    fun `the reasoning effort is the writer's level, or the call's own when it asks for one, and a word that is no level is refused`() {
        val script = Script(reply("{}"))
        runBlocking { writerOf(script, thinking = "high").write("the rules", "the request") }
        assertEquals("high", bodyOf(script).getValue("reasoning").jsonObject.getValue("effort").jsonPrimitive.content)
        val lower = Script(reply("{}"))
        runBlocking { writerOf(lower, thinking = "high").write("the rules", "the request", thinking = "medium") }
        assertEquals("medium", bodyOf(lower).getValue("reasoning").jsonObject.getValue("effort").jsonPrimitive.content)
        assertEquals("high", writerOf(lower, thinking = "high").thinkingLevel)
        assertFailsWith<IllegalArgumentException> { writerOf(lower, thinking = "minimal") }
        assertFailsWith<IllegalArgumentException> { runBlocking { writerOf(lower).write("the rules", "the request", thinking = "extreme") } }
    }

    @Test
    fun `a request with pictures holds one user message with the text and then each picture, in order, as a data URL`() {
        val one = byteArrayOf(1, 2, 3, 4)
        val two = ByteArray(300) { (it * 7).toByte() }
        val script = Script(reply("{}"))
        runBlocking {
            writerOf(script).write(
                "the rules",
                "the request",
                listOf(PromptPicture(one, "image/png", "picture 1: product 1"), PromptPicture(two, "image/png", "picture 2: product 2"))
            )
        }
        val input = bodyOf(script).getValue("input").jsonArray.single().jsonObject
        assertEquals("user", input.getValue("role").jsonPrimitive.content)
        val content = input.getValue("content").jsonArray.map { it.jsonObject }
        assertEquals(listOf("input_text", "input_image", "input_image"), content.map { it.getValue("type").jsonPrimitive.content })
        assertEquals("the request", content[0].getValue("text").jsonPrimitive.content)
        assertContentEquals(
            listOf(one, two).map { "data:image/png;base64," + Base64.getEncoder().encodeToString(it) },
            content.drop(1).map { it.getValue("image_url").jsonPrimitive.content }
        )
        assertFalse(script.bodies.single().contains("picture 1: product 1"), "the labels are for the records, not for the provider")
    }

    // The reply.

    @Test
    fun `a completed answer is its text, with the status and the usage counts exactly as sent`() {
        val usage = """{"input_tokens": 100, "output_tokens": 2000, "output_tokens_details": {"reasoning_tokens": 700}, "total_tokens": 2100}"""
        val answer = assertIs<LayoutText>(write(Script(reply("{\"a\": 1}", usage = usage))))
        assertEquals("{\"a\": 1}", answer.text)
        assertFalse(answer.schemaDropped)
        assertEquals(LayoutCallFacts(status = "completed", inputTokens = 100, outputTokens = 2000, thoughtTokens = 700, totalTokens = 2100), answer.facts)
    }

    @Test
    fun `a reply with no usage has no counts, and a negative count is left out`() {
        assertEquals(LayoutCallFacts(status = "completed"), assertIs<LayoutText>(write(Script(reply("{}")))).facts)
        val usage = """{"input_tokens": -1, "output_tokens": 5, "total_tokens": 5}"""
        assertEquals(
            LayoutCallFacts(status = "completed", outputTokens = 5, totalTokens = 5),
            assertIs<LayoutText>(write(Script(reply("{}", usage = usage)))).facts
        )
    }

    @Test
    fun `the text of several messages is joined, and a thought or a tool call in the output is not the answer`() {
        val thought = buildJsonObject { put("type", "reasoning"); put("id", "rs_1"); put("summary", buildJsonArray { }) }
        val answer = assertIs<LayoutText>(write(Script(response(thought, message("{\"a\""), message(": 1}")))))
        assertEquals("{\"a\": 1}", answer.text)
    }

    @Test
    fun `an answer that ran out of tokens is cut off, with what there was of its text`() {
        val cut = assertIs<LayoutCutOff>(write(Script(response(message("{\"na"), status = "incomplete", incomplete = "max_output_tokens"))))
        assertEquals("{\"na", cut.text)
        assertEquals("incomplete", cut.facts.status)
        assertTrue(assertIs<LayoutCutOff>(write(Script(response(status = "incomplete", incomplete = "max_output_tokens")))).text.isEmpty())
    }

    @Test
    fun `a refusal and an answer the filter stopped are declined, in the studio's own sentence and never the model's words`() {
        val refused = assertIs<LayoutDeclined>(write(Script(response(refusal("I will not say why this is private")))))
        assertEquals("OpenAI declined to write this layout.", refused.sentence)
        val filtered = assertIs<LayoutDeclined>(write(Script(response(message(""), status = "incomplete", incomplete = "content_filter"))))
        assertEquals("OpenAI declined to write this layout.", filtered.sentence)
        assertFalse(refused.facts.toString().contains("private"))
    }

    @Test
    fun `a cast that is declined says what was declined, and a plan or a direction that is declined says what it did before`() {
        val refusal = response(refusal("I will not say why this is private"))
        val cast = assertIs<LayoutDeclined>(ask(writerOf(Script(refusal)), AnswerSchema.CAST))
        val filtered = assertIs<LayoutDeclined>(
            ask(writerOf(Script(response(message(""), status = "incomplete", incomplete = "content_filter"))), AnswerSchema.CAST)
        )

        assertEquals("OpenAI declined to choose the designs' systems.", cast.sentence)
        assertEquals("OpenAI declined to choose the designs' systems.", filtered.sentence)
        assertEquals("OpenAI declined to write this layout.", assertIs<LayoutDeclined>(ask(writerOf(Script(refusal)), AnswerSchema.DIRECTION)).sentence)
        assertEquals("OpenAI declined to write this layout.", assertIs<LayoutDeclined>(ask(writerOf(Script(refusal)), AnswerSchema.PLAN)).sentence)
        assertFalse(cast.facts.toString().contains("private"))
    }

    @Test
    fun `a completed answer with no text and no refusal is none`() {
        assertIs<LayoutNone>(write(Script(response())))
        assertIs<LayoutNone>(write(Script(reply("  \n"))))
    }

    @Test
    fun `a status that is neither completed nor incomplete is a failed call, told by a status word of letters only`() {
        assertEquals("OpenAI returned status failed", summaryOf(fail(Script(reply("{}", status = "failed")))))
        assertEquals("OpenAI returned status in_progress", summaryOf(fail(Script(reply("{}", status = "in_progress")))))
        assertEquals("OpenAI returned status blockedscriptbecause", summaryOf(fail(Script(reply("{}", status = "blocked<script> because")))))
    }

    @Test
    fun `a reply that is not the JSON of a response is told as unreadable, and a body of another shape is no answer`() {
        assertEquals("OpenAI sent a reply that could not be read", summaryOf(fail(Script(HttpReply(200, "<html>")))))
        assertEquals("OpenAI returned status no reason given", summaryOf(fail(Script(HttpReply(200, "{}")))))
    }

    @Test
    fun `a plan written under the schema is read by the same code as one from Gemini`() {
        val text = resource("good-arch-golden")
        val answer = assertIs<LayoutText>(write(Script(reply(text))))
        val own = assertIs<PlanResult.Ok<*>>(decodePlan(text)).value
        assertEquals(own, assertIs<PlanResult.Ok<*>>(decodePlan(answer.text)).value)
    }

    // The failures.

    @Test
    fun `a 429 is a rate limit, is sent once, and is told by its status line only`() {
        val provider = FakeProvider.replying(HttpReply(429, """{"error": {"message": "Rate limit reached for the key", "type": "requests"}}"""))
        val e = assertFailsWith<RateLimitedFailure> { runBlocking { OpenAiLayoutWriter("some-model", client = provider.openAiText()).write("a", "b") } }
        assertEquals("OpenAI returned HTTP 429", summaryOf(e))
        assertEquals(1, provider.received.size)
        assertEquals("Rate limit reached for the key", e.providerFailure?.reason)
    }

    @Test
    fun `no reply and a server error are sent again twice, the third failure being the call's, and a later answer is read`() {
        val down = FakeProvider.replying(HttpReply(500, "{}"))
        val e = assertFailsWith<ImageGenerationException> { runBlocking { OpenAiLayoutWriter("some-model", client = down.openAiText()).write("a", "b") } }
        assertEquals("OpenAI returned HTTP 500", summaryOf(e))
        assertEquals(3, down.received.size)
        val flaky = FakeProvider.replying(HttpReply(503, "{}"), reply("{}"))
        assertIs<LayoutText>(runBlocking { OpenAiLayoutWriter("some-model", client = flaky.openAiText()).write("a", "b") })
        assertEquals(2, flaky.received.size)
        val silent = FakeProvider.replying(HttpReply(0, ""))
        assertEquals("OpenAI did not reply", summaryOf(assertFailsWith<ImageGenerationException> { runBlocking { OpenAiLayoutWriter("some-model", client = silent.openAiText()).write("a", "b") } }))
        assertEquals(3, silent.received.size)
    }

    @Test
    fun `a 401 or a 400 that does not name the schema is not sent again and is told by its status`() {
        val key = FakeProvider.replying(HttpReply(401, """{"error": {"message": "Incorrect API key provided"}}"""))
        assertEquals("OpenAI returned HTTP 401", summaryOf(assertFailsWith<ImageGenerationException> { runBlocking { OpenAiLayoutWriter("some-model", client = key.openAiText()).write("a", "b") } }))
        assertEquals(1, key.received.size)
        val bad = FakeProvider.replying(HttpReply(400, """{"error": {"message": "Unsupported value for the effort"}}"""))
        val e = assertFailsWith<ImageGenerationException> { runBlocking { OpenAiLayoutWriter("some-model", client = bad.openAiText()).write("a", "b") } }
        assertFalse(e is SchemaDroppedFailure)
        assertEquals(1, bad.received.size)
    }

    // The schema.

    private fun formatSent(script: Script, at: Int): JsonObject? = bodyOf(script, at)["text"]?.jsonObject?.getValue("format")?.jsonObject

    private fun ask(writer: OpenAiLayoutWriter, answer: AnswerSchema): LayoutReply =
        runBlocking { writer.write("the rules", "the request", schema = answer) }

    @Test
    fun `a call that asks for a direction sends the direction's schema, and one that asks for a plan, or says nothing, the plan's`() {
        val script = Script(reply("{}"))
        val writer = writerOf(script)
        ask(writer, AnswerSchema.DIRECTION)
        ask(writer, AnswerSchema.PLAN)
        runBlocking { writer.write("the rules", "the request") }
        assertEquals(openAiDirectionSchema(), formatSent(script, 0)?.getValue("schema"))
        assertEquals(openAiPlanSchema(), formatSent(script, 1)?.getValue("schema"))
        assertEquals(openAiPlanSchema(), formatSent(script, 2)?.getValue("schema"))
        assertNotEquals(openAiPlanSchema(), openAiDirectionSchema())
        assertEquals("true", formatSent(script, 0)?.getValue("strict")?.jsonPrimitive?.content)
    }

    @Test
    fun `the schema goes under the name of its kind of answer, layout_plan for a plan and art_direction for a direction`() {
        val script = Script(reply("{}"))
        val writer = writerOf(script)
        ask(writer, AnswerSchema.DIRECTION)
        ask(writer, AnswerSchema.PLAN)
        runBlocking { writer.write("the rules", "the request") }
        assertEquals("art_direction", formatSent(script, 0)?.getValue("name")?.jsonPrimitive?.content)
        assertEquals("layout_plan", formatSent(script, 1)?.getValue("name")?.jsonPrimitive?.content)
        assertEquals("layout_plan", formatSent(script, 2)?.getValue("name")?.jsonPrimitive?.content)
    }

    @Test
    fun `a refused direction schema leaves the plan schema sent, and a refused plan schema leaves the direction schema sent`() {
        val message = "Invalid schema for response_format 'layout_plan'"
        val refusal = HttpReply(400, """{"error": {"message": "$message", "code": "invalid_json_schema"}}""")

        val directionRefused = Script(refusal, reply("{}"))
        val writer = writerOf(directionRefused)
        assertTrue(ask(writer, AnswerSchema.DIRECTION).schemaDropped)
        assertFalse(ask(writer, AnswerSchema.PLAN).schemaDropped)
        assertTrue(ask(writer, AnswerSchema.DIRECTION).schemaDropped)
        assertEquals(4, directionRefused.bodies.size, "the refused ask, its resend, the plan, and the direction without its schema")
        assertEquals(openAiDirectionSchema(), formatSent(directionRefused, 0)?.getValue("schema"))
        assertNull(formatSent(directionRefused, 1))
        assertEquals(openAiPlanSchema(), formatSent(directionRefused, 2)?.getValue("schema"))
        assertNull(formatSent(directionRefused, 3))

        val planRefused = Script(refusal, reply("{}"))
        val other = writerOf(planRefused)
        assertTrue(ask(other, AnswerSchema.PLAN).schemaDropped)
        assertFalse(ask(other, AnswerSchema.DIRECTION).schemaDropped)
        assertTrue(ask(other, AnswerSchema.PLAN).schemaDropped)
        assertEquals(4, planRefused.bodies.size)
        assertEquals(openAiPlanSchema(), formatSent(planRefused, 0)?.getValue("schema"))
        assertNull(formatSent(planRefused, 1))
        assertEquals(openAiDirectionSchema(), formatSent(planRefused, 2)?.getValue("schema"))
        assertNull(formatSent(planRefused, 3))
    }

    @Test
    fun `a call that asks for a cast sends the cast's schema under request_cast, and a refused cast schema leaves the plan and direction schemas sent`() {
        val script = Script(reply("{}"))
        ask(writerOf(script), AnswerSchema.CAST)
        assertEquals(openAiCastSchema(), formatSent(script, 0)?.getValue("schema"))
        assertEquals("request_cast", formatSent(script, 0)?.getValue("name")?.jsonPrimitive?.content)
        assertNotEquals(openAiPlanSchema(), openAiCastSchema())
        assertNotEquals(openAiDirectionSchema(), openAiCastSchema())

        val message = "Invalid schema for response_format 'request_cast'"
        val refused = Script(HttpReply(400, """{"error": {"message": "$message", "code": "invalid_json_schema"}}"""), reply("{}"))
        val writer = writerOf(refused)
        assertTrue(ask(writer, AnswerSchema.CAST).schemaDropped)
        assertFalse(ask(writer, AnswerSchema.PLAN).schemaDropped)
        assertFalse(ask(writer, AnswerSchema.DIRECTION).schemaDropped)
        assertEquals(4, refused.bodies.size, "the refused ask, its resend, the plan and the direction")
        assertEquals(openAiCastSchema(), formatSent(refused, 0)?.getValue("schema"))
        assertNull(formatSent(refused, 1))
        assertEquals(openAiPlanSchema(), formatSent(refused, 2)?.getValue("schema"))
        assertEquals(openAiDirectionSchema(), formatSent(refused, 3)?.getValue("schema"))
    }

    @Test
    fun `a 400 that names the schema is asked again once without it, the answer says so, and no later call sends the schema`() {
        val refusal = """{"error": {"message": "Invalid schema for response_format 'layout_plan': see https://example.test/doc", "code": "invalid_json_schema"}}"""
        val script = Script(HttpReply(400, refusal), reply("{}"), reply("{}"))
        val writer = writerOf(script)
        val first = assertIs<LayoutText>(runBlocking { writer.write("the rules", "the request") })
        assertTrue(first.schemaDropped)
        assertEquals("Invalid schema for response_format 'layout_plan': see [link removed]", first.facts.schemaRefusal)
        assertNotNull(bodyOf(script, 0)["text"])
        assertNull(bodyOf(script, 1)["text"], "the second request has no format")
        val second = assertIs<LayoutText>(runBlocking { writer.write("the rules", "the request") })
        assertTrue(second.schemaDropped)
        assertNull(second.facts.schemaRefusal, "this call did not have its schema refused")
        assertEquals(3, script.bodies.size)
        assertNull(bodyOf(script, 2)["text"])
    }

    @Test
    fun `a call that fails after its schema was dropped is a schema-dropped failure holding the failure it came to`() {
        val refusal = """{"error": {"message": "Invalid schema for response_format", "code": "invalid_json_schema"}}"""
        val provider = FakeProvider.replying(HttpReply(400, refusal), HttpReply(401, "{}"))
        val e = assertFailsWith<SchemaDroppedFailure> { runBlocking { OpenAiLayoutWriter("some-model", client = provider.openAiText()).write("a", "b") } }
        assertEquals("OpenAI returned HTTP 401", summaryOf(e.original))
        assertEquals("Invalid schema for response_format", e.schemaRefusal)
    }

    @Test
    fun `its id is openai and its model and level are the ones it was built with`() {
        val writer = writerOf(Script(reply("{}")))
        assertEquals("openai", writer.id)
        assertEquals("some-model", writer.model)
        assertEquals("medium", writer.thinkingLevel)
        assertEquals("gpt-6.2-sol", DEFAULT_OPENAI_LAYOUT_MODEL)
    }
}
