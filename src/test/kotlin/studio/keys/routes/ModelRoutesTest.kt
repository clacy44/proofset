package io.github.clacy44.creative.studio.keys.routes

import io.github.clacy44.creative.pipeline.generate.KeyReply
import io.github.clacy44.creative.pipeline.generate.ListedModel
import io.github.clacy44.creative.pipeline.generate.ModelListing
import io.github.clacy44.creative.pipeline.generate.gemini.DEFAULT_GEMINI_IMAGE_MODEL
import io.github.clacy44.creative.pipeline.generate.gemini.DEFAULT_GEMINI_LAYOUT_MODEL
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.keys.CapturedLogs
import io.github.clacy44.creative.studio.keys.FakeWriter
import io.github.clacy44.creative.studio.keys.KEY_ONE
import io.github.clacy44.creative.studio.keys.KEY_TWO
import io.github.clacy44.creative.studio.keys.ProviderKey
import io.github.clacy44.creative.studio.keys.assertNoPiece
import io.github.clacy44.creative.studio.keys.keyedStudio
import io.github.clacy44.creative.studio.keys.modelSettingsView
import io.github.clacy44.creative.studio.keys.settingsFileWith
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir

class ModelRoutesTest {
    @TempDir
    lateinit var dir: Path

    private val logs = CapturedLogs()

    @AfterTest
    fun detachLogs() = logs.detach()

    private val settings: Path get() = dir.resolve("settings").resolve(".env")

    private fun bytes(): ByteArray = Files.readAllBytes(settings)

    private fun changes(vararg pairs: Pair<String, String?>) = "{\"changes\":{" + pairs.joinToString(",") { (name, value) -> "\"$name\":" + (value?.let { "\"$it\"" } ?: "null") } + "}}"

    private fun JsonObject.settingOf(name: String): JsonObject = getValue("settings").jsonArray.map { it.jsonObject }.first { it.str("setting") == name }

    private suspend fun HttpResponse.ok(): JsonObject {
        val text = bodyAsText()
        assertEquals(HttpStatusCode.OK, status, text)
        return text.obj()
    }

    @Test
    fun `the state holds eight settings in a fixed order, forbids keeping the answer and holds no part of a key`() = testApplication {
        val studio = keyedStudio(dir, settingsFile = settingsFileWith(settings, "GEMINI_API_KEY=$KEY_ONE\n"))
        application { studioModule(studio.app) }

        val answer = client.get("/api/settings/models")
        val text = answer.bodyAsText()

        assertEquals(HttpStatusCode.OK, answer.status, text)
        assertEquals("no-store", answer.headers[HttpHeaders.CacheControl])
        assertNoPiece(text, "the models state", KEY_ONE)

        val view = text.obj()

        assertEquals(
            listOf(
                "LAYOUT_PROVIDER",
                "GEMINI_LAYOUT_LOOK",
                "GEMINI_LAYOUT_MODEL",
                "GEMINI_LAYOUT_THINKING",
                "GEMINI_IMAGE_MODEL",
                "OPENAI_LAYOUT_MODEL",
                "OPENAI_LAYOUT_THINKING",
                "OPENAI_IMAGE_MODEL"
            ),
            view.getValue("settings").jsonArray.map { it.jsonObject.str("setting") }
        )
        assertFalse(view.containsKey("lockedReason"))
        assertEquals("none", view.settingOf("GEMINI_LAYOUT_MODEL").str("source"))
        assertEquals(DEFAULT_GEMINI_LAYOUT_MODEL, view.settingOf("GEMINI_LAYOUT_MODEL").str("effective"))
    }

    @Test
    fun `a save answers the new state, keeps every other line, and the next writer is built with the new model and thinking while an earlier one keeps its own`() = testApplication {
        val built = CopyOnWriteArrayList<Pair<String, String>>()
        val original = "# my settings\r\nGEMINI_API_KEY=$KEY_ONE\r\nOTHER=1\r\n"
        val studio = keyedStudio(
            dir,
            settingsFile = settingsFileWith(settings, original),
            writer = { _, model, thinking ->
                built += model to thinking
                FakeWriter(model)
            }
        )
        application { studioModule(studio.app) }
        val earlier = studio.app.providerService.layoutWriterFor()

        val saved = client.putJson(
            "/api/settings/models",
            changes("GEMINI_LAYOUT_MODEL" to "gemini-test-2", "GEMINI_LAYOUT_THINKING" to "high")
        )
        assertEquals("no-store", saved.headers[HttpHeaders.CacheControl])
        val view = saved.ok()

        assertEquals("gemini-test-2", view.settingOf("GEMINI_LAYOUT_MODEL").str("value"))
        assertEquals("gemini-test-2", view.settingOf("GEMINI_LAYOUT_MODEL").str("effective"))
        assertEquals("high", view.settingOf("GEMINI_LAYOUT_THINKING").str("value"))
        assertEquals("file", view.settingOf("GEMINI_LAYOUT_THINKING").str("source"))
        val settingsText = withContext(Dispatchers.IO) { Files.readString(settings) }
        assertEquals(original + "GEMINI_LAYOUT_MODEL=gemini-test-2\r\nGEMINI_LAYOUT_THINKING=high\r\n", settingsText)

        val later = studio.app.providerService.layoutWriterFor()

        assertEquals(listOf(DEFAULT_GEMINI_LAYOUT_MODEL to "medium", "gemini-test-2" to "high"), built.toList())
        assertEquals(DEFAULT_GEMINI_LAYOUT_MODEL, earlier.model)
        assertEquals("gemini-test-2", later.model)
        assertNoPiece(logs.text, "the log", KEY_ONE)
        assertTrue(logs.messages.contains("Model settings were saved in the settings file: GEMINI_LAYOUT_MODEL, GEMINI_LAYOUT_THINKING."))
        assertFalse(logs.text.contains("gemini-test-2"), "no model name is logged")
    }

    @Test
    fun `a saved picture model is the model the providers list names, and a null removes the line and goes back to the default`() = testApplication {
        val studio = keyedStudio(dir, settingsFile = settingsFileWith(settings, "GEMINI_API_KEY=$KEY_ONE\n"))
        application { studioModule(studio.app) }

        client.putJson("/api/settings/models", changes("GEMINI_IMAGE_MODEL" to "gemini-pic-9")).ok()
        assertTrue(client.get("/api/providers").bodyAsText().contains("\"id\":\"gemini\",\"available\":true,\"usesReference\":true,\"model\":\"gemini-pic-9\""))
        val written = withContext(Dispatchers.IO) { Files.readString(settings) }
        assertTrue(written.contains("GEMINI_IMAGE_MODEL=gemini-pic-9\n"))

        val reset = client.putJson("/api/settings/models", changes("GEMINI_IMAGE_MODEL" to null)).ok().settingOf("GEMINI_IMAGE_MODEL")

        assertEquals("none", reset.str("source"))
        assertEquals(DEFAULT_GEMINI_IMAGE_MODEL, reset.str("effective"))
        assertEquals("GEMINI_API_KEY=$KEY_ONE\n", withContext(Dispatchers.IO) { Files.readString(settings) })
        assertTrue(client.get("/api/providers").bodyAsText().contains("\"model\":\"$DEFAULT_GEMINI_IMAGE_MODEL\""))
        assertEquals("none", client.get("/api/settings/models").ok().settingOf("GEMINI_IMAGE_MODEL").str("source"))
    }

    @Test
    fun `every refusal of a change has its sentence, names the setting where one is at fault, quotes nothing and writes nothing`() = testApplication {
        val studio = keyedStudio(dir, settingsFile = settingsFileWith(settings, "GEMINI_API_KEY=$KEY_ONE\nA=1\n"))
        application { studioModule(studio.app) }
        val before = bytes()
        val modelSentence = "A model name is lower-case letters, digits, dots and hyphens, starts with a letter or a digit, and has at most 64 characters."
        val refusals = listOf(
            Triple(changes("GEMINI_LAYOUT_MODEL" to "Not A Name"), modelSentence, "GEMINI_LAYOUT_MODEL"),
            Triple(changes("OPENAI_IMAGE_MODEL" to "x".repeat(65)), modelSentence, "OPENAI_IMAGE_MODEL"),
            Triple(changes("GEMINI_IMAGE_MODEL" to KEY_ONE), "That looks like a key, not a model name. Keys go in Provider keys.", "GEMINI_IMAGE_MODEL"),
            Triple(changes("OPENAI_LAYOUT_MODEL" to KEY_ONE.take(12)), "That looks like a key, not a model name. Keys go in Provider keys.", "OPENAI_LAYOUT_MODEL"),
            Triple(changes("GEMINI_LAYOUT_THINKING" to "extreme"), "The thinking effort must be low, medium, high or xhigh.", "GEMINI_LAYOUT_THINKING"),
            Triple(changes("OPENAI_LAYOUT_THINKING" to " high"), "The thinking effort must be low, medium, high or xhigh.", "OPENAI_LAYOUT_THINKING"),
            Triple(changes("LAYOUT_PROVIDER" to "placeholder"), "Designs are written by gemini or openai.", "LAYOUT_PROVIDER"),
            Triple(changes("GEMINI_LAYOUT_LOOK" to "maybe"), "The look must be on, record or off.", "GEMINI_LAYOUT_LOOK"),
            Triple(
                changes("GEMINI_LAYOUT_MODEL" to "gemini-test-2", "GEMINI_LAYOUT_THINKING" to "extreme"),
                "The thinking effort must be low, medium, high or xhigh.",
                "GEMINI_LAYOUT_THINKING"
            ),
            Triple(changes("GEMINI_LAYOUT_PICTURE" to "off"), "Only the model settings can be changed here.", null),
            Triple(changes("GEMINI_API_KEY" to KEY_TWO), "Only the model settings can be changed here.", null),
            Triple(changes(KEY_TWO to "on"), "Only the model settings can be changed here.", null),
            Triple("""{"changes":{}}""", "Send at least one change.", null)
        )

        for ((sent, sentence, setting) in refusals) {
            val answer = client.putJson("/api/settings/models", sent)
            val text = answer.bodyAsText()
            val error = text.obj()["error"]!!.jsonObject

            assertEquals(HttpStatusCode.BadRequest, answer.status, text)
            assertEquals(sentence, error.str("message"), sent.take(60))
            assertEquals(setting, error["details"]?.jsonObject?.str("setting"), sent.take(60))
            assertNoPiece(text, "the refusal", KEY_ONE, KEY_TWO)
        }

        assertContentEquals(before, bytes())
        assertNull(studio.store.current()["GEMINI_LAYOUT_MODEL"])
        assertNoPiece(logs.text, "the log", KEY_ONE, KEY_TWO)
    }

    @Test
    fun `a body that is not the expected JSON is refused with a fixed sentence that quotes nothing of what was sent`() = testApplication {
        val studio = keyedStudio(dir, settingsFile = settingsFileWith(settings, "A=1\n"))
        application { studioModule(studio.app) }
        val before = bytes()
        val bodies = listOf(
            """{"changes": {"GEMINI_LAYOUT_MODEL": "$KEY_ONE""",
            """{"changes": {"GEMINI_LAYOUT_MODEL": 12345}}""",
            """{"changes": ["$KEY_ONE"]}""",
            """{"changes": {"GEMINI_LAYOUT_MODEL": "gemini-test-2"}, "extra": "$KEY_TWO"}""",
            """{"Changes": {"GEMINI_LAYOUT_MODEL": "gemini-test-2"}}""",
            KEY_ONE,
            "",
            "null"
        )

        for (sent in bodies) {
            val answer = client.putJson("/api/settings/models", sent)
            val text = answer.bodyAsText()

            assertEquals(HttpStatusCode.BadRequest, answer.status, text)
            assertEquals("The request body must be {\"changes\": {\"NAME\": \"value\" or null}}.", text.obj()["error"]!!.jsonObject.str("message"))
            assertNoPiece(text, "the refusal", KEY_ONE, KEY_TWO)
        }

        assertContentEquals(before, bytes())
    }

    @Test
    fun `a save is refused unless it is JSON, from the studio's own page, with no query string and no other origin`() = testApplication {
        val studio = keyedStudio(dir, settingsFile = settingsFileWith(settings, "A=1\n"))
        application { studioModule(studio.app) }
        val before = bytes()
        val url = "/api/settings/models"
        val body = changes("GEMINI_LAYOUT_MODEL" to "gemini-test-2")

        assertError(client.put(url) { contentType(ContentType.Text.Plain); setBody(body) }, HttpStatusCode.UnsupportedMediaType, "unsupported_media")
            .also { assertEquals("The model settings must be sent as JSON.", it.str("message")) }
        assertError(client.put(url) { setBody(body) }, HttpStatusCode.UnsupportedMediaType, "unsupported_media")
        assertError(bare.putJson(url, body), HttpStatusCode.Forbidden, "forbidden")

        for (site in listOf("cross-site", "same-site", "none"))
            assertError(
                client.put(url) { contentType(ContentType.Application.Json); setBody(body); header("Sec-Fetch-Site", site) },
                HttpStatusCode.Forbidden,
                "forbidden"
            )

        assertError(
            client.put(url) { contentType(ContentType.Application.Json); setBody(body); header(HttpHeaders.Origin, "http://evil.example") },
            HttpStatusCode.Forbidden,
            "forbidden"
        ).also { assertEquals("Model settings can be changed only from the studio's own pages.", it.str("message")) }
        assertError(client.putJson("$url?x=1", body), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.get("$url?x=1"), HttpStatusCode.BadRequest, "bad_request")
        assertContentEquals(before, bytes())

        val own = client.put(url) {
            contentType(ContentType.Application.Json)
            setBody(body)
            header(HttpHeaders.Origin, "http://localhost")
            header("Sec-Fetch-Site", "same-origin")
        }

        assertEquals(HttpStatusCode.OK, own.status, own.bodyAsText())
        assertEquals("gemini-test-2", studio.store.current()["GEMINI_LAYOUT_MODEL"])
    }

    @Test
    fun `a setting the environment sets answers 409 with its name, and nothing of the save is written`() = testApplication {
        val studio = keyedStudio(
            dir,
            environment = mapOf("GEMINI_LAYOUT_THINKING" to "low"),
            settingsFile = settingsFileWith(settings, "A=1\n")
        )
        application { studioModule(studio.app) }
        val before = bytes()

        val shown = client.get("/api/settings/models").ok().settingOf("GEMINI_LAYOUT_THINKING")

        assertEquals("environment", shown.str("source"))
        assertFalse(shown["editable"]!!.jsonPrimitive.boolean)

        val refused = assertError(
            client.putJson("/api/settings/models", changes("GEMINI_LAYOUT_MODEL" to "gemini-test-2", "GEMINI_LAYOUT_THINKING" to "high")),
            HttpStatusCode.Conflict,
            "setting_from_environment"
        )

        assertEquals(
            "GEMINI_LAYOUT_THINKING comes from the environment variable of that name, which Proofset reads before its settings file, so a value saved here would not be used. Change or clear the variable and restart Proofset.",
            refused.str("message")
        )
        assertEquals("GEMINI_LAYOUT_THINKING", refused["details"]!!.jsonObject.str("setting"))
        assertContentEquals(before, bytes())
        assertNull(studio.store.current()["GEMINI_LAYOUT_MODEL"])
    }

    @Test
    fun `a settings file inside the workspace locks every setting - the state says why and a save is 409 and writes nothing`() = testApplication {
        val locked = dir.resolve("workspace").resolve(".env")
        val studio = keyedStudio(dir, settingsFile = locked)
        application { studioModule(studio.app) }
        val sentence = "Keys cannot be saved here: the settings file is inside a folder the studio stores, serves or starts from. Start the studio from another folder."

        val view = client.get("/api/settings/models").ok()

        assertEquals(sentence, view.str("lockedReason"))
        assertTrue(view.getValue("settings").jsonArray.none { it.jsonObject["editable"]!!.jsonPrimitive.boolean })
        assertEquals(
            sentence,
            assertError(client.putJson("/api/settings/models", changes("GEMINI_LAYOUT_MODEL" to "gemini-test-2")), HttpStatusCode.Conflict, "settings_file_unsafe")
                .str("message")
        )
        assertFalse(Files.exists(locked), "no file was made")
        assertNull(studio.store.current()["GEMINI_LAYOUT_MODEL"])
    }

    @Test
    fun `a request that no model route answers is a 404 that repeats nothing of its address, and forbids keeping it`() = testApplication {
        val studio = keyedStudio(dir)
        application { studioModule(studio.app) }

        for (answer in listOf(client.get("/api/settings/models/$KEY_ONE"), client.patch("/api/settings/models/x"), client.putJson("/api/settings/models/x", "{}"))) {
            val text = answer.bodyAsText()

            assertEquals(HttpStatusCode.NotFound, answer.status, text)
            assertEquals("There is no such model settings route.", text.obj()["error"]!!.jsonObject.str("message"))
            assertNoPiece(text, "the answer", KEY_ONE)
            assertEquals("no-store", answer.headers[HttpHeaders.CacheControl])
        }

        assertFalse(Files.exists(settings), "no settings file was made")
    }

    private fun listerOf(vararg names: String): suspend (ProviderKey, String) -> ModelListing =
        { _, _ -> ModelListing(KeyReply(200, listed = true), names.map { ListedModel(it, listOf("generateContent")) }) }

    @Test
    fun `a request for a list asks the provider once with the saved key, answers sorted names with nothing added, and keeps the list for the next request`() = testApplication {
        val studio = keyedStudio(
            dir,
            settingsFile = settingsFileWith(settings, "GEMINI_API_KEY=$KEY_ONE\nGEMINI_LAYOUT_MODEL=gemini-test-2\n"),
            lister = listerOf("model-test-b", "Bad Name", "model-test-a", KEY_ONE, "model-test-a")
        )
        application { studioModule(studio.app) }
        val url = "/api/settings/models/choices"

        val answer = client.postJson(url, """{"setting":"GEMINI_LAYOUT_MODEL"}""")
        val view = answer.ok()

        assertEquals("no-store", answer.headers[HttpHeaders.CacheControl])
        assertEquals("listed", view.str("outcome"))
        assertEquals("GEMINI_LAYOUT_MODEL", view.str("setting"))
        assertEquals("gemini", view.str("provider"))
        assertEquals(listOf("model-test-a", "model-test-b"), view.getValue("models").jsonArray.map { it.jsonPrimitive.content })
        assertFalse(view.containsKey("sentence"))
        assertEquals(listOf(ProviderKey.GEMINI to KEY_ONE), studio.listed.toList())

        val logged = { logs.messages.count { it == "Listed the Gemini models: listed (5 listed)." } }
        val afterFirst = logged()

        assertTrue(afterFirst > 0, logs.messages.toString())
        assertEquals("listed", client.postJson(url, """{"setting":"GEMINI_LAYOUT_MODEL"}""").ok().str("outcome"))
        assertEquals("listed", client.postJson(url, """{"setting":"GEMINI_IMAGE_MODEL"}""").ok().str("outcome"))
        assertEquals(1, studio.listed.size, "the list kept serves both Gemini model settings")
        assertEquals(afterFirst, logged(), "a list that was kept is not logged: the provider was not asked")

        assertEquals("listed", client.postJson(url, """{"setting":"GEMINI_LAYOUT_MODEL","refresh":true}""").ok().str("outcome"))
        assertEquals(2, studio.listed.size, "a refresh asks again")
        assertEquals(2 * afterFirst, logged(), "the provider was asked, and logged, again")
        assertFalse(logs.text.contains("model-test"), "no model name is logged")
        assertNoPiece(logs.text, "the log", KEY_ONE)
        assertNoPiece(answer.bodyAsText(), "the answer", KEY_ONE)
    }

    @Test
    fun `a new key is never answered from the list of the old one`() = testApplication {
        val keyed = settingsFileWith(settings, "GEMINI_API_KEY=$KEY_ONE\n")
        val studio = keyedStudio(dir, settingsFile = keyed, lister = listerOf("model-test-a"))
        application { studioModule(studio.app) }
        val url = "/api/settings/models/choices"
        val body = """{"setting":"GEMINI_LAYOUT_MODEL"}"""

        client.postJson(url, body).ok()
        client.putJson("/api/settings/keys/gemini", """{"key":"$KEY_TWO"}""").ok()
        client.postJson(url, body).ok()

        assertEquals(listOf(ProviderKey.GEMINI to KEY_ONE, ProviderKey.GEMINI to KEY_TWO), studio.listed.toList())
    }

    @Test
    fun `every refusal of a request for a list has its status, code and sentence, and asks no provider`() = testApplication {
        val keyed = settingsFileWith(settings, "GEMINI_API_KEY=$KEY_ONE\n")
        val studio = keyedStudio(dir, settingsFile = keyed, lister = listerOf("model-test-a"))
        application { studioModule(studio.app) }
        val url = "/api/settings/models/choices"
        val bodySentence = "The request body must be {\"setting\": \"NAME\"}, with \"refresh\": true to ask again."

        for (body in listOf("""{"name":"$KEY_ONE"}""", "not json", """{"setting":"GEMINI_LAYOUT_MODEL","refresh":"yes"}""", "[]", "")) {
            val refused = assertError(client.postJson(url, body), HttpStatusCode.BadRequest, "bad_request")

            assertEquals(bodySentence, refused.str("message"), body)
        }

        for (setting in listOf("LAYOUT_PROVIDER", "GEMINI_API_KEY")) {
            val refused = assertError(client.postJson(url, """{"setting":"$setting"}"""), HttpStatusCode.BadRequest, "bad_request")

            assertEquals("Only a model name has a list.", refused.str("message"))
        }

        val noKey = assertError(client.postJson(url, """{"setting":"OPENAI_LAYOUT_MODEL"}"""), HttpStatusCode.Conflict, "no_key")

        assertEquals("There is no OpenAI key to ask with. Save one in Provider keys.", noKey.str("message"))

        val plain = client.post(url) {
            contentType(ContentType.Text.Plain)
            setBody("{}")
        }
        val unsupported = assertError(plain, HttpStatusCode.UnsupportedMediaType, "unsupported_media")

        assertEquals("The model settings must be sent as JSON.", unsupported.str("message"))

        val foreign = assertError(
            client.post(url) {
                contentType(ContentType.Application.Json)
                setBody("{}")
                header(HttpHeaders.Origin, "http://evil.example")
            },
            HttpStatusCode.Forbidden,
            "forbidden"
        )

        assertEquals("Model settings can be changed only from the studio's own pages.", foreign.str("message"))
        assertError(client.postJson("$url?x=1", """{"setting":"GEMINI_LAYOUT_MODEL"}"""), HttpStatusCode.BadRequest, "bad_request")
        assertEquals(emptyList(), studio.listed.toList())
    }

    @Test
    fun `a setting is listable only with a model name, a lister and a key that can be sent`() = testApplication {
        val text = "GEMINI_API_KEY=$KEY_ONE\nOPENAI_API_KEY=a key with spaces in it\nGEMINI_LAYOUT_MODEL=Not A Name\n"
        val studio = keyedStudio(dir, settingsFile = settingsFileWith(settings, text))
        application { studioModule(studio.app) }

        fun JsonObject.listable() = getValue("settings").jsonArray.map { it.jsonObject }
            .filter { it["listable"]!!.jsonPrimitive.boolean }.map { it.str("setting") }

        assertEquals(listOf("GEMINI_LAYOUT_MODEL", "GEMINI_IMAGE_MODEL"), client.get("/api/settings/models").ok().listable())
        assertEquals(emptyList(), modelSettingsView(keyedStudio(dir.resolve("none")).app, null).settings.filter { it.listable })

        val plainFile = settingsFileWith(dir.resolve("plain").resolve(".env"), "GEMINI_API_KEY=$KEY_ONE\n")
        val noLister = keyedStudio(dir.resolve("plain"), settingsFile = plainFile, lister = null)

        assertEquals(emptyList(), modelSettingsView(noLister.app, null).settings.filter { it.listable })
    }

    @Test
    fun `a studio that cannot list answers 409 provider_unavailable and asks no provider`() = testApplication {
        val studio = keyedStudio(dir, settingsFile = settingsFileWith(settings, "GEMINI_API_KEY=$KEY_ONE\n"), lister = null)
        application { studioModule(studio.app) }

        val answer = client.postJson("/api/settings/models/choices", """{"setting":"GEMINI_LAYOUT_MODEL"}""")
        val refused = assertError(answer, HttpStatusCode.Conflict, "provider_unavailable")

        assertEquals("This studio was not set up to list models.", refused.str("message"))
        assertEquals(emptyList(), studio.listed.toList())
    }
}
