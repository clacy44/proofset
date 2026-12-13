package io.github.clacy44.creative.studio.delivery

import io.github.clacy44.creative.pipeline.generate.HoldingServer
import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.examplesFolder
import io.github.clacy44.creative.studio.keys.CapturedLogs
import io.github.clacy44.creative.studio.keys.KeyedStudio
import io.github.clacy44.creative.studio.keys.assertNoPiece
import io.github.clacy44.creative.studio.keys.keyedStudio
import io.github.clacy44.creative.studio.keys.settingsFileWith
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.stubTokens
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.testCatalog
import io.github.clacy44.creative.studio.workspace.replaceFile
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir

class DeliveryRoutesTest {
    @TempDir
    lateinit var dir: Path

    private val logs = CapturedLogs()

    private val stubs = Stubs()

    @AfterTest
    fun closeAll() {
        logs.detach()
        stubs.close()
    }

    private val settings: Path get() = dir.resolve("settings").resolve(".env")

    private val url = "/api/settings/delivery"

    private fun body(address: String = TEST_ADDRESS, key: String = TEST_HOOK_KEY) = """{"address":"$address","key":"$key"}"""

    private suspend fun HttpResponse.ok(): JsonObject {
        val text = bodyAsText()
        assertEquals(HttpStatusCode.OK, status, text)
        return text.obj()
    }

    /** Every answer of the settings has these fields and no other; a field with no value is left out. */
    private fun assertShape(view: JsonObject, vararg fields: String) = assertEquals(fields.toSet(), view.keys)

    private fun assertLeaks(text: String, where: String) =
        assertNoPiece(text, where, TEST_HOOK_KEY, TEST_HOOK_KEY_TWO, TEST_TOKEN, TEST_TOKEN_TWO)

    /** A save of [TEST_ADDRESS] as JSON that carries [headers] besides the page's own. */
    private suspend fun HttpClient.putWith(vararg headers: Pair<String, String>): HttpResponse = put(url) {
        contentType(ContentType.Application.Json)
        setBody(body())
        headers.forEach { (name, value) -> header(name, value) }
    }

    private fun fileBytes(): ByteArray = Files.readAllBytes(settings)

    /** One field of the error of an answer's text. */
    private fun String.errorField(name: String): String = obj().getValue("error").jsonObject.str(name)

    @Test
    fun `the page sees the host only - the answers of GET, PUT and DELETE have the four fields and no piece of the key or the path`() = testApplication {
        val studio = keyedStudio(dir)
        application { studioModule(studio.app) }

        val off = client.get(url)
        assertEquals("no-store", off.headers[HttpHeaders.CacheControl])
        val offView = off.ok()
        assertShape(offView, "configured", "editable")
        assertFalse(offView.getValue("configured").jsonPrimitive.boolean)
        assertTrue(offView.getValue("editable").jsonPrimitive.boolean)

        val saved = client.putJson(url, body())
        assertEquals("no-store", saved.headers[HttpHeaders.CacheControl])
        val savedText = saved.bodyAsText()
        assertLeaks(savedText, "the answer of the save")
        val savedView = savedText.obj()
        assertShape(savedView, "configured", "host", "editable")
        assertEquals("hook.example.test", savedView.str("host"))
        assertTrue(savedView.getValue("configured").jsonPrimitive.boolean)

        val shown = client.get(url)
        assertLeaks(shown.bodyAsText(), "the state")
        assertEquals(savedView, shown.ok())

        val replaced = client.putJson(url, body(TEST_ADDRESS_TWO, TEST_HOOK_KEY_TWO))
        assertLeaks(replaced.bodyAsText(), "the answer of the replacement")
        assertEquals("relay.example.test:8443", client.get(url).ok().str("host"))

        val removed = client.delete(url)
        assertEquals("no-store", removed.headers[HttpHeaders.CacheControl])
        val removedText = removed.bodyAsText()
        assertLeaks(removedText, "the answer of the removal")
        assertEquals(offView, removedText.obj())
        assertEquals(offView, client.get(url).ok())

        assertLeaks(logs.text, "the log")
        assertContains(logs.messages, "The delivery webhook was saved in the settings file.")
        assertContains(logs.messages, "The delivery webhook was removed from the settings file.")

        val planted = """{"configured":true,"host":"$TEST_HOOK_KEY"}"""
        assertFailsWith<AssertionError>("a planted answer is flagged") { assertLeaks(planted, "a planted answer") }
    }

    @Test
    fun `a save and a removal reach the file as two lines, the studio's webhook, and the next studio`() = testApplication {
        val studio = keyedStudio(dir, settingsFile = settingsFileWith(settings, "A=1\n"))
        application { studioModule(studio.app) }

        client.putJson(url, body()).ok()
        assertEquals("A=1\n$WEBHOOK_URL_SETTING=$TEST_ADDRESS\n$WEBHOOK_KEY_SETTING=$TEST_HOOK_KEY\n", String(fileBytes(), Charsets.UTF_8))
        assertEquals("hook.example.test", studio.app.webhookSettings.current()?.host)
        assertEquals("hook.example.test", keyedStudio(dir).app.webhookSettings.current()?.host)

        client.delete(url).ok()
        assertEquals("A=1\n", String(fileBytes(), Charsets.UTF_8))
        assertNull(studio.app.webhookSettings.current())
        assertEquals(setOf(TEST_HOOK_KEY, TEST_TOKEN), studio.store.held().toSet())
    }

    @Test
    fun `a save is refused unless it is JSON, from the studio's own page, with no query string and no other origin, and the same save from the page is accepted`() = testApplication {
        val studio = keyedStudio(dir, settingsFile = settingsFileWith(settings, "A=1\n"))
        application { studioModule(studio.app) }
        val before = fileBytes()
        val refused = mutableListOf<HttpResponse>()

        refused += client.put(url) { contentType(ContentType.Text.Plain); setBody(body()) }
        refused += client.put(url) { setBody(body()) }
        refused += client.put(url) {
            contentType(ContentType.Application.FormUrlEncoded)
            setBody("address=$TEST_ADDRESS&key=$TEST_HOOK_KEY")
        }
        assertEquals(listOf(HttpStatusCode.UnsupportedMediaType), refused.map { it.status }.distinct())
        assertEquals("The webhook must be sent as JSON.", refused.first().bodyAsText().errorField("message"))
        refused.clear()

        refused += bare.putJson(url, body())

        for (site in listOf("cross-site", "same-site", "none"))
            refused += client.putWith("Sec-Fetch-Site" to site)

        refused += client.putWith(HttpHeaders.Host to "evil.example")

        for (origin in listOf("http://evil.example", "https://localhost", "http://localhost:1", "null", "http://127.0.0.1"))
            refused += client.putWith(HttpHeaders.Origin to origin)

        refused += client.delete(url) { header(HttpHeaders.Origin, "http://evil.example") }
        refused += bare.delete(url)

        for (answer in refused)
            assertError(answer, HttpStatusCode.Forbidden, "forbidden")

        assertError(client.putJson("$url?address=$TEST_ADDRESS", body()), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.get("$url?x=1"), HttpStatusCode.BadRequest, "bad_request")
        assertContentEquals(before, fileBytes())
        assertNull(studio.app.webhookSettings.current())

        val own = client.putWith(HttpHeaders.Origin to "http://localhost", "Sec-Fetch-Site" to "same-origin")
        assertEquals(HttpStatusCode.OK, own.status, own.bodyAsText())
        assertEquals("hook.example.test", studio.app.webhookSettings.current()?.host)
        assertLeaks(logs.text, "the log")
    }

    @Test
    fun `every answer of the settings forbids keeping it, the refusals of the route included`() = testApplication {
        val studio = keyedStudio(dir, settingsFile = settingsFileWith(settings, "A=1\n"))
        application { studioModule(studio.app) }
        val answers = listOf(
            client.get(url),
            client.putJson(url, body()),
            client.putJson(url, "{}"),
            client.putJson("$url?x=1", body()),
            client.put(url) { setBody(body()) },
            client.putWith(HttpHeaders.Origin to "http://evil.example"),
            client.delete(url),
            client.get("$url/nothing-here"),
            client.post("$url/nothing-here")
        )

        for (answer in answers)
            assertEquals("no-store", answer.headers[HttpHeaders.CacheControl], answer.status.toString())
    }

    @Test
    fun `a body that is not the expected JSON is refused with a fixed sentence that quotes nothing of what was sent, and writes nothing`() = testApplication {
        val studio = keyedStudio(dir, settingsFile = settingsFileWith(settings, "A=1\n"))
        application { studioModule(studio.app) }
        val before = fileBytes()
        val bodies = listOf(
            """{"address": "$TEST_ADDRESS", "key": "$TEST_HOOK_KEY""",
            """{"address": 12345678901234567890123, "key": "$TEST_HOOK_KEY"}""",
            """{"address": ["$TEST_ADDRESS"], "key": "$TEST_HOOK_KEY"}""",
            """{"address":"$TEST_ADDRESS","key":"$TEST_HOOK_KEY","extra":"$TEST_HOOK_KEY_TWO"}""",
            """{"address":"$TEST_ADDRESS"}""",
            """{"key":"$TEST_HOOK_KEY"}""",
            """{"Address":"$TEST_ADDRESS","Key":"$TEST_HOOK_KEY"}""",
            """{"$TEST_HOOK_KEY": "$TEST_HOOK_KEY_TWO"}""",
            TEST_ADDRESS,
            TEST_HOOK_KEY,
            "",
            "null",
            """["$TEST_HOOK_KEY"]"""
        )

        for (sent in bodies) {
            val answer = client.putJson(url, sent)
            val text = answer.bodyAsText()

            assertEquals(HttpStatusCode.BadRequest, answer.status, text)
            assertEquals("The request body must be {\"address\": \"…\", \"key\": \"…\"} with both as text.", text.errorField("message"))
            assertLeaks(text, "the refusal")
            assertNoPiece(text, "the refusal", TEST_ADDRESS)
        }

        assertContentEquals(before, fileBytes())
        assertNull(studio.app.webhookSettings.current())
        assertLeaks(logs.text, "the log")
        assertFalse("hook.example.test" in logs.text, "the log names no host")
    }

    @Test
    fun `a pair that breaks a rule is refused with the sentence of the rule, quoting neither, and writes nothing`() = testApplication {
        val studio = keyedStudio(dir, settingsFile = settingsFileWith(settings, "A=1\n"))
        application { studioModule(studio.app) }
        val before = fileBytes()
        val pairs = listOf(
            "http://hook.example.test/hooks/q7Vd3mXk9TzR2wLp5NbY8sHc" to TEST_HOOK_KEY,
            "https://hook.example.test/short" to TEST_HOOK_KEY,
            TEST_ADDRESS to "short12",
            TEST_ADDRESS to "https://hook.example.test/x",
            "" to ""
        )

        for ((address, key) in pairs) {
            val answer = client.putJson(url, body(address, key))
            val text = answer.bodyAsText()

            assertEquals(HttpStatusCode.BadRequest, answer.status, text)
            assertEquals(webhookProblem(address, key), text.errorField("message"))
            assertLeaks(text, "the refusal")
            assertNoPiece(text, "the refusal", address, key)
        }

        assertContentEquals(before, fileBytes())
        assertNull(studio.app.webhookSettings.current())
        assertTrue(studio.store.held().isEmpty(), "a refused value is never held")
    }

    @Test
    fun `a settings file that cannot be written is a 500 with a fixed sentence, a file that is not text is a 409, and neither changes anything`() = testApplication {
        val file = settingsFileWith(settings, "A=1\n")
        val studio = keyedStudio(dir, settingsFile = file, move = { _, _ -> throw IOException("the move failed") })
        application { studioModule(studio.app) }
        val before = fileBytes()

        val failed = client.putJson(url, body())
        val text = failed.bodyAsText()
        assertEquals(HttpStatusCode.InternalServerError, failed.status, text)
        assertEquals("settings_not_saved", text.errorField("code"))
        val sentence = "The delivery webhook could not be saved: Proofset's settings file could not be written. Nothing was changed."
        assertEquals(sentence, text.errorField("message"))
        assertLeaks(text, "the answer")
        assertContentEquals(before, fileBytes())
        assertNull(studio.app.webhookSettings.current())
        assertFalse(client.get(url).ok().getValue("configured").jsonPrimitive.boolean)
        assertLeaks(logs.text, "the log")

        val broken = byteArrayOf(0x41, 0x3d, 0xff.toByte(), 0xfe.toByte(), 0x0a)
        Files.write(settings, broken)
        val unreadable = assertError(client.putJson(url, body()), HttpStatusCode.Conflict, "settings_file_unreadable")
        val unreadableSentence = "Proofset's settings file is not plain text it can change safely, so nothing was written. Fix or remove the file, then try again."
        assertEquals(unreadableSentence, unreadable.str("message"))
        assertContentEquals(broken, fileBytes())
    }

    @Test
    fun `a studio with no key store, and one whose settings file lies in a folder it stores, say why and refuse to change the webhook`() = testApplication {
        val noStore = StudioApp(
            StudioConfig(dir.resolve("plain-workspace"), DEFAULT_PORT, null, examplesFolder),
            emptyMap(),
            catalog = testCatalog,
            tokensFor = ::stubTokens,
            generatorFactory = { _, _ -> error("a delivery test builds no client") },
            layoutWriterFactory = { _, _, _ -> error("a delivery test builds no client") }
        )
        application { studioModule(noStore) }

        val fixedSentence = "This studio was started without a settings file, so its keys cannot be changed here."
        val shown = client.get(url).ok()
        assertShape(shown, "configured", "editable", "lockedReason")
        assertFalse(shown.getValue("editable").jsonPrimitive.boolean)
        assertEquals(fixedSentence, shown.str("lockedReason"))
        assertEquals(fixedSentence, assertError(client.putJson(url, body()), HttpStatusCode.Conflict, "keys_fixed").str("message"))
        assertError(client.delete(url), HttpStatusCode.Conflict, "keys_fixed")
        assertNull(noStore.webhookSettings.current())
    }

    @Test
    fun `a settings file inside the workspace is locked, and says so`() = testApplication {
        val inside = dir.resolve("workspace").resolve(".env")
        val studio: KeyedStudio = keyedStudio(dir, settingsFile = settingsFileWith(inside, "A=1\n"))
        application { studioModule(studio.app) }
        val before = Files.readAllBytes(inside)

        val shown = client.get(url).ok()
        assertFalse(shown.getValue("editable").jsonPrimitive.boolean)
        assertTrue(shown.str("lockedReason").startsWith("Keys cannot be saved here"))
        assertError(client.putJson(url, body()), HttpStatusCode.Conflict, "settings_file_unsafe")
        assertError(client.delete(url), HttpStatusCode.Conflict, "settings_file_unsafe")
        assertContentEquals(before, Files.readAllBytes(inside))
    }

    private val summary = """{"event":"export.finished","campaignId":"proofset-test","exportId":"exp_000000000000","format":"jpeg","sent":0,"held":0,"skipped":[]}"""

    private val replyMark = "ZQ81replytextmark"

    @Test
    fun `Send a test posts the summary of a test campaign once and tells the answer in the page's words, with no Retry in any of them`() = testApplication {
        val studio = keyedStudio(dir, webhookCall = WebhookCall(wait = {}))
        application { studioModule(studio.app) }
        val refused = "The webhook refused the key (HTTP %d). Replace the key, then send the test again."
        val rows = listOf(
            Triple(HttpReply(200, """{"ok":true,"note":"$replyMark"}"""), "delivered", "The webhook answered with a receipt: the address and the key work."),
            Triple(HttpReply(200, "Accepted"), "notConfirmed", "The webhook answered only \"Accepted\": its scenario is off, or did not answer within 180 seconds. Switch the scenario on, then send the test again."),
            Triple(HttpReply(401, replyMark), "refused", refused.format(401)),
            Triple(HttpReply(403, replyMark), "refused", refused.format(403)),
            Triple(HttpReply(503, replyMark), "failed", "The test was not delivered: the webhook answered HTTP 503."),
            Triple(HttpReply(404, replyMark), "failed", "The test was not delivered: the webhook answered HTTP 404."),
            Triple(HttpReply(422, replyMark), "failed", "The test was not delivered: the webhook answered HTTP 422."),
            Triple(HttpReply(200, """{"note":"$replyMark"}"""), "notConfirmed", "The webhook answered HTTP 200 without a receipt. Check that the scenario's Webhook response returns {\"ok\": true}, then send the test again.")
        )

        for ((reply, outcome, sentence) in rows) {
            val stub = stubs.replying(reply)
            client.putJson(url, body(stub.baseUrl + STUB_PATH, TEST_HOOK_KEY)).ok()

            val answer = client.post("$url/test")
            val text = answer.bodyAsText()

            assertEquals(HttpStatusCode.OK, answer.status, text)
            assertEquals("no-store", answer.headers[HttpHeaders.CacheControl])
            assertEquals(setOf("outcome", "sentence"), text.obj().keys, "exactly the two fields")
            assertEquals(outcome, text.obj().str("outcome"))
            assertEquals(sentence, text.obj().str("sentence"))
            assertFalse("Retry" in sentence)
            assertFalse(replyMark in text)
            assertEquals(1, stub.received.size, "one post and no second try")
            assertEquals(summary, stub.received.single().body)
            assertEquals(listOf(TEST_HOOK_KEY), stub.received.single().header("x-make-apikey"), "control: the stub did get the key, and the answer has none")
            assertLeaks(text, "the answer of the test")
        }

        assertLeaks(logs.text, "the log")
        assertFalse(replyMark in logs.text)
        assertFalse("127.0.0.1" in logs.text, "the log names no host")
        assertTrue(logs.messages.contains("Delivery test: HTTP 200, delivered (try 1 of 1)"), logs.messages.toString())
    }

    @Test
    fun `Send a test without a webhook is 409 delivery_off and posts nothing, after a removal too, and only from the studio's own page`() = testApplication {
        val studio = keyedStudio(dir, webhookCall = WebhookCall(wait = {}))
        application { studioModule(studio.app) }
        val stub = stubs.replying(HttpReply(200, """{"ok":true}"""))

        assertError(client.post("$url/test"), HttpStatusCode.Conflict, "delivery_off")

        client.putJson(url, body(stub.baseUrl + STUB_PATH, TEST_HOOK_KEY)).ok()
        assertEquals("delivered", client.post("$url/test").ok().str("outcome"), "control: with a webhook it posts")
        assertEquals(1, stub.received.size)

        assertError(bare.post("$url/test"), HttpStatusCode.Forbidden, "forbidden")
        val foreign = assertError(client.post("$url/test") { header(HttpHeaders.Origin, "http://evil.example") }, HttpStatusCode.Forbidden, "forbidden")
        assertEquals("The delivery webhook can be changed only from the studio's own pages.", foreign.str("message"))
        assertEquals(1, stub.received.size)

        client.delete(url).ok()
        assertError(client.post("$url/test"), HttpStatusCode.Conflict, "delivery_off")
        assertEquals(1, stub.received.size)
    }

    @Test
    fun `Send a test that gets no answer in its limit is not confirmed and says so in the page's words`() = testApplication {
        HoldingServer().use { holding ->
            val studio = keyedStudio(dir, webhookCall = WebhookCall(testTimeout = 1.seconds, wait = {}))
            application { studioModule(studio.app) }
            client.putJson(url, body(holding.baseUrl + STUB_PATH, TEST_HOOK_KEY)).ok()

            val answer = client.post("$url/test").ok()

            assertEquals("notConfirmed", answer.str("outcome"))
            assertEquals("No answer within 1 seconds, so the test may have reached the webhook. Look at the scenario's history, then send the test again.", answer.str("sentence"))
            assertEquals(1, holding.requests)
        }
    }

    @Test
    fun `the webhook's own pages sentence is the 403 of the settings routes, and the key routes keep theirs`() = testApplication {
        val studio = keyedStudio(dir)
        application { studioModule(studio.app) }

        val webhook = assertError(client.putWith(HttpHeaders.Origin to "http://evil.example"), HttpStatusCode.Forbidden, "forbidden")
        val keys = assertError(
            client.put("/api/settings/keys/gemini") {
                contentType(ContentType.Application.Json)
                setBody("""{"key":"test-key-one-test-key-one"}""")
                header(HttpHeaders.Origin, "http://evil.example")
            },
            HttpStatusCode.Forbidden,
            "forbidden"
        )

        assertEquals("The delivery webhook can be changed only from the studio's own pages.", webhook.str("message"))
        assertEquals("Keys can be changed only from the studio's own pages.", keys.str("message"))
    }

    @Test
    fun `two saves at once are each told the host of their own save`() = testApplication {
        val first = AtomicBoolean(true)
        val studio = keyedStudio(dir, move = { from, to ->
            if (first.getAndSet(false))
                Thread.sleep(500)

            replaceFile(from, to)
        })
        application { studioModule(studio.app) }

        coroutineScope {
            val one = async { client.putJson(url, body(TEST_ADDRESS, TEST_HOOK_KEY)).ok() }
            delay(150)
            val two = async { client.putJson(url, body(TEST_ADDRESS_TWO, TEST_HOOK_KEY_TWO)).ok() }

            assertEquals("hook.example.test", one.await().str("host"))
            assertEquals("relay.example.test:8443", two.await().str("host"))
        }
    }

    @Test
    fun `an address or a key with an escaped line break is 400 and writes nothing, and the same pair without it is saved`() = testApplication {
        val studio = keyedStudio(dir, settingsFile = settingsFileWith(settings, "A=1\n"))
        application { studioModule(studio.app) }
        val before = fileBytes()
        val breaks = listOf(
            """{"address":"$TEST_ADDRESS","key":"Vq7mT3xK9p\nLz2wRb8NcY5dHs"}""",
            """{"address":"$TEST_ADDRESS","key":"Vq7mT3xK9p\r\nLz2wRb8NcY5dHs"}""",
            """{"address":"https://hook.example.test/hooks/q7Vd3mXk9TzR\n2wLp5NbY8sHc","key":"$TEST_HOOK_KEY"}""",
            """{"address":"https://hook.example.test/hooks/q7Vd3mXk9TzR\u00002wLp5NbY8sHc","key":"$TEST_HOOK_KEY"}"""
        )

        for (sent in breaks)
            assertError(client.putJson(url, sent), HttpStatusCode.BadRequest, "bad_request")

        assertContentEquals(before, fileBytes())
        assertNull(studio.app.webhookSettings.current())
        assertEquals(HttpStatusCode.OK, client.putJson(url, body()).status, "control: without the break it is saved")
    }

    @Test
    fun `a refused pair leaves no line in the log that holds either value, a piece of one, or a host`() = testApplication {
        val studio = keyedStudio(dir, settingsFile = settingsFileWith(settings, "A=1\n"))
        application { studioModule(studio.app) }

        for ((address, key) in listOf("https://hook.example.test/short" to TEST_HOOK_KEY, TEST_ADDRESS to "short12"))
            assertError(client.putJson(url, body(address, key)), HttpStatusCode.BadRequest, "bad_request")

        assertLeaks(logs.text, "the log")
        assertFalse("example.test" in logs.text, "no host in the log")
        assertNoPiece(logs.text, "the log", "short12")
    }
}
