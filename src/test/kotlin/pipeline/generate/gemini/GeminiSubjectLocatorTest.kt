package io.github.clacy44.creative.pipeline.generate.gemini

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.generate.FakeProvider
import io.github.clacy44.creative.pipeline.generate.HoldingServer
import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.generate.LayoutCallFacts
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import io.github.clacy44.creative.pipeline.generate.SubjectFailed
import io.github.clacy44.creative.pipeline.generate.SubjectFound
import io.github.clacy44.creative.pipeline.generate.SubjectLocation
import io.github.clacy44.creative.pipeline.generate.SubjectNotFound
import io.github.clacy44.creative.pipeline.generate.SubjectRateLimited
import io.github.clacy44.creative.pipeline.generate.SubjectUnusable
import io.github.clacy44.creative.pipeline.generate.geminiLayoutRequestBody
import io.github.clacy44.creative.pipeline.generate.geminiLocateRequestBody
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.prompt.MAX_PROMPT_VALUE
import io.github.clacy44.creative.pipeline.template.plan.prompt.PlanBrief
import io.github.clacy44.creative.pipeline.template.plan.prompt.PlanProduct
import io.github.clacy44.creative.pipeline.template.plan.prompt.planUserPrompt
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.studio.keys.holdsKey
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * The locator of the product in a photograph on the shared Gemini transport, over scripted replies: no network is
 * touched.
 */
class GeminiSubjectLocatorTest {
    private val photograph = ByteArray(400) { (it * 31 + 7).toByte() }
    private val photographText = Base64.getEncoder().encodeToString(photograph)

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
        fun send(body: String): HttpReply = replies[minOf(bodies.size, replies.size - 1)].also { bodies += body }
    }

    private fun locate(
        script: Script,
        name: String = "Citrus Sparkling Water",
        description: String = "A 330 ml can of sparkling water.",
        timeout: Duration = LOCATE_CALL_TIMEOUT
    ): SubjectLocation =
        runBlocking {
            GeminiSubjectLocator("some-model", { holdsKey(it, emptyList()) }, timeout = timeout, client = FakeProvider.of { script.send(it) }.textClient()).locate(photograph, name, description)
        }

    private fun answer(text: String): SubjectLocation = locate(Script(reply(text)))

    private fun unusable(text: String) = assertIs<SubjectUnusable>(answer(text), text)

    // The request.

    @Test
    fun `the request holds the model, the two texts word for word, the photograph as inline PNG data, thinking low and the output budget`() {
        val script = Script(reply("""{"found":false}"""))
        locate(script)
        val body = Json.parseToJsonElement(script.bodies.single()).jsonObject
        assertEquals(
            setOf("model", "system_instruction", "input", "store", "generation_config", "response_format"),
            body.keys
        )
        assertEquals("some-model", body.getValue("model").jsonPrimitive.content)
        assertEquals(
            "You locate one product in one photograph for a layout program. Answer only JSON.",
            body.getValue("system_instruction").jsonPrimitive.content
        )
        assertEquals("false", body.getValue("store").jsonPrimitive.content)
        val input = body.getValue("input").jsonArray.map { it.jsonObject }
        assertEquals(2, input.size)
        assertEquals("text", input[0].getValue("type").jsonPrimitive.content)
        assertEquals(
            "The photograph may show this product: Citrus Sparkling Water. A 330 ml can of sparkling water. Find the product itself (the pack, bottle, can, jar or object that is sold), " +
                "not the props, hands, table or scenery around it, and not its shadow or reflection. If several units of it are shown together, box the group that reads as the subject. " +
                "Answer {\"found\": true, \"box_2d\": [ymin, xmin, ymax, xmax]} with the tightest box around it, each number an integer from 0 to 1000, in thousandths of the photograph's height (y) and width (x). " +
                "Answer {\"found\": false} when the product is not clearly in the photograph.",
            input[0].getValue("text").jsonPrimitive.content
        )
        assertEquals("image", input[1].getValue("type").jsonPrimitive.content)
        assertEquals("image/png", input[1].getValue("mime_type").jsonPrimitive.content)
        assertContentEquals(photograph, Base64.getDecoder().decode(input[1].getValue("data").jsonPrimitive.content))
        val generation = body.getValue("generation_config").jsonObject
        assertEquals(setOf("thinking_level", "max_output_tokens"), generation.keys)
        assertEquals("low", generation.getValue("thinking_level").jsonPrimitive.content)
        assertEquals(4096, generation.getValue("max_output_tokens").jsonPrimitive.content.toInt())
        val format = body.getValue("response_format").jsonObject
        assertEquals("application/json", format.getValue("mime_type").jsonPrimitive.content)
    }

    @Test
    fun `the locator names its provider, model and thinking level`() {
        val locator = GeminiSubjectLocator("some-model", { false }, client = FakeProvider.of { HttpReply(200, "{}") }.textClient())
        assertEquals("gemini", locator.id)
        assertEquals("some-model", locator.model)
        assertEquals("low", locator.thinkingLevel)
        assertEquals(
            DEFAULT_GEMINI_LAYOUT_MODEL,
            GeminiSubjectLocator(holdsKey = { false }, client = FakeProvider.of { HttpReply(200, "{}") }.textClient()).model
        )
    }

    @Test
    fun `white space in the name or description is one space and an empty description leaves no gap`() {
        assertTrue(
            locatePrompt("Can\nOne", "A  can\r\nof water.").startsWith(
                "The photograph may show this product: Can One. A can of water. Find"
            )
        )
        assertTrue(locatePrompt("Can", "  ").startsWith("The photograph may show this product: Can. Find"))
    }

    // The answer.

    @Test
    fun `a box is a found product, as fractions of the photograph, and the call's facts come with it`() {
        val sent = reply("""{"found":true,"box_2d":[200,100,800,500]}""", usage = """{"total_input_tokens":300,"total_output_tokens":20,"total_thought_tokens":5,"total_tokens":325}""")
        val found = assertIs<SubjectFound>(locate(Script(sent)))
        assertEquals(Frac(0.1, 0.2, 0.4, 0.6), found.box)
        assertEquals(
            LayoutCallFacts(
                status = "completed",
                inputTokens = 300,
                outputTokens = 20,
                thoughtTokens = 5,
                totalTokens = 325
            ),
            found.facts
        )
    }

    @Test
    fun `the request is the layout writer's own body with the locator's settings, and the reply is read by the writer's reader`() {
        val prompt = locatePrompt("Citrus Sparkling Water", "A 330 ml can of sparkling water.")
        assertEquals(
            geminiLayoutRequestBody(
                "some-model",
                LOCATE_SYSTEM,
                prompt,
                schema = null,
                pictures = listOf(PromptPicture(photograph, "image/png", "photograph")),
                thinking = LOCATE_THINKING,
                maxOutputTokens = LOCATE_MAX_OUTPUT_TOKENS
            ),
            geminiLocateRequestBody("some-model", prompt, photograph)
        )
        // The writer's own body keeps the writer's budget: the shared builder only takes the number as a parameter.
        val writers = Json
            .parseToJsonElement(geminiLayoutRequestBody("some-model", "system", "prompt", schema = null))
            .jsonObject
            .getValue("generation_config")
            .jsonObject
        assertEquals(65_536, writers.getValue("max_output_tokens").jsonPrimitive.content.toInt())
        val provider = FakeProvider.replying(reply("""{"found":false}""", usage = """{"total_input_tokens":300,"total_tokens":325}"""))
        val read = assertIs<GeminiOutcome.Answer>(
            runBlocking { provider.textClient().askText(geminiLocateRequest("some-model", prompt, photograph), 30.seconds) }
        )
        assertEquals("""{"found":false}""", read.text)
        assertEquals(LayoutCallFacts(status = "completed", inputTokens = 300, totalTokens = 325), read.facts)
    }

    @Test
    fun `a key given twice in the answer is unusable, by the one scan the plan reader uses`() {
        unusable("""{"found":false,"found":true,"box_2d":[100,100,500,500]}""")
        unusable("""{"found":true,"box_2d":[100,100,500,500],"box_2d":[0,0,10,10]}""")
        assertIs<SubjectFound>(answer("""{"found":true,"box_2d":[100,100,500,500]}"""))
    }

    @Test
    fun `found false is not found`() {
        assertIs<SubjectNotFound>(answer("""{"found": false}"""))
    }

    @Test
    fun `an answer that is not the form is unusable, not JSON, no found, no box, three numbers, a non-integer, a string element, too deep`() {
        for (text in listOf(
            "",
            "  ",
            "no product here",
            "{",
            "[1,2,3,4]",
            "null",
            "\"found\"",
            "{}",
            """{"found":"true","box_2d":[0,0,500,500]}""",
            """{"found":1}""",
            """{"found":true}""",
            """{"found":true,"box_2d":null}""",
            """{"found":true,"box_2d":{"a":1}}""",
            """{"found":true,"box_2d":[100,100,500]}""",
            """{"found":true,"box_2d":[100,100,500,500,600]}""",
            """{"found":true,"box_2d":[100,100.5,500,500]}""",
            """{"found":true,"box_2d":[100,100,500.0,500]}""",
            """{"found":true,"box_2d":[100,"100",500,500]}""",
            """{"found":true,"box_2d":[100,null,500,500]}""",
            """{"found":true,"box_2d":[100,[1],500,500]}""",
            """{"found":true,"box_2d":[100,1e2,500,500]}""",
            """{"found":true,"box_2d":[100,true,500,500]}""",
            """{"found":true,"box_2d":[100,100,500,99999999999]}""",
            "[".repeat(5000),
            """{"found":true,"x":""" + "[".repeat(40) + "]".repeat(40) + "}",
            "{\"found\":true," + "a".repeat(5000) + "}"
        )) {
            assertIs<SubjectUnusable>(answer(text), text.take(60))
        }
    }

    @Test
    fun `a box outside the photograph or of no plausible size is unusable, negative, above 1000, inverted, under 2 percent, over 90 percent`() {
        for (box in listOf(
            "[-1,100,500,500]",
            "[100,-5,500,500]",
            "[100,100,1001,500]",
            "[100,100,500,1001]",
            "[500,100,100,500]",
            "[100,500,500,100]",
            "[100,100,100,500]",
            "[100,100,500,100]",
            "[0,0,100,190]",
            "[0,0,1000,19]",
            "[0,0,1000,901]",
            "[0,0,901,1000]",
            "[0,0,1000,1000]"
        )) {
            assertIs<SubjectUnusable>(answer("""{"found":true,"box_2d":$box}"""), box)
        }
        // The limits themselves are inside: exactly 2 percent and exactly 90 percent of the area.
        assertIs<SubjectFound>(answer("""{"found":true,"box_2d":[0,0,100,200]}"""))
        assertIs<SubjectFound>(answer("""{"found":true,"box_2d":[0,0,1000,900]}"""))
        assertIs<SubjectFound>(answer("""{"found":true,"box_2d":[0,0,900,1000]}"""))
    }

    @Test
    fun `an answer with no text is unusable, and one that is cut off is unusable with its status word`() {
        assertIs<SubjectUnusable>(locate(Script(HttpReply(200, """{"status":"completed","steps":[]}"""))))
        val cut = assertIs<SubjectUnusable>(
            locate(Script(reply("""{"found":true,"box_2d":[0,0,50""", status = "incomplete")))
        )
        assertEquals("incomplete", cut.facts.status)
        assertIs<SubjectUnusable>(
            locate(Script(reply("""{"found":true,"box_2d":[100,100,500,500]}""", status = "requires_continuation")))
        )
        assertEquals(
            "Gemini returned status failed",
            assertIs<SubjectFailed>(locate(Script(reply("{}", status = "failed")))).sentence
        )
        assertEquals(
            "Gemini returned status blockedscriptbecause",
            assertIs<SubjectFailed>(locate(Script(reply("{}", status = "blocked <script>: because")))).sentence
        )
    }

    @Test
    fun `a reply that cannot be read is a failed call`() {
        assertEquals(
            "Gemini sent a reply that could not be read",
            assertIs<SubjectFailed>(locate(Script(HttpReply(200, "not json")))).sentence
        )
    }

    @Test
    fun `a status that is not 200 is a failed call told by its status line only, and a 429 is rate limited`() {
        val server = Script(HttpReply(500, """{"error":{"message":"something went wrong inside"}}"""))
        assertEquals("Gemini returned HTTP 500", assertIs<SubjectFailed>(locate(server)).sentence)
        assertEquals(3, server.bodies.size, "a server error is tried three times, as the layout writer does")
        assertEquals("Gemini returned HTTP 400", assertIs<SubjectFailed>(locate(Script(HttpReply(400, "{}")))).sentence)
        assertEquals(
            "Gemini did not reply",
            assertIs<SubjectFailed>(locate(Script(HttpReply(0, "connection refused")))).sentence
        )
        val limited = Script(HttpReply(429, """{"error":{"message":"quota"}}"""))
        assertIs<SubjectRateLimited>(locate(limited))
        assertEquals(1, limited.bodies.size, "a 429 is not sent again and reports the limit")
        val later = Script(HttpReply(429, "{}"), reply("""{"found":true,"box_2d":[100,100,500,500]}"""))
        assertIs<SubjectRateLimited>(
            locate(later),
            "a 429 is not sent again, so the answer that would follow it is never asked for"
        )
        assertEquals(1, later.bodies.size)
    }

    @Test
    fun `a 429 on any try is rate limited when the call ends without an answer`() {
        val server = Script(
            HttpReply(503, "{}"),
            HttpReply(429, "{}"),
            reply("""{"found":true,"box_2d":[100,100,500,500]}""")
        )
        assertIs<SubjectRateLimited>(locate(server))
        assertEquals(
            2,
            server.bodies.size,
            "the server error is sent again once, and the 429 that answers it ends the call"
        )
        val silent = Script(
            HttpReply(0, "x"),
            HttpReply(429, "{}"),
            reply("""{"found":true,"box_2d":[100,100,500,500]}""")
        )
        assertIs<SubjectRateLimited>(locate(silent))
        assertEquals(2, silent.bodies.size)
    }

    @Test
    fun `a reply with status 0 or a server error is sent again, up to three tries, and a later answer is read`() {
        val silent = Script(HttpReply(0, "x"))
        assertEquals("Gemini did not reply", assertIs<SubjectFailed>(locate(silent)).sentence)
        assertEquals(3, silent.bodies.size, "no reply is tried three times")
        val broken = Script(
            HttpReply(500, "{}"),
            HttpReply(0, "x"),
            reply("""{"found":true,"box_2d":[100,100,500,500]}""")
        )
        assertIs<SubjectFound>(
            locate(broken),
            "a server error and then no reply are sent again, and the third reply is the answer"
        )
        assertEquals(3, broken.bodies.size)
        val busy = Script(HttpReply(503, "{}"), reply("""{"found":false}"""))
        assertIs<SubjectNotFound>(locate(busy))
        assertEquals(2, busy.bodies.size)
        val refused = Script(HttpReply(400, "{}"), reply("""{"found":false}"""))
        assertIs<SubjectFailed>(locate(refused))
        assertEquals(1, refused.bodies.size, "a reply that is neither a server error nor missing ends the call")
    }

    @Test
    fun `found that is not exactly true or false, a number with a leading zero, or a repeated key is unusable`() {
        for (text in listOf(
            """{"found":TRUE,"box_2d":[100,100,500,500]}""",
            """{"found":False}""",
            """{"found":True,"box_2d":[100,100,500,500]}""",
            """{"found":true,"box_2d":[0100,100,500,500]}""",
            """{"found":true,"box_2d":[100,100,500,500],"found":false}""",
            """{"found":false,"found":true,"box_2d":[100,100,500,500]}""",
            """{"found":true,"box_2d":[0,0,10,10],"box_2d":[100,100,500,500]}"""
        )) {
            assertIs<SubjectUnusable>(answer(text), text)
        }
    }

    @Test
    fun `a call that outlasts the limit, and a server error, are failed calls`() {
        HoldingServer().use { server ->
            // The limit is long enough for a first call of the JVM to have sent its request, which loads the SDK's classes.
            val slow = GeminiSubjectLocator("m", { false }, timeout = 3.seconds, client = server.textClient())
            val started = TimeSource.Monotonic.markNow()
            assertTrue(assertIs<SubjectFailed>(runBlocking { slow.locate(photograph, "Can", "A can.") }).sentence.startsWith("Gemini did not answer in"))
            assertTrue(started.elapsedNow() < 20.seconds, "the call did not wait for the server")
            assertTrue(server.awaitLetGo(1, 5.seconds), "the connection was closed")
        }
        val broken = GeminiSubjectLocator("m", { false }, client = FakeProvider.replying(HttpReply(500, "secret detail " + photographText)).textClient())
        val failed = assertIs<SubjectFailed>(runBlocking { broken.locate(photograph, "Can", "A can.") })
        assertEquals("Gemini returned HTTP 500", failed.sentence)
        assertFalse(photographText in failed.toString())
    }

    @Test
    fun `a name or description that looks like a key, and no photograph, send nothing`() {
        val key = "AIzaSyFAKE0123456789abcdefghijklmnop"
        for ((name, description) in listOf(key to "A can.", "Can" to key, "Can" to "sk-proj-abc123def456", "Can" to "a".repeat(20) + "1".repeat(20))) {
            val script = Script(reply("""{"found":false}"""))
            val failed = assertIs<SubjectFailed>(locate(script, name, description))
            assertTrue(script.bodies.isEmpty(), "nothing is sent for: " + name.take(8))
            assertFalse(key in failed.sentence)
            assertFalse("sk-proj" in failed.sentence)
        }
        val none = Script(reply("""{"found":false}"""))
        assertIs<SubjectFailed>(
            runBlocking { GeminiSubjectLocator("m", { false }, client = FakeProvider.of { none.send(it) }.textClient()).locate(ByteArray(0), "Can", "A can.") }
        )
        assertTrue(none.bodies.isEmpty())
    }

    @Test
    fun `nothing of the photograph is in any result, in its sentence or in its text form`() {
        val results = listOf(
            locate(Script(reply("""{"found":true,"box_2d":[100,100,500,500]}"""))),
            locate(Script(reply("""{"found":false}"""))),
            answer("not json"),
            answer("""{"found":true,"box_2d":[0,0,5,5]}"""),
            locate(Script(HttpReply(500, photographText))),
            locate(Script(HttpReply(429, photographText))),
            locate(Script(HttpReply(200, photographText))),
            locate(Script(reply(photographText))), 
            locate(Script(reply(photographText, status = "incomplete")))
        )
        for (result in results) {
            val shown = result.toString() + (result as? SubjectUnusable)?.sentence + (result as? SubjectFailed)?.sentence
            assertFalse(photographText.take(24) in shown, shown.take(80))
            assertFalse(photograph.joinToString(",").take(30) in shown)
        }
    }

    @Test
    fun `a status word of any characters is cut to letters, digits and underscores`() {
        // The status word is the provider's own text, cut to 40 letters, digits and underscores, as in the layout
        // writer.
        for (status in listOf(photographText, "blocked <script>: because " + "x".repeat(100), "a/b+c=d " + photographText)) {
            val failed = assertIs<SubjectFailed>(locate(Script(reply("{}", status = status))))
            assertTrue(Regex("Gemini returned status [a-z0-9_]{1,40}").matches(failed.sentence), failed.sentence)
        }
    }

    // The texts are cut as the layout request cuts them.

    /**
     * The layout request of a campaign whose one product is [name] and [description], as the designer would send it.
     */
    private fun layoutRequestFor(name: String, description: String): String = planUserPrompt(
        PlanBrief(
            brandName = "MigaSol",
            voice = null,
            tokens = migasol.tokens,
            message = "Make mornings golden",
            cta = null,
            eyebrow = null,
            legalRequired = false,
            products = listOf(PlanProduct(name, description)),
            audience = "Families",
            region = "Mexico",
            languages = listOf("en"),
            formats = builtInFormats()
        )
    )

    @Test
    fun `a name and a description longer than the layout request's limit are sent cut to the same characters that the layout request sends`() {
        val name = "  Citrus " + "N".repeat(MAX_PROMPT_VALUE)
        val description = "\n  A 330 ml can of sparkling water with a long story. " + "0123456789".repeat(40) + " the end."
        assertTrue(name.trim().length > MAX_PROMPT_VALUE && description.trim().length > MAX_PROMPT_VALUE)
        val script = Script(reply("""{"found":false}"""))
        locate(script, name, description)
        val sent = Json
            .parseToJsonElement(script.bodies.single())
            .jsonObject
            .getValue("input")
            .jsonArray
            .first()
            .jsonObject
            .getValue("text")
            .jsonPrimitive.content
        val line = layoutRequestFor(name, description).lines().single { it.startsWith("product 1: ") }
        val quoted = Regex("""product 1: ("(?:[^"\\]|\\.)*"): ("(?:[^"\\]|\\.)*")""").matchEntire(line)?.groupValues ?: error("the layout request has no product line: $line")
        val (nameInLayout, descriptionInLayout) = quoted.drop(1).map { Json.decodeFromString<String>(it) }
        assertEquals(MAX_PROMPT_VALUE, nameInLayout.length)
        assertEquals(MAX_PROMPT_VALUE, descriptionInLayout.length)
        assertTrue(
            sent.startsWith(
                "The photograph may show this product: $nameInLayout. $descriptionInLayout Find the product itself"
            ),
            sent.take(700)
        )
        assertFalse("the end." in sent, "nothing of the description past the cut is sent")
        assertFalse(name.trim() in sent)
    }

    @Test
    fun `a key that lies past the cut of the name or the description still refuses the call, and nothing is sent`() {
        val key = "ledger-Q7x9-notashape"
        val plain = "Citrus water in a can. ".repeat(20)
        for ((name, description) in listOf((plain + key) to "A can.", "Can" to (plain + key))) {
            assertTrue(name.length > MAX_PROMPT_VALUE || description.length > MAX_PROMPT_VALUE)
            assertFalse(
                key in layoutRequestFor(name, description),
                "the layout request does not hold the key, which lies past its cut"
            )
            val script = Script(reply("""{"found":false}"""))
            val failed = runBlocking { GeminiSubjectLocator("m", { holdsKey(it, listOf(key)) }, client = FakeProvider.of { script.send(it) }.textClient()).locate(photograph, name, description) }
            assertIs<SubjectFailed>(failed)
            assertTrue(script.bodies.isEmpty(), "the whole text is checked, so nothing is sent")
            assertFalse(key in failed.sentence)
        }
    }
}
