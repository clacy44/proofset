package io.github.clacy44.creative.studio.delivery

import io.github.clacy44.creative.pipeline.utils.readEnvFile
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.keys.CapturedLogs
import io.github.clacy44.creative.studio.keys.KeyFile
import io.github.clacy44.creative.studio.keys.KeyStore
import io.github.clacy44.creative.studio.keys.assertNoPiece
import io.github.clacy44.creative.studio.keys.keyedStudio
import io.github.clacy44.creative.studio.keys.redactConfigured
import io.github.clacy44.creative.studio.keys.settingsFileWith
import io.github.clacy44.creative.studio.workspace.replaceFile
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.jupiter.api.io.TempDir

class WebhookSettingsTest {
    @TempDir
    lateinit var dir: Path

    private val logs = CapturedLogs()

    @AfterTest
    fun detachLogs() = logs.detach()

    private val settings: Path get() = dir.resolve("settings").resolve(".env")

    private fun bytes(): ByteArray = Files.readAllBytes(settings)

    private fun storeOver(file: KeyFile, environment: Map<String, String> = emptyMap()) = KeyStore(file, environment, null)

    @Test
    fun `the rules take an https address and one to this computer by number, and refuse every other kind with a sentence that holds no piece of what was typed`() {
        val local = "http://127.0.0.1:8080/hooks/q7Vd3mXk9TzR2wLp5NbY8sHc"
        assertNull(webhookProblem(TEST_ADDRESS, TEST_HOOK_KEY), "a valid pair passes")
        assertNull(webhookProblem(local, TEST_HOOK_KEY), "a path to this computer by number passes")
        assertNull(webhookProblem(TEST_ADDRESS_TWO, TEST_HOOK_KEY_TWO))

        val path = "/hooks/q7Vd3mXk9TzR2wLp5NbY8sHc"
        val addresses = listOf(
            "http://hook.example.test$path",
            "http://localhost:8080$path",
            "http://LOCALHOST$path",
            "ftp://hook.example.test$path",
            "https://user:pw@hook.example.test$path",
            "https://user@hook.example.test$path",
            "https://@hook.example.test$path",
            "https://hook.example.test$path?x=1",
            "https://hook.example.test$path?",
            "https://hook.example.test$path#part",
            "https://hook.example.test/short",
            "https://hook.example.test",
            "https://hook.example.test/hooks/q7Vd3mXk9TzR 2wLp5NbY8sHc",
            "https://hook.example.test/hooks/q7Vd3mXk9TzR\"2wLp5NbY8sHc",
            "https://hook.example.test/hooks/q7Vd3mXk9TzR'2wLp5NbY8sHc",
            "https://hook.example.test/hooks/q7Vd3mXk9TzR\u00e92wLp5NbY8sHc",
            "https://hook.example.test/" + "a".repeat(2100),
            "",
            "   "
        )

        for (address in addresses) {
            val sentence = webhookProblem(address, TEST_HOOK_KEY)
            assertNotNull(sentence, "refused: an address of ${address.length} characters")
            assertNoPiece(sentence, "the sentence for an address", address)
        }

        val keys = listOf(
            "short12",
            "k".repeat(513),
            "has a space in it, 24 chars",
            "has\"a-quote-in-it-24-chars",
            "has'a-quote-in-it-24-chars",
            "has-an-accent-\u00e9-24-chars",
            TEST_ADDRESS,
            "",
            "   "
        )

        for (key in keys) {
            val sentence = webhookProblem(TEST_ADDRESS, key)
            assertNotNull(sentence, "refused: a key of ${key.length} characters")
            assertNoPiece(sentence, "the sentence for a key", key)
        }

        assertContains(webhookProblem("https://hook.example.test/short", "short12").orEmpty(), "address", message = "the address is checked first")
        assertNull(webhookProblem(TEST_ADDRESS, "k".repeat(8)), "8 characters is the shortest key")
        assertNull(webhookProblem(TEST_ADDRESS, "k".repeat(512)), "512 characters is the longest key")
    }

    @Test
    fun `an address that is not written plainly is refused with one fixed sentence that quotes nothing, and the plain one passes`() {
        val sentence = "The address must be written plainly, as the webhook's own page shows it."
        val plain = TEST_ADDRESS
        assertNull(webhookProblem(plain, TEST_HOOK_KEY), "control: the plain address passes")

        val notPlain = listOf(
            "https://hook.example.test/hooks/../hooks/q7Vd3mXk9TzR2wLp5NbY8sHc",
            "https://hook.example.test/hooks/./q7Vd3mXk9TzR2wLp5NbY8sHc",
            "https://hook.example.test/hooks/q7Vd3mXk9TzR2wLp5%4EbY8sHc",
            "https://hook.example.test/hooks/q7Vd3mXk9TzR2wLp5NbY8sH%63",
            "https://HOOK.example.test/hooks/q7Vd3mXk9TzR2wLp5NbY8sHc",
            "https://hook.example.test:443/hooks/q7Vd3mXk9TzR2wLp5NbY8sHc"
        )

        for (address in notPlain) {
            assertEquals(sentence, webhookProblem(address, TEST_HOOK_KEY), "refused as not plain")
            assertNoPiece(sentence, "the sentence", address)
        }
    }

    @Test
    fun `the token that is held is always the path that is stored and sent`() {
        val addresses = listOf(
            TEST_ADDRESS,
            TEST_ADDRESS_TWO,
            "http://127.0.0.1:8080/hooks/q7Vd3mXk9TzR2wLp5NbY8sHc",
            "https://hook.example.test/a/b/c/q7Vd3mXk9TzR2wLp5NbY8sHc.json"
        )

        for (address in addresses) {
            val store = storeOver(KeyFile(dir.resolve("held-" + addresses.indexOf(address)).resolve(".env")))
            runBlocking { WebhookSettings(store).save(address, TEST_HOOK_KEY) }

            val stored = address.substringAfter("://").substringAfter('/')
            assertContains(store.held(), stored, "the stored path is the held token")
        }
    }

    @Test
    fun `the piece scan flags a sentence that holds a piece of the typed value`() {
        assertFailsWith<AssertionError> { assertNoPiece("The key $TEST_HOOK_KEY is wrong.", "a planted sentence", TEST_HOOK_KEY) }
        assertFailsWith<AssertionError> { assertNoPiece("It needs https://hook.example.test/x", "a planted sentence", TEST_ADDRESS) }
    }

    @Test
    fun `a save writes both lines in one move and keeps every other line byte for byte, and a removal takes both away`() = runBlocking {
        val before = "# the studio's settings\n\nGEMINI_API_KEY=test-key-one-test-key-one\nS3_BUCKET=\"my-bucket\"\nPROOFSET_NOTE=caf\u00e9\n"
        settingsFileWith(settings, before)
        val moves = mutableListOf<Path>()
        val file = KeyFile(settings) { from, to ->
            moves.add(to)
            replaceFile(from, to)
        }
        val webhook = WebhookSettings(storeOver(file))
        assertEquals(emptyMap(), readEnvFile(settings).filterKeys { it.startsWith("DELIVERY_") }, "the file read before the save lacks both lines")
        assertNull(webhook.current())

        webhook.save(TEST_ADDRESS, TEST_HOOK_KEY)

        val after = "$before$WEBHOOK_URL_SETTING=$TEST_ADDRESS\n$WEBHOOK_KEY_SETTING=$TEST_HOOK_KEY\n"
        assertContentEquals(after.toByteArray(Charsets.UTF_8), bytes())
        assertEquals(1, moves.size, "the two lines came in one move")
        assertEquals("hook.example.test", webhook.current()?.host)

        webhook.save(TEST_ADDRESS_TWO, TEST_HOOK_KEY_TWO)
        assertContentEquals(
            "$before$WEBHOOK_URL_SETTING=$TEST_ADDRESS_TWO\n$WEBHOOK_KEY_SETTING=$TEST_HOOK_KEY_TWO\n".toByteArray(Charsets.UTF_8),
            bytes()
        )
        assertEquals("relay.example.test:8443", webhook.current()?.host)

        webhook.remove()
        assertContentEquals(before.toByteArray(Charsets.UTF_8), bytes())
        assertNull(webhook.current())
        assertNull(WebhookSettings(storeOver(KeyFile(settings))).current(), "a studio started after the removal has none")
    }

    @Test
    fun `a failed move leaves the file and the view as they were`() = runBlocking {
        settingsFileWith(settings, "A=1\n")
        var failing = false
        val file = KeyFile(settings) { from, to ->
            if (failing)
                throw IOException("the move failed")

            replaceFile(from, to)
        }
        val webhook = WebhookSettings(storeOver(file))
        webhook.save(TEST_ADDRESS, TEST_HOOK_KEY)
        val saved = bytes()
        val view = webhook.view()

        failing = true
        val refused = assertFailsWith<ApiException> { webhook.save(TEST_ADDRESS_TWO, TEST_HOOK_KEY_TWO) }
        assertEquals("settings_not_saved", refused.code)
        assertContentEquals(saved, bytes())
        assertEquals(view, webhook.view())
        assertEquals("hook.example.test", webhook.current()?.host)
        assertFailsWith<ApiException> { webhook.remove() }
        assertContentEquals(saved, bytes())
        assertEquals(view, webhook.view())
        assertEquals(emptyList(), Files.list(settings.parent).use { names -> names.map { it.fileName.toString() }.toList().filter { it.endsWith(".tmp") } })

        failing = false
        webhook.save(TEST_ADDRESS_TWO, TEST_HOOK_KEY_TWO)
        assertEquals("relay.example.test:8443", webhook.current()?.host)
        assertNoPiece(logs.text, "the log", TEST_HOOK_KEY, TEST_HOOK_KEY_TWO, TEST_TOKEN, TEST_TOKEN_TWO)
    }

    @Test
    fun `the webhook is read from the settings file only, once, and a value that breaks a rule leaves delivery off without being logged`() {
        val both = "$WEBHOOK_URL_SETTING=$TEST_ADDRESS\n$WEBHOOK_KEY_SETTING=$TEST_HOOK_KEY\n"
        assertNull(
            WebhookSettings(storeOver(KeyFile(settings), mapOf(WEBHOOK_URL_SETTING to TEST_ADDRESS, WEBHOOK_KEY_SETTING to TEST_HOOK_KEY))).current(),
            "the environment is not a source"
        )
        settingsFileWith(settings, both)
        assertEquals("hook.example.test", WebhookSettings(storeOver(KeyFile(settings))).current()?.host)
        assertEquals(
            "hook.example.test",
            WebhookSettings(storeOver(KeyFile(settings), mapOf(WEBHOOK_URL_SETTING to TEST_ADDRESS_TWO))).current()?.host,
            "the file decides, whatever the environment says"
        )

        val broken = listOf(
            "$WEBHOOK_URL_SETTING=http://hook.example.test/hooks/q7Vd3mXk9TzR2wLp5NbY8sHc\n$WEBHOOK_KEY_SETTING=$TEST_HOOK_KEY\n",
            "$WEBHOOK_URL_SETTING=$TEST_ADDRESS\n$WEBHOOK_KEY_SETTING=short12\n",
            "$WEBHOOK_URL_SETTING=$TEST_ADDRESS\n",
            "$WEBHOOK_KEY_SETTING=$TEST_HOOK_KEY\n"
        )

        for (text in broken) {
            settingsFileWith(settings, text)
            assertNull(WebhookSettings(storeOver(KeyFile(settings))).current(), "delivery stays off")
        }

        val ignored = "The delivery webhook in the settings file was ignored: "
        val said = logs.messages.toSet()
        assertContains(said, "${ignored}The address must start with https. Plain http is allowed only for 127.0.0.1, this computer.")
        assertContains(said, "${ignored}A webhook key is 8 to 512 characters long, but this one has 7.")
        assertContains(said, "${ignored}only one of its two settings is there.")
        assertNoPiece(logs.text, "the log", TEST_HOOK_KEY, TEST_TOKEN)
        assertFalse("hook.example.test" in logs.text, "the log names no host")
    }

    @Test
    fun `after a save, and after a new studio reads the file, the key and the path are held and the host, the scheme and the whole address are not`() {
        val first = keyedStudio(dir)
        val held = { first.app.providerService.secretValues() }
        assertFalse(TEST_HOOK_KEY in held() || TEST_TOKEN in held(), "before the save it holds neither")

        runBlocking { first.app.webhookSettings.save(TEST_ADDRESS, TEST_HOOK_KEY) }
        assertContains(held(), TEST_HOOK_KEY)
        assertContains(held(), TEST_TOKEN)
        assertFalse(held().any { it.contains("example.test") || it.contains("https") || it == TEST_ADDRESS }, "no host, scheme or address is held")

        val cleaned = redactConfigured("The call to $TEST_ADDRESS with $TEST_HOOK_KEY failed.", held())
        assertContains(cleaned, "https://hook.example.test/", message = "the host and the scheme stay in a message")
        assertNoPiece(cleaned, "the cleaned message", TEST_HOOK_KEY, TEST_TOKEN)

        val second = keyedStudio(dir)
        val reread = second.app.providerService.secretValues()
        assertContains(reread, TEST_HOOK_KEY)
        assertContains(reread, TEST_TOKEN)
        assertFalse(reread.any { it.contains("example.test") || it.contains("https") || it == TEST_ADDRESS })
        assertEquals("hook.example.test", second.app.webhookSettings.current()?.host)

        runBlocking { first.app.webhookSettings.remove() }
        assertContains(held(), TEST_HOOK_KEY, "a removed value stays held until the next start")
    }

    @Test
    fun `a webhook names its host, with the port when it is not the default, and its text form holds neither the address nor the key`() {
        assertEquals("hook.example.test", Webhook(TEST_ADDRESS.toHttpUrl(), TEST_HOOK_KEY).host)
        assertEquals("relay.example.test:8443", Webhook(TEST_ADDRESS_TWO.toHttpUrl(), TEST_HOOK_KEY_TWO).host)
        assertEquals("127.0.0.1:8080", Webhook("http://127.0.0.1:8080/hooks/q7Vd3mXk9TzR2wLp5NbY8sHc".toHttpUrl(), TEST_HOOK_KEY).host)
        assertEquals("[::1]", Webhook("https://[::1]/hooks/q7Vd3mXk9TzR2wLp5NbY8sHc".toHttpUrl(), TEST_HOOK_KEY).host)

        val text = Webhook(TEST_ADDRESS.toHttpUrl(), TEST_HOOK_KEY).toString()
        assertNoPiece(text, "the text form", TEST_HOOK_KEY, TEST_ADDRESS)
    }
}
