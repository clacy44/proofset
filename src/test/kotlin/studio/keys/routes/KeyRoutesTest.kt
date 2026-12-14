package io.github.clacy44.creative.studio.keys.routes

import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.storage.impl.MemoryObjectStore
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.StudioTestApplication
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.examplesFolder
import io.github.clacy44.creative.studio.keys.CapturedLogs
import io.github.clacy44.creative.studio.keys.KEY_ONE
import io.github.clacy44.creative.studio.keys.KEY_TWO
import io.github.clacy44.creative.studio.keys.KeyFile
import io.github.clacy44.creative.studio.keys.KeyRecorder
import io.github.clacy44.creative.studio.keys.KeyStore
import io.github.clacy44.creative.studio.keys.KeyedStudio
import io.github.clacy44.creative.studio.keys.ProviderKey
import io.github.clacy44.creative.studio.keys.assertNoPiece
import io.github.clacy44.creative.studio.keys.keyedStudio
import io.github.clacy44.creative.studio.keys.probeOf
import io.github.clacy44.creative.studio.keys.settingsFileWith
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.stubTokens
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.testCatalog
import io.github.clacy44.creative.studio.workspace.openWorkspace
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.options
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
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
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

class KeyRoutesTest {
    @TempDir
    lateinit var dir: Path

    private val logs = CapturedLogs()

    @AfterTest
    fun detachLogs() = logs.detach()

    private val settings: Path get() = dir.resolve("settings").resolve(".env")

    private fun bytes(): ByteArray = Files.readAllBytes(settings)

    private fun body(key: String) = """{"key":"$key"}"""

    private fun JsonObject.keyOf(provider: String): JsonObject = getValue("keys")
        .jsonArray
        .map { it.jsonObject }
        .first { it.str("provider") == provider }

    private suspend fun HttpResponse.ok(): JsonObject {
        val text = bodyAsText()
        assertEquals(HttpStatusCode.OK, status, text)
        return text.obj()
    }

    /** Every check made on a request that must change nothing: the answer, the file and the keys the studio holds. */
    private fun assertUnchanged(studio: KeyedStudio, before: ByteArray?) {
        if (before == null)
            assertFalse(Files.exists(settings), "no settings file was made")
        else
            assertContentEquals(before, bytes())

        assertEquals(emptyList<String>(), studio.store.held().filter { it !in studio.store.start.values })
    }

    @Test
    fun `the state of the keys holds no part of any key, names where each comes from, and every answer forbids keeping it`() = testApplication {
        val studio = keyedStudio(
            dir,
            environment = mapOf("OPENAI_API_KEY" to KEY_TWO),
            settingsFile = settingsFileWith(settings, "GEMINI_API_KEY=$KEY_ONE\n")
        )
        application { studioModule(studio.app) }
        val answer = client.get("/api/settings/keys")
        assertEquals("no-store", answer.headers[HttpHeaders.CacheControl])
        val text = answer.bodyAsText()
        assertNoPiece(text, "the state of the keys", KEY_ONE, KEY_TWO)
        val view = text.obj()
        val gemini = view.keyOf("gemini")
        assertEquals("file", gemini.str("source"))
        assertTrue(gemini["editable"]!!.jsonPrimitive.boolean && gemini["configured"]!!.jsonPrimitive.boolean && gemini["usable"]!!.jsonPrimitive.boolean)
        assertEquals("GEMINI_API_KEY", gemini.str("setting"))
        assertEquals("Gemini", gemini.str("name"))
        val openai = view.keyOf("openai")
        assertEquals("environment", openai.str("source"))
        assertFalse(openai["editable"]!!.jsonPrimitive.boolean)
        assertEquals(listOf("gemini", "openai", "photoroom"), view.getValue("keys").jsonArray.map { it.jsonObject.str("provider") })
        val photoroom = view.keyOf("photoroom")
        assertEquals("PHOTOROOM_API_KEY", photoroom.str("setting"))
        assertEquals("Photoroom", photoroom.str("name"))
        assertFalse(photoroom["configured"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun `a saved key makes the provider available and the next build gets it, a second one replaces it, and a removal takes it away, with no restart`() = testApplication {
        val studio = keyedStudio(dir)
        val app = studio.app
        application { studioModule(app) }
        assertFalse(app.providerService.hasRealProvider())
        val saved = client.putJson("/api/settings/keys/gemini", body(KEY_ONE))
        assertEquals("no-store", saved.headers[HttpHeaders.CacheControl])
        val view = saved.ok()
        assertEquals("file", view.str("source"))
        assertEquals(1, view["version"]!!.jsonPrimitive.content.toInt())
        assertNoPiece(view.toString(), "the answer", KEY_ONE)
        assertTrue(app.providerService.hasRealProvider())
        assertTrue(client.get("/api/providers").bodyAsText().contains("\"id\":\"gemini\",\"available\":true"))
        app.providerService.generatorFor(null)
        assertEquals(listOf(KEY_ONE), studio.recorder.generators.filterNotNull())
        app.providerService.layoutWriterFor()
        assertEquals(listOf(KEY_ONE), studio.recorder.writers)
        app.providerService.translatorFor()
        assertEquals(listOf(KEY_ONE), studio.recorder.translators)
        assertEquals("GEMINI_API_KEY=$KEY_ONE\n", withContext(Dispatchers.IO) { Files.readString(settings) })
        client.putJson("/api/settings/keys/gemini", body(KEY_TWO)).ok()
        app.providerService.generatorFor(null)
        assertEquals(listOf(KEY_ONE, KEY_TWO), studio.recorder.generators.filterNotNull())
        client.delete("/api/settings/keys/gemini").ok().let { assertFalse(it["configured"]!!.jsonPrimitive.boolean) }
        assertFalse(app.providerService.hasRealProvider())
        assertTrue(client.get("/api/providers").bodyAsText().contains("\"id\":\"gemini\",\"available\":false"))
        assertEquals("", withContext(Dispatchers.IO) { Files.readString(settings) })
        assertEquals(
            setOf(KEY_ONE, KEY_TWO),
            app.providerService.secretValues().toSet(),
            "a replaced and a removed key are both still cleaned from messages"
        )
    }

    @Test
    fun `a key that the environment sets is read-only - the save and the removal answer 409 and leave the file and the keys as they were`() = testApplication {
        val studio = keyedStudio(
            dir,
            environment = mapOf("GEMINI_API_KEY" to KEY_TWO),
            settingsFile = settingsFileWith(settings, "GEMINI_API_KEY=$KEY_ONE\nA=1\n")
        )
        application { studioModule(studio.app) }
        val before = bytes()
        val save = assertError(
            client.putJson("/api/settings/keys/gemini", body("$KEY_ONE-other")),
            HttpStatusCode.Conflict,
            "key_from_environment"
        )
        assertEquals(
            "Gemini's key comes from the environment variable GEMINI_API_KEY, which Proofset reads before its settings file, so a key saved here would not be used. Change or clear the variable and restart Proofset.",
            save.str("message")
        )
        assertError(client.delete("/api/settings/keys/gemini"), HttpStatusCode.Conflict, "key_from_environment")
        assertContentEquals(before, bytes())
        assertEquals(KEY_TWO, studio.store.current()["GEMINI_API_KEY"])
        val shown = client.get("/api/settings/keys").ok().keyOf("gemini")
        assertTrue(shown["fileAlsoHolds"]!!.jsonPrimitive.boolean)
        assertFalse(shown["editable"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun `an unknown provider is a 404 that does not repeat the name, also when the name is a key`() = testApplication {
        val studio = keyedStudio(dir)
        application { studioModule(studio.app) }
        for (segment in listOf("anthropic", KEY_ONE, "GEMINI_API_KEY")) {
            for (answer in listOf(client.putJson("/api/settings/keys/$segment", body(KEY_TWO)), client.delete("/api/settings/keys/$segment"), client.post("/api/settings/keys/$segment/check"))) {
                val text = answer.bodyAsText()
                assertEquals(HttpStatusCode.NotFound, answer.status, text)
                assertEquals(
                    "There is no such provider. Keys can be set for gemini, openai and photoroom.",
                    text.obj()["error"]!!.jsonObject.str("message")
                )
                assertFalse(text.contains(segment) && segment.length > 8, "the name is not repeated")
            }
        }
        assertFalse(Files.exists(settings))
    }

    @Test
    fun `a body that is not the expected JSON is refused with a fixed sentence that quotes nothing of what was sent, and writes nothing`() = testApplication {
        val studio = keyedStudio(dir, settingsFile = settingsFileWith(settings, "A=1\n"))
        application { studioModule(studio.app) }
        val before = bytes()
        val bodies = listOf(
            """{"key": "$KEY_ONE""",
            """{"key": 12345678901234567890123}""",
            """{"key": ["$KEY_ONE"]}""",
            """{"key":"$KEY_ONE","extra":"$KEY_TWO"}""",
            """{"Key":"$KEY_ONE"}""",
            """{"$KEY_ONE": "$KEY_TWO"}""",
            KEY_ONE,
            "",
            "null",
            """["$KEY_ONE"]"""
        )

        for (sent in bodies) {
            val answer = client.putJson("/api/settings/keys/gemini", sent)
            val text = answer.bodyAsText()
            assertEquals(HttpStatusCode.BadRequest, answer.status, text)
            assertEquals(
                "The request body must be {\"key\": \"…\"} with the key as text.",
                text.obj()["error"]!!.jsonObject.str("message")
            )
            assertNoPiece(text, "the refusal", KEY_ONE, KEY_TWO)
        }

        assertUnchanged(studio, before)
        assertNoPiece(logs.text, "the log", KEY_ONE, KEY_TWO)
    }

    @Test
    fun `a value that cannot be a key is refused with the sentence for it, writes nothing, and is in no answer or log`() = testApplication {
        val studio = keyedStudio(dir, settingsFile = settingsFileWith(settings, "A=1\n"))
        application { studioModule(studio.app) }
        val before = bytes()
        val values = mapOf(
            "" to "Paste the key first.",
            "   " to "Paste the key first.",
            "$KEY_ONE and more" to "A key has no spaces, quotes or invisible characters, but this one has one, often from copying it. Paste it again.",
            "$KEY_ONE\\nS3_BUCKET=elsewhere" to "A key has no spaces, quotes or invisible characters, but this one has one, often from copying it. Paste it again.",
            "\\u201c$KEY_ONE\\u201d" to "A key has no spaces, quotes or invisible characters, but this one has one, often from copying it. Paste it again.",
            "\\\"$KEY_ONE\\\"" to "A key has no spaces, quotes or invisible characters, but this one has one, often from copying it. Paste it again.",
            "short-key-19-chars-" to "A key is 20 to 512 characters long, but this one has 19.",
            "k".repeat(513) to "A key is 20 to 512 characters long, but this one has 513."
        )

        for ((value, sentence) in values) {
            val answer = client.putJson("/api/settings/keys/gemini", body(value))
            val text = answer.bodyAsText()
            assertEquals(HttpStatusCode.BadRequest, answer.status, text)
            assertEquals(sentence, text.obj()["error"]!!.jsonObject.str("message"))
            assertNoPiece(text, "the refusal", KEY_ONE)
        }

        assertUnchanged(studio, before)
        assertNoPiece(logs.text, "the log", KEY_ONE, "k".repeat(8))
    }

    @Test
    fun `a save is refused unless it is JSON, from the studio's own page, with no query string and no other origin`() = testApplication {
        val studio = keyedStudio(dir, settingsFile = settingsFileWith(settings, "A=1\n"))
        application { studioModule(studio.app) }
        val before = bytes()
        val url = "/api/settings/keys/gemini"
        val text = client.put(url) { contentType(ContentType.Text.Plain); setBody(body(KEY_ONE)) }
        assertError(text, HttpStatusCode.UnsupportedMediaType, "unsupported_media").also { assertEquals("The key must be sent as JSON.", it.str("message")) }
        assertError(client.put(url) { setBody(body(KEY_ONE)) }, HttpStatusCode.UnsupportedMediaType, "unsupported_media")
        assertError(client.put(url) { contentType(ContentType.Application.FormUrlEncoded); setBody("key=$KEY_ONE") }, HttpStatusCode.UnsupportedMediaType, "unsupported_media")
        assertError(bare.putJson(url, body(KEY_ONE)), HttpStatusCode.Forbidden, "forbidden")

        for (site in listOf("cross-site", "same-site", "none"))
            assertError(client.put(url) { contentType(ContentType.Application.Json); setBody(body(KEY_ONE)); header("Sec-Fetch-Site", site) }, HttpStatusCode.Forbidden, "forbidden")

        assertError(client.put(url) { contentType(ContentType.Application.Json); setBody(body(KEY_ONE)); header(HttpHeaders.Host, "evil.example") }, HttpStatusCode.Forbidden, "forbidden")

        for (origin in listOf("http://evil.example", "https://localhost", "http://localhost:1", "null", "http://127.0.0.1"))
            assertError(client.put(url) { contentType(ContentType.Application.Json); setBody(body(KEY_ONE)); header(HttpHeaders.Origin, origin) }, HttpStatusCode.Forbidden, "forbidden")

        assertError(
            client.delete(url) { header(HttpHeaders.Origin, "http://evil.example") },
            HttpStatusCode.Forbidden,
            "forbidden"
        )
        assertError(
            client.post("$url/check") { header(HttpHeaders.Origin, "http://evil.example") },
            HttpStatusCode.Forbidden,
            "forbidden"
        )
        assertError(client.putJson("$url?key=$KEY_ONE", body(KEY_ONE)), HttpStatusCode.BadRequest, "bad_request")
        assertError(client.get("/api/settings/keys?x=1"), HttpStatusCode.BadRequest, "bad_request")
        assertUnchanged(studio, before)
        assertTrue(studio.probed.isEmpty(), "no check was made")
        val own = client.put(url) { contentType(ContentType.Application.Json); setBody(body(KEY_ONE)); header(HttpHeaders.Origin, "http://localhost"); header("Sec-Fetch-Site", "same-origin") }
        assertEquals(HttpStatusCode.OK, own.status, own.bodyAsText())
        assertEquals(KEY_ONE, studio.store.current()["GEMINI_API_KEY"])
    }

    @Test
    fun `a request that no key route answers is a 404 that repeats nothing of its address, forbids keeping it, and writes nothing`() = testApplication {
        val studio = keyedStudio(dir)
        application { studioModule(studio.app) }
        val answers = listOf(
            client.get("/api/settings/keys/$KEY_ONE"),
            client.patch("/api/settings/keys/gemini"),
            client.putJson("/api/settings/keys/gemini/$KEY_ONE", body(KEY_TWO))
        )

        for (answer in answers) {
            val text = answer.bodyAsText()
            assertEquals(HttpStatusCode.NotFound, answer.status, text)
            assertEquals("There is no such key route.", text.obj()["error"]!!.jsonObject.str("message"))
            assertNoPiece(text, "the answer", KEY_ONE, KEY_TWO)
            assertEquals("no-store", answer.headers[HttpHeaders.CacheControl])
        }

        assertFalse(Files.exists(settings), "no settings file was made")
        assertEquals(emptyList<String>(), studio.store.held())
    }

    @Test
    fun `a preflight is not approved - no answer carries an Access-Control header`() = testApplication {
        val studio = keyedStudio(dir)
        application { studioModule(studio.app) }
        val answers = listOf(
            client.options("/api/settings/keys/gemini") { header(HttpHeaders.Origin, "https://evil.example"); header("Access-Control-Request-Method", "PUT"); header("Access-Control-Request-Headers", "x-studio-request,content-type") },
            client.get("/api/settings/keys") { header(HttpHeaders.Origin, "https://evil.example") },
            client.putJson("/api/settings/keys/gemini", body(KEY_ONE))
        )

        for (answer in answers)
            assertEquals(
                emptyList(),
                answer.headers.names().filter { it.startsWith("Access-Control-", ignoreCase = true) },
                answer.status.toString()
            )
    }

    @Test
    fun `a studio built without a key store reports its keys as fixed, says why, and refuses to change or check them`() = testApplication {
        val app = appWithoutStore(mapOf("GEMINI_API_KEY" to KEY_ONE))
        application { studioModule(app) }
        val shown = client.get("/api/settings/keys").ok()
        assertNoPiece(shown.toString(), "the state", KEY_ONE)
        val gemini = shown.keyOf("gemini")
        assertFalse(gemini["editable"]!!.jsonPrimitive.boolean)
        assertEquals("This studio was started without a settings file, so its keys cannot be changed here.", gemini.str("lockedReason"))
        assertTrue(gemini["configured"]!!.jsonPrimitive.boolean)
        assertEquals(
            "keys_fixed",
            assertError(
                client.putJson("/api/settings/keys/openai", body(KEY_TWO)),
                HttpStatusCode.Conflict,
                "keys_fixed"
            ).str("code")
        )
        assertError(client.delete("/api/settings/keys/gemini"), HttpStatusCode.Conflict, "keys_fixed")
        assertError(client.post("/api/settings/keys/gemini/check"), HttpStatusCode.Conflict, "provider_unavailable").also { assertEquals("This studio was not set up to check keys.", it.str("message")) }
        assertFalse(app.providerService.secretValues().contains(KEY_TWO))
    }

    /**
     * A studio with no key store over the stub catalog, whose provider factories refuse to build a client: no test on
     * it can reach a provider.
     */
    private fun appWithoutStore(settings: Map<String, String>): StudioApp = StudioApp(
        StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, examplesFolder),
        settings,
        catalog = testCatalog,
        tokensFor = ::stubTokens,
        generatorFactory = { _, _ -> error("a key test builds no client") },
        layoutWriterFactory = { _, _, _ -> error("a key test builds no client") }
    )

    /**
     * A studio whose settings file is [settingsFile], with the web folder [web] and the examples folder [examples],
     * over the stub catalog and provider factories that refuse to build a client.
     */
    private fun studioWith(settingsFile: Path, web: Path, examples: Path): KeyedStudio {
        val store = KeyStore(KeyFile(settingsFile), emptyMap(), null)
        val config = StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, web, examples)
        val app = StudioApp(
            config,
            store.start,
            catalog = testCatalog,
            tokensFor = ::stubTokens,
            keyStore = store,
            generatorFactory = { _, _ -> error("a key test builds no client") },
            layoutWriterFactory = { _, _, _ -> error("a key test builds no client") }
        )
        return KeyedStudio(app, store, settingsFile, KeyRecorder(), CopyOnWriteArrayList())
    }

    private fun lockedUnder(label: String, settingsFile: Path) {
        val web = Files.createDirectories(dir.resolve("web"))
        val examples = Files.createDirectories(dir.resolve("examples-copy"))
        testApplication {
            assertLocked(label, studioWith(settingsFile, web, examples))
        }
    }

    /**
     * Every check of a studio whose settings file is in a folder it stores: a save and a removal answer 409
     * settings_file_unsafe, no file is made, and the state says why.
     */
    private suspend fun StudioTestApplication.assertLocked(label: String, studio: KeyedStudio) {
        val settingsFile = studio.settingsFile
        application { studioModule(studio.app) }
        val sentence = "Keys cannot be saved here: the settings file is inside a folder the studio stores, serves or starts from. Start the studio from another folder."
        assertEquals(
            sentence,
            assertError(
                client.putJson("/api/settings/keys/gemini", body(KEY_ONE)),
                HttpStatusCode.Conflict,
                "settings_file_unsafe"
            ).str("message"),
            label
        )
        assertError(client.delete("/api/settings/keys/gemini"), HttpStatusCode.Conflict, "settings_file_unsafe")
        val shown = client.get("/api/settings/keys").ok().keyOf("gemini")
        assertEquals(sentence, shown.str("lockedReason"))
        assertFalse(shown["editable"]!!.jsonPrimitive.boolean)
        assertFalse(Files.exists(settingsFile), "$label: no file was made")
        assertNull(studio.store.current()["GEMINI_API_KEY"])
    }

    @Test
    fun `a settings file inside the workspace folder is locked - nothing is written and the state says why`() = lockedUnder("the workspace", dir.resolve("workspace/.env"))

    @Test
    fun `a settings file inside the examples folder is locked`() = lockedUnder(
        "the examples",
        dir.resolve("examples-copy/deeper/.env")
    )

    @Test
    fun `a settings file inside the web folder is locked`() = lockedUnder("the web folder", dir.resolve("web/.env"))

    @Test
    fun `in S3 mode a settings file inside the working copy of the bucket is locked, though that folder is not the configured workspace`() = testApplication {
        val workspace = openWorkspace(
            dir.resolve("workspace"),
            mapOf("S3_BUCKET" to "my-bucket"),
            openStore = { MemoryObjectStore() }
        )
        assertFalse(
            workspace.root.startsWith(dir.resolve("workspace").toAbsolutePath().normalize()),
            "in S3 mode the working copy is beside the configured workspace, not in it"
        )
        val studio = keyedStudio(dir, settingsFile = workspace.root.resolve(".env"), workspace = workspace)
        assertLocked("the working copy of the bucket", studio)
    }

    @Test
    fun `the settings file is not under the workspace, the examples or the web folder of an ordinary studio`() {
        val studio = keyedStudio(dir)
        val app = studio.app
        assertNull(app.providerService.keyLockOf(app.workspace.root, app.config), "the usual place is not locked")
    }

    @Test
    fun `a check asks about the saved key, answers with the version it asked about, and holds no part of a key`() = testApplication {
        val studio = keyedStudio(dir, probe = { key, value -> probeOf(key, HttpReply(401, "{\"error\": {\"message\": \"Incorrect API key provided: $value\", \"code\": \"invalid_api_key\"}}")) })
        application { studioModule(studio.app) }
        assertError(client.post("/api/settings/keys/gemini/check"), HttpStatusCode.Conflict, "no_key").also { assertEquals("There is no Gemini key to check. Save one first.", it.str("message")) }
        client.putJson("/api/settings/keys/gemini", body(KEY_ONE)).ok()
        val first = client.post("/api/settings/keys/gemini/check")
        assertEquals("no-store", first.headers[HttpHeaders.CacheControl])
        val checked = first.ok()
        assertEquals(1, checked["version"]!!.jsonPrimitive.content.toInt())
        assertEquals("refused", checked.str("outcome"))
        assertNoPiece(checked.toString(), "the check", KEY_ONE)
        client.putJson("/api/settings/keys/gemini", body(KEY_TWO)).ok()
        assertEquals(2, client.post("/api/settings/keys/gemini/check").ok()["version"]!!.jsonPrimitive.content.toInt())
        assertEquals(listOf(ProviderKey.GEMINI to KEY_ONE, ProviderKey.GEMINI to KEY_TWO), studio.probed.toList())
    }

    @Test
    fun `a settings file that cannot be written leaves the file and the keys as they were, and the answer holds no part of the key or a path`() = testApplication {
        val studio = keyedStudio(
            dir,
            settingsFile = settingsFileWith(settings, "A=1\n"),
            move = { _, _ -> throw IOException("cannot move to $settings with $KEY_ONE") }
        )
        application { studioModule(studio.app) }
        val before = bytes()
        val answer = client.putJson("/api/settings/keys/gemini", body(KEY_ONE))
        val text = answer.bodyAsText()
        assertEquals(HttpStatusCode.InternalServerError, answer.status, text)
        assertEquals("settings_not_saved", text.obj()["error"]!!.jsonObject.str("code"))
        assertEquals(
            "The key could not be saved: Proofset's settings file could not be written. Nothing was changed.",
            text.obj()["error"]!!.jsonObject.str("message")
        )
        assertNoPiece(text, "the answer", KEY_ONE)
        assertFalse(text.contains(dir.toString()))
        assertContentEquals(before, bytes())
        assertNull(studio.store.current()["GEMINI_API_KEY"])
        assertNoPiece(logs.text, "the log", KEY_ONE)
        assertEquals(emptyList(), withContext(Dispatchers.IO) { Files.list(settings.parent).use { s -> s.map { it.fileName.toString() }.toList().filter { it.endsWith(".tmp") } } })
    }

    @Test
    fun `a settings file that is not plain text is answered with its own sentence and is not changed`() = testApplication {
        val studio = keyedStudio(dir, settingsFile = settingsFileWith(settings, "A=1\n"))
        application { studioModule(studio.app) }
        val broken = byteArrayOf(0x41, 0x3d, 0xff.toByte(), 0xfe.toByte(), 0x0a)
        withContext(Dispatchers.IO) { Files.write(settings, broken) }
        val e = assertError(client.putJson("/api/settings/keys/gemini", body(KEY_ONE)), HttpStatusCode.Conflict, "settings_file_unreadable")
        assertEquals("Proofset's settings file is not plain text it can change safely, so nothing was written. Fix or remove the file, then try again.", e.str("message"))
        assertContentEquals(broken, bytes())
    }

    @Test
    fun `a check of a key that cannot be sent in a header says so instead of sending it`() = testApplication {
        val studio = keyedStudio(dir, environment = mapOf("GEMINI_API_KEY" to "a key with a space in it, 24 chars"))
        application { studioModule(studio.app) }
        val shown = client.get("/api/settings/keys").ok().keyOf("gemini")
        assertTrue(shown["configured"]!!.jsonPrimitive.boolean)
        assertFalse(shown["usable"]!!.jsonPrimitive.boolean)
        assertError(client.post("/api/settings/keys/gemini/check"), HttpStatusCode.Conflict, "key_unusable")
        assertTrue(studio.probed.isEmpty())
    }

    @Test
    fun `saving and removing log the provider and the action and never the key`() = testApplication {
        val studio = keyedStudio(dir)
        application { studioModule(studio.app) }
        client.putJson("/api/settings/keys/gemini", body(KEY_ONE)).ok()
        client.post("/api/settings/keys/gemini/check").ok()
        client.delete("/api/settings/keys/gemini").ok()
        val lines = logs.messages
        assertTrue("The Gemini key was saved in the settings file." in lines, lines.toString())
        assertTrue("The Gemini key was removed from the settings file." in lines)
        assertTrue("Checked the Gemini key: accepted (HTTP 200)." in lines)
        assertNoPiece(logs.text, "the log", KEY_ONE)
    }

    @Test
    fun `after a save no answer of any route holds a part of the key`() = testApplication {
        val studio = keyedStudio(dir)
        application { studioModule(studio.app) }
        client.putJson("/api/settings/keys/openai", body(KEY_ONE)).ok()

        for (url in listOf("/api/providers", "/api/storage", "/api/health", "/api/settings/keys", "/api/jobs", "/api/campaigns", "/api/formats", "/api/nothing-here")) {
            val text = client.get(url).bodyAsText()
            assertNoPiece(text, url, KEY_ONE)
        }

        assertNotNull(studio.store.current()["OPENAI_API_KEY"])
        assertTrue(examplesFolder.toString().isNotEmpty())
    }
}
