package io.github.clacy44.creative.pipeline.generate.gemini

import io.github.clacy44.creative.pipeline.generate.AnswerSchema
import io.github.clacy44.creative.pipeline.generate.FakeProvider
import io.github.clacy44.creative.pipeline.generate.HoldingServer
import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.LayoutCallFacts
import io.github.clacy44.creative.pipeline.generate.LayoutCutOff
import io.github.clacy44.creative.pipeline.generate.LayoutNone
import io.github.clacy44.creative.pipeline.generate.LayoutReply
import io.github.clacy44.creative.pipeline.generate.LayoutText
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import io.github.clacy44.creative.pipeline.generate.ProviderFailure
import io.github.clacy44.creative.pipeline.generate.SchemaDroppedFailure
import io.github.clacy44.creative.pipeline.generate.TEST_KEY
import io.github.clacy44.creative.pipeline.generate.geminiLayoutRequestBody
import io.github.clacy44.creative.pipeline.generate.providerFailure
import io.github.clacy44.creative.pipeline.template.plan.codec.planSchema
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger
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
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** The writer of layout plans on the shared Gemini transport, over scripted replies: no network is touched. */
private const val UNREAD = "Gemini sent a reply that could not be read"

class GeminiLayoutWriterTest {
    private fun resource(name: String): String =
        (javaClass.getResourceAsStream("/layout-answers/$name.json") ?: error("no recorded answer $name")).use { String(it.readAllBytes(), Charsets.UTF_8) }

    private fun reply(text: String, status: String = "completed") = HttpReply(200, buildJsonObject {
        put("status", status)
        put("steps", buildJsonArray {
            add(buildJsonObject {
                put("type", "model_output")
                put("content", buildJsonArray { add(buildJsonObject { put("type", "text"); put("text", text) }) })
            })
        })
    }.toString())

    private class Script(private vararg val replies: HttpReply) {
        val bodies = mutableListOf<String>()
        fun send(body: String): HttpReply = replies[minOf(bodies.size, replies.size - 1)].also { bodies += body }
    }

    private fun write(script: Script, timeout: Duration = LAYOUT_CALL_TIMEOUT): LayoutReply = runBlocking {
        GeminiLayoutWriter("some-model", timeout = timeout, client = FakeProvider.of { script.send(it) }.textClient()).write(
            "the rules",
            "the request"
        )
    }

    private fun fail(script: Script, timeout: Duration = LAYOUT_CALL_TIMEOUT): ImageGenerationException = assertFailsWith { write(script, timeout) }

    // Coroutine stack recovery (on in tests) may hand back a copy of the exception whose cause is the original, so the
    // chain is searched.
    private fun failureOf(e: Throwable): ProviderFailure = assertNotNull(e.providerFailure)

    private fun summaryOf(e: ImageGenerationException): String = failureOf(e).summary

    // The request.

    @Test
    fun `the request names the model, holds the instructions and the prompt apart, asks for JSON with the schema and keeps nothing on the provider's side`() {
        val script = Script(reply("{}"))
        write(script)
        val body = Json.parseToJsonElement(script.bodies.single()).jsonObject
        assertEquals(setOf("model", "system_instruction", "input", "store", "generation_config", "response_format"), body.keys)
        assertEquals("some-model", body.getValue("model").jsonPrimitive.content)
        assertEquals("the rules", body.getValue("system_instruction").jsonPrimitive.content)
        assertEquals("the request", body.getValue("input").jsonPrimitive.content)
        assertEquals("false", body.getValue("store").jsonPrimitive.content)
        val generation = body.getValue("generation_config").jsonObject
        assertEquals(setOf("thinking_level", "max_output_tokens"), generation.keys)
        assertEquals("medium", generation.getValue("thinking_level").jsonPrimitive.content, "medium is the default: at high the first live batch took 86 to 149 s a request and two answers were cut off")
        assertEquals(65536, generation.getValue("max_output_tokens").jsonPrimitive.content.toInt(), "the model's documented maximum output, the 64K class")
        val format = body.getValue("response_format").jsonObject
        assertEquals("text", format.getValue("type").jsonPrimitive.content)
        assertEquals("application/json", format.getValue("mime_type").jsonPrimitive.content)
        assertEquals(geminiPlanSchema(), format.getValue("schema").jsonObject)
    }

    private fun writerOf(script: Script, thinking: String = DEFAULT_LAYOUT_THINKING) =
        GeminiLayoutWriter("some-model", thinking = thinking, client = FakeProvider.of { script.send(it) }.textClient())

    @Test
    fun `a request with no pictures holds its input as one string, whatever the thinking level, and one with pictures holds the text and then each picture in order`() {
        val one = byteArrayOf(1, 2, 3, 4)
        val two = ByteArray(300) { (it * 7).toByte() }
        val plain = Script(reply("{}"))
        runBlocking { writerOf(plain).write("the rules", "the request") }
        assertEquals(
            "the request",
            Json.parseToJsonElement(plain.bodies.single()).jsonObject.getValue("input").jsonPrimitive.content
        )

        val withPictures = Script(reply("{}"))
        runBlocking {
            writerOf(withPictures).write(
                "the rules",
                "the request",
                listOf(
                    PromptPicture(one, "image/png", "picture 1: product 1"),
                    PromptPicture(two, "image/png", "picture 2: product 2")
                )
            )
        }
        val body = Json.parseToJsonElement(withPictures.bodies.single()).jsonObject
        val input = body.getValue("input").jsonArray.map { it.jsonObject }
        assertEquals(3, input.size)
        assertEquals("text", input[0].getValue("type").jsonPrimitive.content)
        assertEquals("the request", input[0].getValue("text").jsonPrimitive.content)
        assertEquals(listOf("image", "image"), input.drop(1).map { it.getValue("type").jsonPrimitive.content })
        assertEquals(
            listOf("image/png", "image/png"),
            input.drop(1).map { it.getValue("mime_type").jsonPrimitive.content }
        )
        assertContentEquals(one, Base64.getDecoder().decode(input[1].getValue("data").jsonPrimitive.content))
        assertContentEquals(two, Base64.getDecoder().decode(input[2].getValue("data").jsonPrimitive.content))
        assertEquals(
            setOf("model", "system_instruction", "input", "store", "generation_config", "response_format"),
            body.keys,
            "the rest of the body is as it is without pictures"
        )
    }

    @Test
    fun `a request with pictures is sent again with them, and without the schema, when the provider refuses the schema`() {
        val picture = PromptPicture(byteArrayOf(9, 8, 7), "image/png", "picture 1: product 1")
        val script = Script(HttpReply(400, "{\"error\":{\"message\":\"the schema is too complex\"}}"), reply("{}"))
        runBlocking { writerOf(script).write("the rules", "the request", listOf(picture)) }
        assertEquals(2, script.bodies.size)
        for (body in script.bodies) assertEquals(
            2,
            Json.parseToJsonElement(body).jsonObject.getValue("input").jsonArray.size,
            "each request holds the text and the picture"
        )
        assertFalse(
            "schema" in Json.parseToJsonElement(script.bodies[1]).jsonObject.getValue("response_format").jsonObject.keys
        )
    }

    @Test
    fun `the thinking level of the writer is the level of the request, each of the four is taken, and a word that is not a level is refused`() {
        for (level in LAYOUT_THINKING_LEVELS) {
            val script = Script(reply("{}"))
            val writer = writerOf(script, level)
            assertEquals(level, writer.thinkingLevel)
            runBlocking { writer.write("the rules", "the request") }
            assertEquals(
                level,
                Json
                    .parseToJsonElement(script.bodies.single())
                    .jsonObject
                    .getValue("generation_config")
                    .jsonObject
                    .getValue("thinking_level")
                    .jsonPrimitive.content
            )
        }

        assertEquals(listOf("low", "medium", "high", "xhigh"), LAYOUT_THINKING_LEVELS)
        assertEquals("medium", DEFAULT_LAYOUT_THINKING)
        assertFailsWith<IllegalArgumentException> { writerOf(Script(reply("{}")), "minimal") }
    }

    @Test
    fun `a request with no pictures is the request of before pictures were added, in its bytes, apart from the thinking level and the output limit`() {
        // The two strings are the output of the earlier function (thinking_level "low", max_output_tokens 16384) for
        // these arguments, with those two values as they are now (medium, 65536).
        assertEquals(
            "{\"model\":\"m\",\"system_instruction\":\"S\",\"input\":\"P\",\"store\":false,\"generation_config\":{\"thinking_level\":\"medium\",\"max_output_tokens\":65536},\"response_format\":{\"type\":\"text\",\"mime_type\":\"application/json\"}}",
            geminiLayoutRequestBody("m", "S", "P", schema = null)
        )
        val schema = buildJsonObject { put("type", "OBJECT"); put("required", buildJsonObject { put("name", "STRING") }) }
        assertEquals(
            "{\"model\":\"m\",\"system_instruction\":\"S\",\"input\":\"P\",\"store\":false,\"generation_config\":{\"thinking_level\":\"medium\",\"max_output_tokens\":65536},\"response_format\":{\"type\":\"text\",\"mime_type\":\"application/json\",\"schema\":{\"type\":\"OBJECT\",\"required\":{\"name\":\"STRING\"}}}}",
            geminiLayoutRequestBody("m", "S", "P", schema = schema)
        )
    }

    @Test
    fun `one call can ask at another thinking level than the writer's own, which is the level of that request only, and a word that is not a level is refused`() {
        val script = Script(reply("{}"))
        val writer = writerOf(script, "high")
        runBlocking { writer.write("the rules", "the request", thinking = "low"); writer.write("the rules", "the request") }
        val levels = script.bodies.map { Json.parseToJsonElement(it).jsonObject.getValue("generation_config").jsonObject.getValue("thinking_level").jsonPrimitive.content }
        assertEquals(listOf("low", "high"), levels)
        assertEquals("high", writer.thinkingLevel, "the writer's own level is not changed by a call")
        assertFailsWith<IllegalArgumentException> { runBlocking { writer.write("the rules", "the request", thinking = "minimal") } }
        assertEquals(2, script.bodies.size, "no request was sent for the refused word")
    }

    @Test
    fun `the level below each thinking level is the next of the list, and the lowest stays where it is`() {
        assertEquals(
            listOf("high", "medium", "low", "low"),
            listOf("xhigh", "high", "medium", "low").map { lowerLayoutThinking(it) }
        )
        assertEquals("minimal", lowerLayoutThinking("minimal"), "a word that is not a level is not changed")
    }

    @Test
    fun `a call the provider answers with 429 fails as rate limited at once, with the provider's own sentence, and any other status does not`() {
        val limited = fail(Script(HttpReply(429, "{\"error\":{\"message\":\"Resource has been exhausted\"}}")))
        val rate = assertIs<RateLimitedFailure>(limited)
        assertEquals("Gemini returned HTTP 429", summaryOf(rate))
        assertEquals("Resource has been exhausted", failureOf(rate).reason)

        for (status in listOf(400, 403, 500, 503))
            assertFalse(
                fail(Script(HttpReply(status, "{}"))) is RateLimitedFailure,
                "status $status"
            )

        val once = Script(HttpReply(429, "{}"), reply("{}"))
        assertIs<RateLimitedFailure>(fail(once))
        assertEquals(1, once.bodies.size, "a 429 is not tried again, though an answer would have followed it")
        val unavailable = Script(HttpReply(503, "{}"), reply("{}"))
        assertIs<LayoutText>(write(unavailable))
        assertEquals(2, unavailable.bodies.size, "a server error is tried again, and an answer after it is read")
    }

    @Test
    fun `the key travels in one header of a request and nowhere else`() {
        val script = Script(reply("{}"))
        val provider = FakeProvider.of { script.send(it) }
        runBlocking { geminiLayoutWriter(TEST_KEY, "some-model", DEFAULT_LAYOUT_THINKING, provider.baseUrl).write("the rules", "the request") }
        val request = provider.received.single()
        assertEquals(listOf(TEST_KEY), request.header("x-goog-api-key"))
        assertEquals(1, request.everything.count { TEST_KEY in it }, "the key is in one place of the request")
        assertFalse(TEST_KEY in request.body)
    }

    @Test
    fun `the endpoint and the revision are the ones the image generator uses`() {
        val script = Script(reply("{}"))
        val provider = FakeProvider.of { script.send(it) }
        runBlocking { provider.textClient().askText(geminiLayoutRequest("m", "s", "p", null), 30.seconds) }
        assertEquals("/v1beta/interactions", provider.received.single().path)
        assertEquals(listOf("2026-05-20"), provider.received.single().header("Api-Revision"))
        assertEquals("https://generativelanguage.googleapis.com", GEMINI_BASE)
    }

    @Test
    fun `the default model and a model setting are names that can go into a request`() {
        assertTrue(isModelId(DEFAULT_GEMINI_LAYOUT_MODEL), DEFAULT_GEMINI_LAYOUT_MODEL)

        for (good in listOf("gemini-3.8-flash", "gemini-4-hydrogen", "a", "m1.2-x"))
            assertTrue(isModelId(good), good)

        for (bad in listOf("", "-x", ".x", "Gemini", "a b", "a/b", "a\"b", "a".repeat(65), "gemini-3.8-flash\n"))
            assertFalse(isModelId(bad), bad)
    }

    // The reply.

    @Test
    fun `a recorded good answer is its plan`() {
        val answer = assertIs<LayoutText>(write(Script(HttpReply(200, resource("good-split-window")))))
        assertTrue(answer.text.startsWith("{\"name\":\"Split Window\""), answer.text.take(40))
        assertFalse(answer.schemaDropped)
    }

    @Test
    fun `the answer is read from the model_output steps only, and a thought is not part of it`() {
        val answer = assertIs<LayoutText>(write(Script(HttpReply(200, resource("thought-then-answer")))))
        assertTrue(answer.text.startsWith("{\"name\":\"Split Window\""), answer.text.take(40))
        assertFalse("Not the answer" in answer.text)
    }

    @Test
    fun `an answer that stopped before its end is cut off, with what there is of it`() {
        val answer = assertIs<LayoutCutOff>(write(Script(HttpReply(200, resource("cut-off")))))
        assertTrue(answer.text.startsWith("{\"name\""))
    }

    @Test
    fun `a status other than completed or cut off is a failed call told in one word, and no text of the reply is passed on`() {
        val failed = Script(HttpReply(200, resource("status-failed")))
        assertEquals("Gemini returned status failed", summaryOf(fail(failed)))
        assertEquals(1, failed.bodies.size, "a failed call is not asked again")
        assertEquals("Gemini returned status cancelled", summaryOf(fail(Script(reply("{}", status = "cancelled")))))
        assertEquals(
            "Gemini returned status blockedscriptbecause",
            summaryOf(fail(Script(reply("{}", status = "blocked <script>: because"))))
        )
    }

    @Test
    fun `an answer that requires continuation is cut off, with what there is of it, and the case of a status does not matter`() {
        val continuing = Script(HttpReply(200, resource("requires-continuation")))
        val answer = assertIs<LayoutCutOff>(write(continuing))
        assertTrue(answer.text.startsWith("{\"name\""))
        // The SDK would send further requests on its own when a reply requires continuation; it is told not to.
        assertEquals(1, continuing.bodies.size, "a reply that requires continuation is one request")
        assertIs<LayoutCutOff>(write(Script(reply("{", status = "REQUIRES_CONTINUATION"))))
        assertIs<LayoutCutOff>(write(Script(reply("{", status = "Incomplete"))))
        assertIs<LayoutText>(write(Script(reply("{}", status = "COMPLETED"))))
        assertEquals("Gemini returned status failed", summaryOf(fail(Script(reply("{}", status = "Failed")))))
    }

    @Test
    fun `a reply that is still in progress is a failed call told in one word, not a decline, and is not asked again`() {
        val script = Script(HttpReply(200, resource("in-progress")))
        assertEquals("Gemini returned status in_progress", summaryOf(fail(script)))
        assertEquals(1, script.bodies.size)
        assertEquals(
            "Gemini returned status requires_action",
            summaryOf(fail(Script(reply("", status = "requires_action"))))
        )
    }

    @Test
    fun `a reply with no text, or with nothing but thoughts, is no layout`() {
        assertIs<LayoutNone>(write(Script(HttpReply(200, resource("no-text")))))
        assertIs<LayoutNone>(write(Script(HttpReply(200, """{"status":"completed","steps":[]}"""))))
        assertIs<LayoutNone>(write(Script(reply("   "))))
    }

    // The SDK reads a reply as a whole and refuses one whose status is missing, so a reply with no status field is no
    // longer read as completed: it is a reply that could not be read. A change of behavior forced by the SDK.
    @Test
    fun `a reply with no status field, or a status that is not text, is a reply that could not be read`() {
        val noStatus = """{"steps":[{"type":"model_output","content":[{"type":"text","text":"{}"}]}]}"""

        for (body in listOf(noStatus, """{"steps":[]}""", "{}", """{"status":null,"steps":[]}""", """{"status":5,"steps":[]}""")) {
            val script = Script(HttpReply(200, body))
            assertEquals(UNREAD, summaryOf(fail(script)), body)
            assertEquals(1, script.bodies.size, "a reply that cannot be read is not asked again")
        }

        // The control: the same reply with a status is its layout.
        assertIs<LayoutText>(write(Script(HttpReply(200, noStatus.replace("{\"steps\"", "{\"status\":\"completed\",\"steps\"")))))
        assertIs<LayoutNone>(write(Script(HttpReply(200, """{"status":"completed","steps":null}"""))))
    }

    // Failures.

    @Test
    fun `a 429 is sent once and then told as a status line with the service's reason`() {
        val script = Script(HttpReply(429, resource("http-429-resource-exhausted")))
        val e = fail(script)
        assertEquals(1, script.bodies.size)
        assertEquals("Gemini returned HTTP 429", summaryOf(e))
        assertEquals("Resource has been exhausted.", failureOf(e).reason)
    }

    @Test
    fun `a server error that clears on the second try is an answer`() {
        val script = Script(HttpReply(503, "unavailable"), reply("{}"))
        assertIs<LayoutText>(write(script))
        assertEquals(2, script.bodies.size)
    }

    @Test
    fun `a 400 that is not about the schema is told and not tried again`() {
        val script = Script(HttpReply(400, """{"error":{"code":400,"message":"The model is not available."}}"""))
        val e = fail(script)
        assertEquals(1, script.bodies.size)
        assertEquals("Gemini returned HTTP 400", summaryOf(e))
        assertEquals("The model is not available.", failureOf(e).reason)
    }

    @Test
    fun `a body that is not JSON is a reply that could not be read, and no reply at all is told so`() {
        assertEquals(
            "Gemini sent a reply that could not be read",
            summaryOf(fail(Script(HttpReply(200, "<html>oops</html>"))))
        )
        assertEquals("Gemini did not reply", summaryOf(fail(Script(HttpReply(0, "Connection refused")))))
    }

    @Test
    fun `a reply of more than 512 KB is not read, and one under it is`() {
        assertEquals(
            "Gemini sent a reply that was too large",
            summaryOf(fail(Script(reply("x".repeat(MAX_LAYOUT_REPLY_BYTES)))))
        )
        assertIs<LayoutText>(write(Script(reply("x".repeat(MAX_LAYOUT_REPLY_BYTES - 1000)))))
    }

    @Test
    fun `a call that takes longer than the timeout is told as no answer in time, and its connection is closed`() {
        HoldingServer().use { server ->
            // The limit is long enough for a first call of the JVM to have sent its request, which loads the SDK's classes.
            val slow = GeminiLayoutWriter("some-model", timeout = 3.seconds, client = server.textClient())
            val started = TimeSource.Monotonic.markNow()
            val e = assertFailsWith<ImageGenerationException> { runBlocking { slow.write("the rules", "the request") } }
            assertEquals("Gemini did not answer in time", summaryOf(e))
            assertTrue(started.elapsedNow() < 20.seconds, "the call did not wait for the server")
            assertTrue(server.awaitLetGo(1, 5.seconds), "the connection was closed")
            assertEquals(1, server.requests)
        }
    }

    // The two timing cases below have budgets of seconds, so that a cold JVM or a slow machine (the first use of the SDK
    // and of Jackson takes a while) does not change what they show.
    @Test
    fun `the timeout covers the retries too`() {
        val tries = AtomicInteger()
        val slow = GeminiLayoutWriter("some-model", timeout = 5.seconds, client = FakeProvider.of { tries.incrementAndGet(); HttpReply(503, "busy") }.textClient(2.seconds))
        val e = assertFailsWith<ImageGenerationException> { runBlocking { slow.write("the rules", "the request") } }
        assertEquals("Gemini did not answer in time", summaryOf(e))
        // The tries are at 0 s, 2 s and 6 s: the third is after the limit.
        assertTrue(tries.get() in 2..3, tries.get().toString())
    }

    @Test
    fun `the timeout is 240 seconds and the reply limit 512 KB`() {
        assertEquals(240, LAYOUT_CALL_TIMEOUT.inWholeSeconds)
        assertEquals(512 * 1024, MAX_LAYOUT_REPLY_BYTES)
    }

    // The schema.

    @Test
    fun `a 400 that names the schema is asked again once without it, and the answer says so`() {
        val script = Script(HttpReply(400, resource("http-400-schema-too-complex")), reply("{}"))
        val answer = assertIs<LayoutText>(write(script))
        assertTrue(answer.schemaDropped)
        assertEquals(2, script.bodies.size)
        val first = Json.parseToJsonElement(script.bodies[0]).jsonObject.getValue("response_format").jsonObject
        val second = Json.parseToJsonElement(script.bodies[1]).jsonObject.getValue("response_format").jsonObject
        assertTrue("schema" in first)
        assertEquals(setOf("type", "mime_type"), second.keys)
        assertEquals("application/json", second.getValue("mime_type").jsonPrimitive.content)
    }

    @Test
    fun `when the second ask fails too, that failure is told and there is no third ask`() {
        val script = Script(HttpReply(400, resource("http-400-schema-too-complex")))
        val e = fail(script)
        assertEquals(2, script.bodies.size)
        assertEquals("Gemini returned HTTP 400", summaryOf(e))
    }

    @Test
    fun `a call that fails after the schema was dropped says so, and a call that fails without that does not`() {
        val dropped = fail(Script(HttpReply(400, resource("http-400-schema-too-complex")), HttpReply(500, "down")))
        assertIs<SchemaDroppedFailure>(dropped)
        assertEquals("Gemini returned HTTP 500", summaryOf(dropped))
        assertIs<ImageGenerationException>(dropped.original)
        assertFalse(fail(Script(HttpReply(429, resource("http-429-resource-exhausted")))) is SchemaDroppedFailure)
        // A time-out after the schema was dropped says so too.
        val replies = AtomicInteger()
        val slow = GeminiLayoutWriter("some-model", timeout = 5.seconds, client = FakeProvider.of {
            if (replies.incrementAndGet() == 1) HttpReply(400, resource("http-400-schema-too-complex")) else { delay(30.seconds); reply("{}") }
        }.textClient())
        val e = assertFailsWith<ImageGenerationException> { runBlocking { slow.write("the rules", "the request") } }
        assertIs<SchemaDroppedFailure>(e)
        assertEquals("Gemini did not answer in time", summaryOf(e))
    }

    // The provider's own words, the schema asked for once for the writer, and the reply's status and usage.

    private fun refusalBody(message: String) = HttpReply(
        400,
        buildJsonObject { put("error", buildJsonObject { put("code", 400); put("message", message) }) }.toString()
    )

    private fun refusalOf(refused: HttpReply): String? = assertIs<LayoutText>(write(Script(refused, reply("{}")))).facts.schemaRefusal

    @Test
    fun `the provider's message that refused the schema is kept as one line of at most 300 characters with no link in it`() {
        val expected =
            "The response schema was refused. " +
                "Field 'layouts.square.panels' is rejected for key {{key}}: too many states in the constraint graph. " +
                "See [link removed] and [link removed] for the documented limits. " +
                "Reduce the nesting depth, the number of properties or the size of the enums, and send the request agai"
        val refused = HttpReply(400, resource("http-400-schema-refused-multiline-with-link-and-key"))
        assertEquals(expected, refusalOf(refused))
        assertEquals(
            "Bad schema, see ref_[link removed] now.",
            refusalOf(refusalBody("Bad schema, see ref_https://x.example/a now."))
        )
        // The same message reaches the failure of a call whose second ask fails, and is not asked again.
        val e = fail(Script(refused, HttpReply(500, "down")))
        assertEquals(expected, assertIs<SchemaDroppedFailure>(e).schemaRefusal)
        // A short message is kept whole; the control for the cut above.
        assertEquals("Bad schema.", refusalOf(refusalBody("Bad schema.")))
        // Control characters and Unicode line breaks are white space, and a cut never leaves half of a character that
        // is two code units.
        assertEquals("The schema is wrong .", refusalOf(refusalBody("  The schema\u2028is\u0007wrong\u0085.\n")))
        assertEquals(
            "schema" + "a".repeat(293),
            refusalOf(refusalBody("schema" + "a".repeat(293) + "\uD83D\uDE00 more"))
        )
    }

    @Test
    fun `a reply to a request that was sent with the schema has no schema refusal`() {
        assertNull(assertIs<LayoutText>(write(Script(reply("{}")))).facts.schemaRefusal)
    }

    @Test
    fun `a writer whose schema was refused once sends no schema in its later calls, and another writer asks with it again`() {
        val script = Script(
            HttpReply(400, resource("http-400-schema-too-complex")),
            reply("{}"),
            reply("{}"),
            HttpReply(500, "down")
        )
        val writer = GeminiLayoutWriter("some-model", client = FakeProvider.of { script.send(it) }.textClient())
        val first = runBlocking { writer.write("the rules", "the request") }
        val second = runBlocking { writer.write("the rules", "the request") }
        assertEquals(3, script.bodies.size, "the refused ask, its resend, and one request for the second call")
        val formats = script.bodies.map { Json.parseToJsonElement(it).jsonObject.getValue("response_format").jsonObject }
        assertTrue("schema" in formats[0])
        assertEquals(setOf("type", "mime_type"), formats[1].keys)
        assertEquals(setOf("type", "mime_type"), formats[2].keys)
        assertTrue(first.schemaDropped && second.schemaDropped)
        assertEquals("The response schema is too complex: it has too many states.", first.facts.schemaRefusal)
        assertNull(second.facts.schemaRefusal, "this call did not have its schema refused")
        // A call that then fails is still told as one whose schema was dropped, with no refusal of its own.
        val failed = assertFailsWith<ImageGenerationException> { runBlocking { writer.write("the rules", "the request") } }
        assertNull(assertIs<SchemaDroppedFailure>(failed).schemaRefusal)
        assertEquals(6, script.bodies.size, "a failed resend is tried three times, and no schema is sent among them")
        assertTrue(script.bodies.drop(3).none { "schema" in Json.parseToJsonElement(it).jsonObject.getValue("response_format").jsonObject })
        // Another writer has not had the schema refused.
        val other = Script(reply("{}"))
        write(other)
        assertTrue(
            "schema" in Json.parseToJsonElement(other.bodies.single()).jsonObject.getValue("response_format").jsonObject
        )
    }

    private fun withUsage(usage: String, status: String = "completed") =
        HttpReply(200, """{"status":"$status","usage":$usage,"steps":[{"type":"model_output","content":[{"type":"text","text":"{}"}]}]}""")

    @Test
    fun `the reply's status word and its usage numbers are kept exactly as sent, and only a non-negative whole number is a number`() {
        val sent = withUsage("""{"total_input_tokens":2310,"total_output_tokens":412,"total_thought_tokens":15972,"total_tokens":18694,"total_cached_tokens":5}""")
        assertEquals(LayoutCallFacts(status = "completed", inputTokens = 2310, outputTokens = 412, thoughtTokens = 15972, totalTokens = 18694), write(Script(sent)).facts)
        // Nothing is summed or filled in: a zero is a number, and a count that was not sent is not there.
        assertEquals(
            LayoutCallFacts(status = "completed", outputTokens = 0),
            write(Script(withUsage("""{"total_output_tokens":0}"""))).facts
        )
        // The ones that are not whole numbers, or not numbers, or less than zero, are left out one by one; the good one
        // stays.
        val mixed = """{"total_input_tokens":10,"total_output_tokens":null,"total_thought_tokens":-1}"""
        assertEquals(LayoutCallFacts(status = "completed", inputTokens = 10), write(Script(withUsage(mixed))).facts)

        // A usage that is null or empty leaves the reply readable.
        for (usage in listOf("null", "{}"))
            assertEquals(
                LayoutCallFacts(status = "completed"),
                write(Script(withUsage(usage))).facts,
                usage
            )

        assertEquals(LayoutCallFacts(status = "completed"), write(Script(reply("{}"))).facts)
        // The SDK reads a count as an Integer and a usage as an object, and refuses the whole reply that holds anything
        // else, where a count that was not a whole number was left out and the answer kept. A change of behavior forced by
        // the SDK.
        val malformed = listOf(
            """{"total_output_tokens":"12"}""", """{"total_tokens":12.5}""", """{"total_input_tokens":true}""",
            """{"total_thought_tokens":[1]}""", """{"total_tokens":9223372036854775808}""",
            "\"n/a\"", "5", "[1,2]"
        )

        for (usage in malformed)
            assertEquals(UNREAD, summaryOf(fail(Script(withUsage(usage)))), usage)
    }

    @Test
    fun `a reply that requires continuation is one request, and the SDK does not ask again by itself`() {
        val script = Script(HttpReply(200, resource("requires-continuation")), reply("{}"))
        assertIs<LayoutCutOff>(write(script))
        assertEquals(1, script.bodies.size)
    }

    @Test
    fun `the status word of a cut-off reply is kept as one word in lower case`() {
        assertEquals(
            LayoutCallFacts(status = "incomplete"),
            assertIs<LayoutCutOff>(write(Script(HttpReply(200, resource("cut-off"))))).facts
        )
        assertEquals(
            "requires_continuation",
            assertIs<LayoutCutOff>(write(Script(HttpReply(200, resource("requires-continuation"))))).facts.status
        )
        assertEquals("requires_continuation", write(Script(reply("{", status = "REQUIRES_CONTINUATION"))).facts.status)
        val thinking = assertIs<LayoutCutOff>(write(Script(HttpReply(200, resource("cut-off-by-thinking-with-usage")))))
        assertEquals(
            LayoutCallFacts(
                status = "incomplete",
                inputTokens = 2310,
                outputTokens = 412,
                thoughtTokens = 15972,
                totalTokens = 18694
            ),
            thinking.facts
        )
        // The two recorded replies whose usage is not of the form (see the test of the usage numbers) are replies that
        // could not be read.
        assertEquals(UNREAD, summaryOf(fail(Script(HttpReply(200, resource("usage-with-wrong-types"))))))
        assertEquals(UNREAD, summaryOf(fail(Script(HttpReply(200, resource("usage-not-an-object"))))))
    }

    private fun schemaSent(script: Script, at: Int): JsonElement? =
        Json.parseToJsonElement(script.bodies[at]).jsonObject.getValue("response_format").jsonObject["schema"]

    private fun ask(writer: GeminiLayoutWriter, answer: AnswerSchema): LayoutReply =
        runBlocking { writer.write("the rules", "the request", schema = answer) }

    @Test
    fun `a call that asks for a direction sends the direction's schema, and one that asks for a plan, or says nothing, the plan's`() {
        val script = Script(reply("{}"))
        val writer = writerOf(script)
        ask(writer, AnswerSchema.DIRECTION)
        ask(writer, AnswerSchema.PLAN)
        runBlocking { writer.write("the rules", "the request") }
        assertEquals(geminiDirectionSchema(), schemaSent(script, 0))
        assertEquals(geminiPlanSchema(), schemaSent(script, 1))
        assertEquals(geminiPlanSchema(), schemaSent(script, 2))
        assertNotEquals(geminiPlanSchema(), geminiDirectionSchema())
    }

    @Test
    fun `a writer built with schemas of its own sends each for its kind of answer`() {
        val plan = buildJsonObject { put("type", "object"); put("title", "plan") }
        val direction = buildJsonObject { put("type", "object"); put("title", "direction") }
        val script = Script(reply("{}"))
        val client = FakeProvider.of { script.send(it) }.textClient()
        val writer = GeminiLayoutWriter("some-model", schema = plan, directionSchema = direction, client = client)
        ask(writer, AnswerSchema.DIRECTION)
        ask(writer, AnswerSchema.PLAN)
        assertEquals(direction, schemaSent(script, 0))
        assertEquals(plan, schemaSent(script, 1))
    }

    @Test
    fun `a refused direction schema leaves the plan schema sent, and a refused plan schema leaves the direction schema sent`() {
        val refusal = HttpReply(400, resource("http-400-schema-too-complex"))

        val directionRefused = Script(refusal, reply("{}"))
        val writer = writerOf(directionRefused)
        assertTrue(ask(writer, AnswerSchema.DIRECTION).schemaDropped)
        assertFalse(ask(writer, AnswerSchema.PLAN).schemaDropped)
        assertTrue(ask(writer, AnswerSchema.DIRECTION).schemaDropped)
        assertEquals(4, directionRefused.bodies.size, "the refused ask, its resend, the plan, and the direction without its schema")
        assertEquals(geminiDirectionSchema(), schemaSent(directionRefused, 0))
        assertNull(schemaSent(directionRefused, 1))
        assertEquals(geminiPlanSchema(), schemaSent(directionRefused, 2))
        assertNull(schemaSent(directionRefused, 3))

        val planRefused = Script(refusal, reply("{}"))
        val other = writerOf(planRefused)
        assertTrue(ask(other, AnswerSchema.PLAN).schemaDropped)
        assertFalse(ask(other, AnswerSchema.DIRECTION).schemaDropped)
        assertTrue(ask(other, AnswerSchema.PLAN).schemaDropped)
        assertEquals(4, planRefused.bodies.size)
        assertEquals(geminiPlanSchema(), schemaSent(planRefused, 0))
        assertNull(schemaSent(planRefused, 1))
        assertEquals(geminiDirectionSchema(), schemaSent(planRefused, 2))
        assertNull(schemaSent(planRefused, 3))
    }

    @Test
    fun `a call that asks for a cast sends the cast's schema, and a refused cast schema leaves the plan and direction schemas sent`() {
        val script = Script(reply("{}"))
        ask(writerOf(script), AnswerSchema.CAST)
        assertEquals(geminiCastSchema(), schemaSent(script, 0))
        assertNotEquals(geminiPlanSchema(), geminiCastSchema())
        assertNotEquals(geminiDirectionSchema(), geminiCastSchema())

        val refused = Script(HttpReply(400, resource("http-400-schema-too-complex")), reply("{}"))
        val writer = writerOf(refused)
        assertTrue(ask(writer, AnswerSchema.CAST).schemaDropped)
        assertFalse(ask(writer, AnswerSchema.PLAN).schemaDropped)
        assertFalse(ask(writer, AnswerSchema.DIRECTION).schemaDropped)
        assertEquals(4, refused.bodies.size, "the refused ask, its resend, the plan and the direction")
        assertEquals(geminiCastSchema(), schemaSent(refused, 0))
        assertNull(schemaSent(refused, 1))
        assertEquals(geminiPlanSchema(), schemaSent(refused, 2))
        assertEquals(geminiDirectionSchema(), schemaSent(refused, 3))
    }

    private fun walk(element: JsonElement, visit: (JsonObject) -> Unit) {
        when (element) {
            is JsonObject -> { visit(element); element.values.forEach { walk(it, visit) } }
            is JsonArray -> element.forEach { walk(it, visit) }
            else -> {}
        }
    }

    @Test
    fun `the schema is spelled as the provider spells it, with a type array where a value may be null`() {
        // The plan's own schema does say nullable somewhere: the control for the claim that none is left.
        assertTrue("nullable" in planSchema.toString())
        val schema = geminiSchema(planSchema)
        assertFalse("nullable" in schema.toString())
        var arrays = 0
        walk(schema) { node ->
            val type = node["type"]

            if (type is JsonArray) {
                arrays++
                assertEquals("null", type.last().jsonPrimitive.content)
                assertEquals(2, type.size)
            }
        }
        assertTrue(arrays > 0)
        var nullableBefore = 0
        walk(planSchema) { if (it["nullable"] != null) nullableBefore++ }
        assertEquals(nullableBefore, arrays)
        assertFalse(Regex("\"type\":\"[A-Z]").containsMatchIn(schema.toString()))
    }

    @Test
    fun `the transform leaves everything but nullable alone, and a field called type or nullable is not mistaken for the keyword`() {
        val schema = Json.parseToJsonElement(
            """{"type":"object","properties":{"nullable":{"type":"string"},"type":{"type":"integer","nullable":true},"list":{"type":"array","items":{"type":"string","enum":["a","b"]},"minItems":0,"maxItems":4}},"required":["nullable","type","list"]}"""
        ).jsonObject
        val converted = geminiSchema(schema)
        val properties = converted.getValue("properties").jsonObject
        assertEquals("string", properties.getValue("nullable").jsonObject.getValue("type").jsonPrimitive.content)
        assertEquals(
            listOf("integer", "null"),
            properties.getValue("type").jsonObject.getValue("type").jsonArray.map { it.jsonPrimitive.content }
        )
        assertEquals(schema.getValue("properties").jsonObject.getValue("list"), properties.getValue("list"))
        assertEquals(schema.getValue("required"), converted.getValue("required"))
        assertEquals("object", converted.getValue("type").jsonPrimitive.content)
    }
}
