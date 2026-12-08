package io.github.clacy44.creative.pipeline.generate.impl

import com.sun.net.httpserver.HttpServer
import io.github.clacy44.creative.pipeline.generate.LayoutCallFacts
import io.github.clacy44.creative.pipeline.generate.LookClean
import io.github.clacy44.creative.pipeline.generate.LookFailed
import io.github.clacy44.creative.pipeline.generate.LookFault
import io.github.clacy44.creative.pipeline.generate.LookFinding
import io.github.clacy44.creative.pipeline.generate.LookFound
import io.github.clacy44.creative.pipeline.generate.LookRateLimited
import io.github.clacy44.creative.pipeline.generate.LookResult
import io.github.clacy44.creative.pipeline.generate.LookUnusable
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import io.github.clacy44.creative.pipeline.generate.lookFaultOf
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * The looker at finished renders of a design on the shared Gemini transport, over scripted replies: no network is
 * touched.
 */
class GeminiDesignLookerTest {
    private val sizes = listOf("Half-page 300x600", "Portrait social 1080x1350", "Square social 1080x1080")
    private val pictures = listOf(1, 2, 3).map { n -> PromptPicture(ByteArray(300) { (it * 17 + n * 5).toByte() }, "image/png", "look $n: secret label $n") }
    private val encoded = pictures.map { Base64.getEncoder().encodeToString(it.bytes) }

    private fun reply(text: String, status: String = "completed", usage: String? = null) = HttpReply(200, buildJsonObject {
        put("status", status)
        put("steps", buildJsonArray {
            add(buildJsonObject {
                put("type", "model_output")
                put("content", buildJsonArray { add(buildJsonObject { put("type", "text"); put("text", text) }) })
            })
        })
    }.toString().let { if (usage == null) it else it.dropLast(1) + ",\"usage\":" + usage + "}" })

    private class Script(private vararg val replies: HttpReply) {
        val bodies = mutableListOf<String>()
        suspend fun send(body: String): HttpReply = replies[minOf(bodies.size, replies.size - 1)].also { bodies += body }
    }

    private fun look(
        script: Script,
        timeout: Duration = LOOK_CALL_TIMEOUT,
        shown: List<PromptPicture> = pictures,
        named: List<String> = sizes
    ): LookResult = runBlocking {
        GeminiDesignLooker("some-model", retryWait = Duration.ZERO, timeout = timeout) { script.send(it) }.look(
            shown,
            named
        )
    }

    private fun answer(text: String): LookResult = look(Script(reply(text)))

    private fun unusable(text: String, sentence: String) = assertEquals(
        sentence,
        assertIs<LookUnusable>(answer(text), text.take(60)).sentence,
        text.take(60)
    )

    private val notExpected = "The answer was not the expected form."
    private val notOnTheList = "The answer named a fault or a picture that is not on the list."

    // The request.

    @Test
    fun `the request holds the model, the system text, the prompt word for word, the three pictures in order as inline PNG data, thinking low, the output budget and no schema`() {
        val script = Script(reply("""{"faults":[]}"""))
        look(script)
        val body = Json.parseToJsonElement(script.bodies.single()).jsonObject
        assertEquals(
            setOf("model", "system_instruction", "input", "store", "generation_config", "response_format"),
            body.keys
        )
        assertEquals("some-model", body.getValue("model").jsonPrimitive.content)
        assertEquals(
            "You check finished advertising creatives for four visible faults. Answer only JSON.",
            body.getValue("system_instruction").jsonPrimitive.content
        )
        assertEquals("false", body.getValue("store").jsonPrimitive.content)
        val input = body.getValue("input").jsonArray.map { it.jsonObject }
        assertEquals(4, input.size)
        assertEquals("text", input[0].getValue("type").jsonPrimitive.content)
        assertEquals(
            Files.readString(Path.of("src/test/resources/look-prompts/look-user-three-sizes.txt")),
            input[0].getValue("text").jsonPrimitive.content
        )
        for ((i, picture) in pictures.withIndex()) {
            assertEquals("image", input[i + 1].getValue("type").jsonPrimitive.content)
            assertEquals("image/png", input[i + 1].getValue("mime_type").jsonPrimitive.content)
            assertContentEquals(
                picture.bytes,
                Base64.getDecoder().decode(input[i + 1].getValue("data").jsonPrimitive.content)
            )
        }
        val generation = body.getValue("generation_config").jsonObject
        assertEquals(setOf("thinking_level", "max_output_tokens"), generation.keys)
        assertEquals("low", generation.getValue("thinking_level").jsonPrimitive.content)
        assertEquals(8192, generation.getValue("max_output_tokens").jsonPrimitive.content.toInt())
        val format = body.getValue("response_format").jsonObject
        assertEquals(setOf("type", "mime_type"), format.keys, "no schema")
        assertEquals("application/json", format.getValue("mime_type").jsonPrimitive.content)
        assertFalse(pictures.any { it.label in script.bodies.single() }, "the labels of the pictures are never sent")
    }

    @Test
    fun `the request is the layout writer's own body with the looker's settings`() {
        val prompt = lookPrompt(sizes)
        assertEquals(
            geminiLayoutRequestBody(
                "some-model",
                LOOK_SYSTEM,
                prompt,
                schema = null,
                pictures = pictures,
                thinking = LOOK_THINKING,
                maxOutputTokens = LOOK_MAX_OUTPUT_TOKENS
            ),
            geminiLookRequestBody("some-model", prompt, pictures)
        )
    }

    @Test
    fun `the prompt names the sizes, in one line each, and a count of one or two reads as a sentence`() {
        assertTrue(lookPrompt(listOf("Tall\n1080x1920")).startsWith("The pictures are one advertisement drawn by a layout program in 1 size: picture 1 is Tall 1080x1920. You are not asked"))
        assertTrue(lookPrompt(listOf("A 1", " B 2 ")).startsWith("The pictures are one advertisement drawn by a layout program in 2 sizes: picture 1 is A 1 and picture 2 is B 2. You are not asked"))
        assertEquals(lookSnapshot(), lookPrompt(sizes))
    }

    private fun lookSnapshot() = Files.readString(Path.of("src/test/resources/look-prompts/look-user-three-sizes.txt"))

    @Test
    fun `the looker names its provider, model and thinking level, and the key travels in a header only`() {
        val looker = GeminiDesignLooker("some-model") { HttpReply(200, "{}") }
        assertEquals("gemini", looker.id)
        assertEquals("some-model", looker.model)
        assertEquals("low", looker.thinkingLevel)
        assertEquals(DEFAULT_GEMINI_LAYOUT_MODEL, GeminiDesignLooker { HttpReply(200, "{}") }.model)

        val key = "a-key-of-this-test-only"
        val seen = mutableListOf<Pair<String?, String>>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            seen += exchange.requestHeaders.getFirst("x-goog-api-key") to String(exchange.requestBody.readAllBytes(), Charsets.UTF_8)
            val bytes = reply("""{"faults":[{"picture":2,"fault":"sliver"}]}""").body.toByteArray()
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val found = runBlocking { geminiDesignLooker(
                key,
                "some-model",
                url = "http://127.0.0.1:${server.address.port}/"
            ).look(pictures, sizes) }
            assertEquals(listOf(LookFinding(2, LookFault.SLIVER)), assertIs<LookFound>(found).findings)
        } finally {
            server.stop(0)
        }
        assertEquals(1, seen.size)
        assertEquals(key, seen.single().first, "the key is in the header")
        assertFalse(key in seen.single().second, "and not in the body")
    }

    // The answer.

    @Test
    fun `an answer of no faults is clean, and the call's facts come with it`() {
        val usage = """{"total_input_tokens":3000,"total_output_tokens":12,"total_thought_tokens":400,"total_tokens":3412}"""
        val clean = assertIs<LookClean>(look(Script(reply("""{"faults": []}""", usage = usage))))
        assertEquals(
            LayoutCallFacts(
                status = "completed",
                inputTokens = 3000,
                outputTokens = 12,
                thoughtTokens = 400,
                totalTokens = 3412
            ),
            clean.facts
        )
    }

    @Test
    fun `faults are read in the order they are given, with a fault named twice for the same picture counted once, and the facts come with them`() {
        val found = assertIs<LookFound>(
            look(
                Script(
                    reply(
                        """{"faults":[{"picture":3,"fault":"emptyEnd"},{"picture":1,"fault":"overProduct"},{"picture":3,"fault":"emptyEnd"},{"picture":1,"fault":"pictureNotched"},{"fault":"overProduct","picture":1}]}""",
                        usage = """{"total_tokens":99}"""
                    )
                )
            )
        )
        assertEquals(
            listOf(
                LookFinding(3, LookFault.EMPTY_END),
                LookFinding(1, LookFault.OVER_PRODUCT),
                LookFinding(1, LookFault.PICTURE_NOTCHED)
            ),
            found.findings
        )
        assertEquals(99L, found.facts.totalTokens)
        assertEquals(LookFault.EMPTY_END, lookFaultOf("emptyEnd"))
        assertNull(lookFaultOf("EmptyEnd"))
        assertEquals(listOf("overProduct", "pictureNotched", "sliver", "emptyEnd"), LookFault.entries.map { it.word })
    }

    @Test
    fun `an answer that is blank, too long, too deep, repeats a key or is not JSON is unusable with its own sentence`() {
        unusable("", "The answer was empty.")
        unusable("   \n ", "The answer was empty.")
        unusable("""{"faults":[],"x":"""" + "a".repeat(5000) + """"}""", notExpected)
        unusable("""{"faults":""" + "[".repeat(40) + "]".repeat(40) + "}", notExpected)
        unusable("""{"faults":[],"faults":[{"picture":1,"fault":"sliver"}]}""", notExpected)
        unusable("""{"faults":[{"picture":1,"picture":2,"fault":"sliver"}]}""", notExpected)
        unusable("no fault here", "The answer was not JSON.")
        unusable("{", "The answer was not JSON.")
        unusable("""```json
{"faults":[]}
```""", "The answer was not JSON.")
    }

    @Test
    fun `an answer that is not the form is unusable, an array root, an extra root key, faults not an array, nine entries`() {
        for (text in listOf(
            "[]",
            "null",
            "1",
            "\"faults\"",
            "{}",
            """{"faults":null}""",
            """{"faults":{}}""",
            """{"faults":"none"}""",
            """{"faults":[],"note":"all good"}""",
            """{"fault":[]}""",
            """{"Faults":[]}""",
            """{"faults":[""" + List(9) { """{"picture":1,"fault":"sliver"}""" }.joinToString(",") + "]}"
        )) {
            unusable(text, notExpected)
        }
        // Eight entries are the most.
        assertIs<LookFound>(
            answer("""{"faults":[""" + List(8) { """{"picture":1,"fault":"sliver"}""" }.joinToString(",") + "]}")
        )
        assertEquals(MAX_LOOK_FAULTS, 8)
    }

    @Test
    fun `an entry that is not an object of exactly a picture and a fault, a picture outside one to three or not a whole number, or a fault word not on the list spoils the whole answer`() {
        for (entry in listOf(
            """1""",
            """"sliver"""",
            """null""",
            """[]""",
            """{}""",
            """{"picture":1}""",
            """{"fault":"sliver"}""",
            """{"picture":1,"fault":"sliver","why":"thin"}""",
            """{"picture":0,"fault":"sliver"}""",
            """{"picture":4,"fault":"sliver"}""",
            """{"picture":-1,"fault":"sliver"}""",
            """{"picture":1.0,"fault":"sliver"}""",
            """{"picture":"1","fault":"sliver"}""",
            """{"picture":1.5,"fault":"sliver"}""",
            """{"picture":null,"fault":"sliver"}""",
            """{"picture":true,"fault":"sliver"}""",
            """{"picture":1,"fault":"taste"}""",
            """{"picture":1,"fault":"Sliver"}""",
            """{"picture":1,"fault":"SLIVER"}""",
            """{"picture":1,"fault":"over_product"}""",
            """{"picture":1,"fault":""}""",
            """{"picture":1,"fault":null}""",
            """{"picture":1,"fault":["sliver"]}""",
            """{"picture":1,"fault":1}"""
        )) {
            unusable("""{"faults":[{"picture":2,"fault":"emptyEnd"},$entry]}""", notOnTheList)
        }
        // With two pictures only, picture 3 is not one.
        val two = look(
            Script(reply("""{"faults":[{"picture":3,"fault":"sliver"}]}""")),
            shown = pictures.take(2),
            named = sizes.take(2)
        )
        assertEquals(notOnTheList, assertIs<LookUnusable>(two).sentence)
    }

    @Test
    fun `a reply over the limit, a status that is cut off and a status that failed are told in their own sentences`() {
        val large = look(Script(HttpReply(200, " ".repeat(MAX_LAYOUT_REPLY_BYTES + 1))))
        assertEquals("Gemini sent a reply that was too large.", assertIs<LookUnusable>(large).sentence)
        val cut = assertIs<LookUnusable>(look(Script(reply("""{"faults":[{"pict""", status = "incomplete"))))
        assertEquals("The answer was cut off before its end.", cut.sentence)
        assertEquals("incomplete", cut.facts.status)
        assertEquals(
            "The answer was cut off before its end.",
            assertIs<LookUnusable>(look(Script(reply("""{"faults":[]}""", status = "requires_continuation")))).sentence
        )
        assertEquals(
            "Gemini returned status failed",
            assertIs<LookFailed>(look(Script(reply("{}", status = "failed")))).sentence
        )
        assertEquals(
            "Gemini returned status blockedscriptbecause",
            assertIs<LookFailed>(look(Script(reply("{}", status = "blocked <script>: because")))).sentence
        )
        assertEquals(
            "Gemini sent a reply that could not be read",
            assertIs<LookFailed>(look(Script(HttpReply(200, "not json")))).sentence
        )
    }

    // The sends.

    @Test
    fun `a 429 on the first request is rate limited after one send, and never sent again`() {
        val limited = Script(HttpReply(429, """{"error":{"message":"quota"}}"""), reply("""{"faults":[]}"""))
        assertIs<LookRateLimited>(look(limited))
        assertEquals(1, limited.bodies.size)
    }

    @Test
    fun `a server error is sent again, three tries at most, and a later answer is read`() {
        val busy = Script(HttpReply(503, "{}"), reply("""{"faults":[]}"""))
        assertIs<LookClean>(look(busy))
        assertEquals(2, busy.bodies.size)
        val server = Script(HttpReply(500, """{"error":{"message":"something went wrong inside"}}"""))
        assertEquals("Gemini returned HTTP 500", assertIs<LookFailed>(look(server)).sentence)
        assertEquals(3, server.bodies.size)
        val silent = Script(HttpReply(0, "x"))
        assertEquals("Gemini did not reply", assertIs<LookFailed>(look(silent)).sentence)
        assertEquals(3, silent.bodies.size)
        val refused = Script(HttpReply(400, "{}"), reply("""{"faults":[]}"""))
        assertEquals("Gemini returned HTTP 400", assertIs<LookFailed>(look(refused)).sentence)
        assertEquals(1, refused.bodies.size)
    }

    @Test
    fun `a 429 after a server error is rate limited, the server error sent once more and no more`() {
        val after = Script(HttpReply(503, "{}"), HttpReply(429, "{}"), reply("""{"faults":[]}"""))
        assertIs<LookRateLimited>(look(after))
        assertEquals(2, after.bodies.size)
    }

    @Test
    fun `nothing to look at, or a count of sizes that is not the count of pictures, or more than three pictures, sends nothing`() {
        val cases = listOf(
            emptyList<PromptPicture>() to emptyList<String>(), pictures to sizes.take(2), pictures.take(2) to sizes,
            (pictures + pictures.take(1)) to (sizes + sizes.take(1))
        )
        for ((shown, named) in cases) {
            val script = Script(reply("""{"faults":[]}"""))
            assertEquals(
                "There is nothing to look at.",
                assertIs<LookFailed>(look(script, shown = shown, named = named)).sentence
            )
            assertTrue(script.bodies.isEmpty())
        }
    }

    @Test
    fun `a call that outlasts the limit is a failed call, and a send that throws is told by a fixed sentence`() {
        val slow = Script(HttpReply(200, "{}"))
        val limited = GeminiDesignLooker("m", retryWait = Duration.ZERO, timeout = 1.seconds) { delay(5_000); slow.send(it) }
        assertEquals("Gemini did not answer in 1 s", assertIs<LookFailed>(runBlocking { limited.look(pictures, sizes) }).sentence)
        val broken = GeminiDesignLooker("m", retryWait = Duration.ZERO) { throw IllegalStateException("secret detail " + encoded[0]) }
        assertEquals("Gemini could not be asked", assertIs<LookFailed>(runBlocking { broken.look(pictures, sizes) }).sentence)
    }

    @Test
    fun `nothing of the pictures is in any result, in its sentence or in its text form`() {
        val results = listOf(
            look(Script(reply("""{"faults":[]}"""))),
            look(Script(reply("""{"faults":[{"picture":1,"fault":"sliver"}]}"""))),
            answer("not json"),
            answer(encoded[0]),
            look(Script(HttpReply(500, encoded[0]))),
            look(Script(HttpReply(429, encoded[0]))),
            look(Script(HttpReply(200, encoded[0]))),
            look(Script(reply(encoded[0]))),
            look(Script(reply(encoded[1], status = "incomplete"))),
            look(Script(reply(encoded[2], status = encoded[1])))
        )
        for (result in results) {
            val shown = result.toString() + (result as? LookUnusable)?.sentence + (result as? LookFailed)?.sentence + result.facts
            for (text in encoded) assertFalse(text.take(24) in shown, shown.take(80))
            assertFalse(pictures[0].bytes.joinToString(",").take(30) in shown)
            assertFalse("secret label" in shown)
        }
    }
}
