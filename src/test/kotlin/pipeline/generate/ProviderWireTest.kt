package io.github.clacy44.creative.pipeline.generate

import io.github.clacy44.creative.pipeline.generate.gemini.GeminiSubjectLocator
import io.github.clacy44.creative.pipeline.generate.gemini.MAX_LAYOUT_REPLY_BYTES
import io.github.clacy44.creative.pipeline.generate.gemini.geminiPlanSchema
import io.github.clacy44.creative.pipeline.generate.gemini.geminiSubjectLocator
import io.github.clacy44.creative.pipeline.model.AspectRatio
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * The bytes of every request body the providers are sent, and the one path of the locator that no other test reaches:
 * the body of a call is written here as the provider receives it, so that a change of how a body is built cannot change
 * a byte without this test saying so.
 */
class ProviderWireTest {
    private val photograph = byteArrayOf(1, 2, 3)
    private val photographBlock = """{"type":"image","mime_type":"image/png","data":"AQID"}"""

    @Test
    fun `a layout request with two pictures and a schema is these bytes`() {
        val pictures = listOf(
            PromptPicture(byteArrayOf(1, 2, 3), "image/png", "a"),
            PromptPicture(byteArrayOf(4, 5, 6), "image/jpeg", "b")
        )
        val body = geminiLayoutRequestBody(
            "m",
            "S",
            "P",
            schema = buildJsonObject { put("type", "object") },
            pictures = pictures,
            thinking = "high"
        )
        assertEquals(
            """{"model":"m","system_instruction":"S","input":[{"type":"text","text":"P"},$photographBlock,{"type":"image","mime_type":"image/jpeg","data":"BAUG"}],""" +
                """"store":false,"generation_config":{"thinking_level":"high","max_output_tokens":65536},""" +
                """"response_format":{"type":"text","mime_type":"application/json","schema":{"type":"object"}}}""",
            body
        )
    }

    @Test
    fun `a layout request with no pictures and no schema is these bytes`() {
        assertEquals(
            """{"model":"m","system_instruction":"S","input":"P","store":false,"generation_config":{"thinking_level":"medium","max_output_tokens":65536},""" +
                """"response_format":{"type":"text","mime_type":"application/json"}}""",
            geminiLayoutRequestBody("m", "S", "P", schema = null)
        )
    }

    @Test
    fun `a locate request is these bytes`() {
        assertEquals(
            """{"model":"m","system_instruction":"You locate one product in one photograph for a layout program. Answer only JSON.",""" +
                """"input":[{"type":"text","text":"P"},$photographBlock],"store":false,""" +
                """"generation_config":{"thinking_level":"low","max_output_tokens":4096},"response_format":{"type":"text","mime_type":"application/json"}}""",
            geminiLocateRequestBody("m", "P", photograph)
        )
    }

    @Test
    fun `a look request is these bytes`() {
        assertEquals(
            """{"model":"m","system_instruction":"You check finished advertising creatives for four visible faults. Answer only JSON.",""" +
                """"input":[{"type":"text","text":"P"},$photographBlock],"store":false,""" +
                """"generation_config":{"thinking_level":"low","max_output_tokens":8192},"response_format":{"type":"text","mime_type":"application/json"}}""",
            geminiLookRequestBody("m", "P", listOf(PromptPicture(photograph, "image/png", "a")))
        )
    }

    @Test
    fun `an image request with a reference photograph is these bytes`() {
        assertEquals(
            """{"model":"m","input":[{"type":"text","text":"P"},{"type":"image","mime_type":"image/jpeg","data":"AQID"}],""" +
                """"response_format":{"type":"image","mime_type":"image/jpeg","aspect_ratio":"1:1","image_size":"2K"}}""",
            geminiImageRequestBody("m", "P", AspectRatio.SQUARE, ReferenceImage(photograph, "image/jpeg"))
        )
    }

    @Test
    fun `an image request with no reference photograph is these bytes`() {
        assertEquals("""{"model":"m","input":"P","response_format":{"type":"image","mime_type":"image/jpeg","aspect_ratio":"1:1","image_size":"2K"}}""", geminiImageRequestBody("m", "P", AspectRatio.SQUARE))
    }

    @Test
    fun `an OpenAI request is these bytes`() {
        assertEquals(
            """{"model":"m","prompt":"P","size":"2048x2048","output_format":"jpeg"}""",
            openAiRequestBody("m", "P", AspectRatio.SQUARE)
        )
    }

    @Test
    fun `a prompt with quotes, a backslash, a line break, a tab and characters outside ASCII is written as these bytes`() {
        val prompt = "q\"b\\n\nt\t\u00e9\uD83D\uDE00\u2028"
        assertEquals(
            """{"model":"m","system_instruction":"S","input":"q\"b\\n\nt\t${"\u00e9\uD83D\uDE00\u2028"}","store":false,""" +
                """"generation_config":{"thinking_level":"medium","max_output_tokens":65536},"response_format":{"type":"text","mime_type":"application/json"}}""",
            geminiLayoutRequestBody("m", "S", prompt, schema = null)
        )
    }

    // The schema grew by two things on 2026-12-07 and nothing else: the plan's optional "typeSet" key (classic, poster,
    // editorial, kicker, caps), and ten more panel shape words (leanRight, leanLeft, dots, hatch, perforation, barcode,
    // rays, rule, cornerMarks, chevrons). The previous pin, 9b6c63fc..., is the digest of this very body with exactly
    // those two additions taken out again (checked by removing them from the text of the merged body and hashing it),
    // so every other byte is as it was. The schema then grew by one thing and nothing else: the optional "tone" key of
    // a picture (none, mono, tinted), which is written once for each of the five shapes. The digest of the body with
    // those five properties taken out again is the one pinned before, so every other byte is as it was. The headline
    // accent then gained the word middleLine, between firstLine and lastLine, and nothing else changed: the plan's
    // direction is not stated in the schema (PlanSchemaTest). The body with that one word taken out again hashes to the
    // digest pinned before it (0466d5be..., checked on 2026-12-09), so the outer pin below is the new one and the inner
    // pin is unchanged. The accent then gained firstWord and lastWord at the end of its list (the one new pin, the
    // outer one, recorded 2026-12-09), and the inner pin is unchanged again: the chain below takes the two words out too.
    @Test
    fun `a layout request with the plan's schema is the bytes it has always been, with the type set, the new panel words, the picture's tone, the button's straddle and circle and the headline accent's middle line`() {
        val body = geminiLayoutRequestBody("m", "S", "P", geminiPlanSchema())
        fun digestOf(text: String) = MessageDigest
            .getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val tone = ",\"tone\":{\"type\":\"string\",\"enum\":[\"none\",\"mono\",\"tinted\",\"deep\"]}"
        assertEquals(5, body.split(tone).size - 1, "the tone is a property of each of the five pictures")
        // The schema then grew by three things and nothing else: the plan's optional "banners" key (the devices of the wide and strip shapes) together with the picture tone's fourth word, "deep";
        // the optional "straddle" key of a button (true or false), written once for each of the five shapes; and the
        // button shape word circle, at the end of that list, five times. Taken out again with the tone, the body is the
        // one pinned before, so every other byte is as it was.
        val banners = ",\"banners\":" + geminiPlanSchema().getValue("properties").jsonObject.getValue("banners").toString()
        val straddle = ",\"straddle\":{\"type\":\"boolean\"}"
        val circle = "[\"pill\",\"rounded\",\"square\",\"circle\"]"
        // The schema then grew by the optional "angle" key of the plan (a whole number), written once, after banners.
        val angle = ",\"angle\":{\"type\":\"integer\"}"
        assertEquals(1, body.split(angle).size - 1, "the angle is one property of the plan")
        val middleLine = "\"firstLine\",\"middleLine\",\"lastLine\""
        // The headline accent then gained the words firstWord and lastWord, at the end of its list, and nothing else
        // changed: with those two words taken out again the body hashes to the digest pinned before them, which is the
        // inner pin below.
        val words = ",\"firstWord\",\"lastWord\""
        assertEquals(1, body.split(words).size - 1, "firstWord and lastWord are the last words of the one headline accent")
        assertEquals(1, body.split(banners).size - 1, "banners is one property of the plan")
        assertEquals(5, body.split(straddle).size - 1, "the straddle is a property of each of the five buttons")
        assertEquals(5, body.split(circle).size - 1, "the circle is a word of the shape of each of the five buttons")
        assertEquals(1, body.split(middleLine).size - 1, "middleLine is a word of the one headline accent")
        assertEquals(
            "11a7426deba857016b6beb73f6315f88f4c8717e63e43bd7ca03a9187ff1eb2a",
            digestOf(
                body
                    .replace(angle, "")
                    .replace(banners, "")
                    .replace(tone, "")
                    .replace(straddle, "")
                    .replace(circle, "[\"pill\",\"rounded\",\"square\"]")
                    .replace(words, "")
                    .replace(middleLine, "\"firstLine\",\"lastLine\"")
            )
        )
        assertEquals("571e193937ffe73cf2e01ff2e8db4f5a4c59e942dc0636d71c0a7b6a7f4e6568", digestOf(body))
    }

    @Test
    fun `a reply of more than the cap that a scripted send returns is unusable for the locator, after one send`() {
        var sends = 0
        val locator = GeminiSubjectLocator("m", { false }, client = FakeProvider.of { sends++; HttpReply(200, " ".repeat(MAX_LAYOUT_REPLY_BYTES + 1)) }.textClient())
        val result = runBlocking { locator.locate(photograph, "Can", "A can.") }
        assertEquals("Gemini sent a reply that was too large.", assertIs<SubjectUnusable>(result).sentence)
        assertEquals(1, sends)
    }

    @Test
    fun `the locator on the real transport sends the key in a header and not in the body, and reads a recorded answer`() {
        val answer = """{"status":"completed","steps":[{"type":"model_output","content":[{"type":"text","text":"{\"found\":false}"}]}]}"""
        val provider = FakeProvider.replying(HttpReply(200, answer))
        val found = runBlocking { geminiSubjectLocator(TEST_KEY, "m", { false }, provider.baseUrl).locate(photograph, "Can", "A can.") }
        assertIs<SubjectNotFound>(found)
        val request = provider.received.single()
        assertEquals(listOf(TEST_KEY), request.header("x-goog-api-key"), "the key is in the header")
        assertFalse(TEST_KEY in request.body, "and not in the body")
    }
}
