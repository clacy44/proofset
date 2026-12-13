package io.github.clacy44.creative.studio.delivery

import io.github.clacy44.creative.pipeline.utils.readEnvFile
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.delivery.model.SaveWebhookRequest
import io.github.clacy44.creative.studio.keys.CapturedLogs
import io.github.clacy44.creative.studio.keys.KEY_ONE
import io.github.clacy44.creative.studio.keys.KeyFile
import io.github.clacy44.creative.studio.keys.KeyStore
import io.github.clacy44.creative.studio.keys.ProviderKey
import io.github.clacy44.creative.studio.keys.assertNoPiece
import io.github.clacy44.creative.studio.keys.holdsKey
import io.github.clacy44.creative.studio.keys.keyedStudio
import io.github.clacy44.creative.studio.keys.redactConfigured
import io.github.clacy44.creative.studio.keys.settingsFileWith
import io.github.clacy44.creative.studio.workspace.replaceFile
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.io.TempDir
import org.slf4j.LoggerFactory

/** The tests the independent review of the settings store asked for. */
class WebhookSettingsReviewTest {
    @TempDir
    lateinit var dir: Path

    private val logs = CapturedLogs()

    @AfterTest
    fun detachLogs() = logs.detach()

    private val settings: Path get() = dir.resolve("settings").resolve(".env")

    private val path = "hooks/q7Vd3mXk9TzR2wLp5NbY8sHc"

    private val pair = "$WEBHOOK_URL_SETTING=$TEST_ADDRESS\n$WEBHOOK_KEY_SETTING=$TEST_HOOK_KEY\n"

    @Test
    fun `a provider key and a webhook saved at the same moment on one file both stay, as when they are saved one after the other`() {
        for (together in listOf(true, false)) {
            Files.deleteIfExists(settings)
            val entered = CountDownLatch(1)
            val release = CountDownLatch(1)
            val first = AtomicBoolean(true)
            val file = KeyFile(settings) { from, to ->
                if (together && first.getAndSet(false)) {
                    entered.countDown()
                    release.await(10, TimeUnit.SECONDS)
                }

                replaceFile(from, to)
            }
            val store = KeyStore(file, emptyMap(), null)
            val webhook = WebhookSettings(store)

            runBlocking {
                val provider = launch(Dispatchers.Default) { store.save(ProviderKey.GEMINI, KEY_ONE) }

                if (together) {
                    assertTrue(withContext(Dispatchers.IO) { entered.await(10, TimeUnit.SECONDS) }, "the first replace began")
                    val hook = launch(Dispatchers.Default) { webhook.save(TEST_ADDRESS, TEST_HOOK_KEY) }
                    delay(300)
                    release.countDown()
                    hook.join()
                } else {
                    provider.join()
                    webhook.save(TEST_ADDRESS, TEST_HOOK_KEY)
                }

                provider.join()
            }

            val onDisk = readEnvFile(settings)
            assertEquals(KEY_ONE, onDisk["GEMINI_API_KEY"], "together=$together")
            assertEquals(TEST_ADDRESS, onDisk[WEBHOOK_URL_SETTING])
            assertEquals(TEST_HOOK_KEY, onDisk[WEBHOOK_KEY_SETTING])
            assertEquals(onDisk["GEMINI_API_KEY"], store.current()["GEMINI_API_KEY"])
            assertEquals("hook.example.test", webhook.current()?.host)
        }
    }

    private fun cancelledAfterReplace(change: suspend (WebhookSettings) -> Unit): WebhookSettings {
        settingsFileWith(settings, pair)
        val replaced = CountDownLatch(1)
        val release = CountDownLatch(1)
        val file = KeyFile(settings) { from, to ->
            replaceFile(from, to)
            replaced.countDown()
            release.await(10, TimeUnit.SECONDS)
        }
        val webhook = WebhookSettings(KeyStore(file, emptyMap(), null))
        assertEquals("hook.example.test", webhook.current()?.host, "control: the file's webhook was read")

        runBlocking {
            val job = launch(Dispatchers.Default) { change(webhook) }
            assertTrue(withContext(Dispatchers.IO) { replaced.await(10, TimeUnit.SECONDS) }, "the file was replaced")
            job.cancel()
            release.countDown()
            job.join()
        }

        return webhook
    }

    @Test
    fun `a save whose caller is cancelled after the file was replaced leaves the webhook equal to the file`() {
        val webhook = cancelledAfterReplace { it.save(TEST_ADDRESS_TWO, TEST_HOOK_KEY_TWO) }

        assertEquals(TEST_ADDRESS_TWO, readEnvFile(settings)[WEBHOOK_URL_SETTING])
        assertEquals(TEST_HOOK_KEY_TWO, readEnvFile(settings)[WEBHOOK_KEY_SETTING])
        assertEquals("relay.example.test:8443", webhook.current()?.host)
    }

    @Test
    fun `a removal whose caller is cancelled after the file was replaced leaves no webhook, as the file has none`() {
        val webhook = cancelledAfterReplace { it.remove() }

        assertEquals(emptyMap(), readEnvFile(settings).filterKeys { it.startsWith("DELIVERY_") })
        assertNull(webhook.current())
    }

    @Test
    fun `ten saves at once leave one pair in the file, both lines from the same save, and the webhook is that pair`() {
        val store = KeyStore(KeyFile(settings), emptyMap(), null)
        val webhook = WebhookSettings(store)
        val addresses = (0 until 10).map { "https://h$it.example.test/hooks/q7Vd3mXk9TzR2wLp5NbY8s0$it" }
        val keys = (0 until 10).map { "Vq7mT3xK9pLz2wRb8NcY5dH$it" }

        runBlocking {
            (0 until 10).map { async(Dispatchers.Default) { webhook.save(addresses[it], keys[it]) } }.awaitAll()
        }

        val text = Files.readString(settings)
        assertEquals(1, Regex("^$WEBHOOK_URL_SETTING=", RegexOption.MULTILINE).findAll(text).count())
        assertEquals(1, Regex("^$WEBHOOK_KEY_SETTING=", RegexOption.MULTILINE).findAll(text).count())
        val onDisk = readEnvFile(settings)
        val winner = addresses.indexOf(onDisk[WEBHOOK_URL_SETTING])
        assertTrue(winner >= 0, "the address is one of the ten")
        assertEquals(keys[winner], onDisk[WEBHOOK_KEY_SETTING], "both lines are from the same save")
        assertEquals("h$winner.example.test", webhook.current()?.host)
        assertEquals(10, keys.count { it in store.held() }, "every one of them is held")
    }

    @Test
    fun `the values are held before the write, so a save whose write fails has them held, and a refused value is not`() {
        val store = KeyStore(KeyFile(settings) { _, _ -> throw IOException("the move failed") }, emptyMap(), null)
        val webhook = WebhookSettings(store)

        val failed = assertFailsWith<ApiException> { runBlocking { webhook.save(TEST_ADDRESS_TWO, TEST_HOOK_KEY_TWO) } }

        assertEquals("settings_not_saved", failed.code)
        assertContains(store.held(), TEST_HOOK_KEY_TWO)
        assertContains(store.held(), TEST_TOKEN_TWO)
        assertFailsWith<ApiException> { runBlocking { webhook.save("https://hook.example.test/short", "Vq7mT3xK9pLz2wRb8NcY5dHs") } }
        assertFalse("Vq7mT3xK9pLz2wRb8NcY5dHs" in store.held(), "control: a value that breaks a rule is never held")
    }

    @Test
    fun `a replaced webhook, and a removed one, stay held until the next start`() {
        val store = KeyStore(KeyFile(settings), emptyMap(), null)
        val webhook = WebhookSettings(store)
        runBlocking { webhook.save(TEST_ADDRESS, TEST_HOOK_KEY) }
        assertFalse(TEST_HOOK_KEY_TWO in store.held() || TEST_TOKEN_TWO in store.held(), "control: the second pair is not held before its save")

        runBlocking { webhook.save(TEST_ADDRESS_TWO, TEST_HOOK_KEY_TWO) }
        assertEquals(setOf(TEST_HOOK_KEY, TEST_TOKEN, TEST_HOOK_KEY_TWO, TEST_TOKEN_TWO), store.held().toSet())

        runBlocking { webhook.remove() }
        assertEquals(setOf(TEST_HOOK_KEY, TEST_TOKEN, TEST_HOOK_KEY_TWO, TEST_TOKEN_TWO), store.held().toSet())
    }

    @Test
    fun `a line break, a tab, NUL and DEL are refused in an address and in a key, with a sentence that quotes neither`() {
        assertNull(webhookProblem(TEST_ADDRESS, TEST_HOOK_KEY), "control: the pair without them passes")

        for (char in listOf('\n', '\r', '\t', '\u0000', '\u007f')) {
            val address = TEST_ADDRESS.replace("hooks/", "hooks/$char")
            val key = TEST_HOOK_KEY.substring(0, 10) + char + TEST_HOOK_KEY.substring(10)

            val addressSentence = webhookProblem(address, TEST_HOOK_KEY)
            val keySentence = webhookProblem(TEST_ADDRESS, key)

            assertNotNull(addressSentence, "address with ${char.code}")
            assertNotNull(keySentence, "key with ${char.code}")
            assertNoPiece(addressSentence, "the sentence for the address", address)
            assertNoPiece(keySentence, "the sentence for the key", key)
        }
    }

    @Test
    fun `the path floor is 16 characters, the address ceiling 2,048, and the odd spellings of this computer are refused`() {
        val host = "https://hook.example.test/"

        assertNotNull(webhookProblem(host + "a".repeat(15), TEST_HOOK_KEY), "15 characters of path")
        assertNull(webhookProblem(host + "a".repeat(16), TEST_HOOK_KEY), "16 characters of path")
        assertNull(webhookProblem(host + "a".repeat(2048 - host.length), TEST_HOOK_KEY), "2,048 characters")
        assertNotNull(webhookProblem(host + "a".repeat(2049 - host.length), TEST_HOOK_KEY), "2,049 characters")
        assertNull(webhookProblem("http://127.0.0.1:8080/$path", TEST_HOOK_KEY), "control: this computer by number is allowed")
        assertNull(webhookProblem(TEST_ADDRESS, TEST_HOOK_KEY))

        val refused = listOf(
            "http://127.0.0.1./$path",
            "http://[::1]:8080/$path",
            "http://2130706433/$path",
            "http://0x7f000001/$path",
            "http://127.1/$path",
            "http://localhost:8080/$path",
            "HTTP://127.0.0.1:8080/$path",
            "https://hook.example.test\\@other.example.test/$path",
            "$TEST_ADDRESS#"
        )

        for (address in refused)
            assertNotNull(webhookProblem(address, TEST_HOOK_KEY), "refused: ${address.length} characters")
    }

    @Test
    fun `an address that holds another address in its path, and a key that begins like a host and a path, are refused with fixed sentences`() {
        val nested = "https://hook.example.test/fwd/https://other.example.test/ab12cd34ef56"

        assertEquals("The address's path must not hold another address.", webhookProblem(nested, TEST_HOOK_KEY))
        assertNoPiece(webhookProblem(nested, TEST_HOOK_KEY).orEmpty(), "the sentence", nested)
        assertNull(
            webhookProblem("https://hook.example.test/integrations/proofset/delivery-callback", TEST_HOOK_KEY),
            "control: a path of words is not refused, only held"
        )

        val scheme = "hook.example.test/hooks/q7Vd3mXk9TzR"
        assertEquals("The key looks like an address. Paste the key itself.", webhookProblem(TEST_ADDRESS, scheme))
        assertNoPiece(webhookProblem(TEST_ADDRESS, scheme).orEmpty(), "the sentence", scheme)
        assertNull(webhookProblem(TEST_ADDRESS, TEST_HOOK_KEY), "control: a key passes")
        assertNull(webhookProblem(TEST_ADDRESS, "Vq7mT3xK9p/Lz2wRb8NcY5dHs"), "a slash in a key that is no host is allowed")
    }

    @Test
    fun `a key and a path found in the file are held at start though the pair breaks a rule and delivery stays off`() {
        settingsFileWith(settings, "$WEBHOOK_URL_SETTING=$TEST_ADDRESS?x=1\n$WEBHOOK_KEY_SETTING=$TEST_HOOK_KEY\n")
        val withBoth = keyedStudio(dir)

        assertNull(withBoth.app.webhookSettings.current(), "delivery is off")
        assertContains(withBoth.app.providerService.secretValues(), TEST_HOOK_KEY)
        assertContains(withBoth.app.providerService.secretValues(), TEST_TOKEN)

        settingsFileWith(settings, "$WEBHOOK_KEY_SETTING=$TEST_HOOK_KEY_TWO\n")
        assertContains(keyedStudio(dir).app.providerService.secretValues(), TEST_HOOK_KEY_TWO)

        settingsFileWith(settings, "A=1\n")
        val neither = keyedStudio(dir).app.providerService.secretValues()
        assertFalse(TEST_HOOK_KEY in neither || TEST_TOKEN in neither || TEST_HOOK_KEY_TWO in neither, "control: a file with neither holds nothing")
    }

    @Test
    fun `save and remove answer with the view built inside their lock`() {
        val webhook = WebhookSettings(KeyStore(KeyFile(settings), emptyMap(), null))

        val saved = runBlocking { webhook.save(TEST_ADDRESS, TEST_HOOK_KEY) }
        assertEquals(webhook.view(), saved)
        assertEquals("hook.example.test", saved.host)
        val removed = runBlocking { webhook.remove() }
        assertEquals(webhook.view(), removed)
        assertFalse(removed.configured)
    }

    @Test
    fun `no log line of a save, a replacement, a removal or a failure names the host, and the text of a request hides both fields`() {
        val failing = AtomicBoolean(false)
        val file = KeyFile(settings) { from, to ->
            if (failing.get())
                throw IOException("the move failed")

            replaceFile(from, to)
        }
        val webhook = WebhookSettings(KeyStore(file, emptyMap(), null))

        runBlocking {
            webhook.save(TEST_ADDRESS, TEST_HOOK_KEY)
            webhook.save(TEST_ADDRESS_TWO, TEST_HOOK_KEY_TWO)
            failing.set(true)
            assertFailsWith<ApiException> { webhook.remove() }
            failing.set(false)
            webhook.remove()
        }

        assertTrue(logs.messages.size > 3, "control: lines were captured")
        assertFalse("example.test" in logs.text, "no host in the log")
        assertNoPiece(logs.text, "the log", TEST_HOOK_KEY, TEST_HOOK_KEY_TWO, TEST_TOKEN, TEST_TOKEN_TWO)
        LoggerFactory.getLogger("studio").info("a planted line about hook.example.test")
        assertTrue("example.test" in logs.text, "control: a planted line with the host is seen")

        val request = SaveWebhookRequest(TEST_ADDRESS, TEST_HOOK_KEY).toString()
        assertEquals("SaveWebhookRequest(address=[hidden], key=[hidden])", request)
        assertNoPiece(request, "the text form", TEST_ADDRESS, TEST_HOOK_KEY)
    }

    @Test
    fun `a value in the file that is shorter than the floor of a key or a path is not held, so no word is cut from a message`() {
        settingsFileWith(settings, "$WEBHOOK_URL_SETTING=https://x.example/hook\n$WEBHOOK_KEY_SETTING=test1\n")

        val held = keyedStudio(dir).app.providerService.secretValues()

        assertEquals("No delivery webhook is set.", redactConfigured("No delivery webhook is set.", held))
        assertFalse(holdsKey("a hook for the test campaign", held))
        assertFalse("test1" in held || "hook" in held)

        settingsFileWith(settings, "$WEBHOOK_URL_SETTING=https://hook.example.test/hooks/q7Vd3mXk9TzR2wLp5NbY8sHc?x=1\n$WEBHOOK_KEY_SETTING=$TEST_HOOK_KEY\n")
        val both = keyedStudio(dir).app.providerService.secretValues()
        assertTrue(TEST_HOOK_KEY in both && TEST_TOKEN in both, "control: a pair that breaks a rule but has a real key and path still holds both")
    }
}
