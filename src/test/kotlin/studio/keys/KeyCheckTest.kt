package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.KeyReply
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.keys.model.KeyCheckOutcome
import io.github.clacy44.creative.studio.keys.model.KeyCheckView
import java.net.SocketTimeoutException
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

@Tag("slow")
class KeyCheckTest {
    @TempDir
    lateinit var dir: Path

    private val link = "https://example.invalid/key/$KEY_ONE"

    /** A store that holds [value] as the key of [key] and answers each check with [answer]. */
    private fun storeAnswering(
        key: ProviderKey = ProviderKey.GEMINI,
        value: String = KEY_ONE,
        answer: suspend (ProviderKey, String) -> KeyReply
    ): KeyStore = KeyStore(KeyFile(settingsFileWith(dir.resolve("settings/.env"), "${key.setting}=$value\n")), emptyMap(), answer)

    private fun check(
        key: ProviderKey = ProviderKey.GEMINI,
        held: Collection<String> = listOf(KEY_ONE),
        answer: suspend (ProviderKey, String) -> KeyReply
    ): KeyCheckView = runBlocking { checkKey(storeAnswering(key, answer = answer), key, held) }

    private fun gemini(status: Int, body: String) = check { key, _ -> probeOf(key, HttpReply(status, body)) }

    private fun openai(status: Int, body: String) = check(ProviderKey.OPENAI) { key, _ -> probeOf(key, HttpReply(status, body)) }

    @Test
    fun `a model list is an accepted key, for each provider, with its sentence`() {
        val gemini = gemini(200, """{"models": [{"name": "models/a"}]}""")
        assertEquals(KeyCheckOutcome.ACCEPTED, gemini.outcome)
        assertEquals("Gemini accepted this key. The check asked Gemini which models the key can use; nothing was made.", gemini.sentence)
        assertEquals("gemini", gemini.provider)
        val openai = openai(200, """{"object": "list", "data": []}""")
        assertEquals(KeyCheckOutcome.ACCEPTED, openai.outcome)
        assertEquals("OpenAI accepted this key. The check asked OpenAI which models the key can use; nothing was made.", openai.sentence)
    }

    /** The check of a key that the environment sets, which the studio did not save, answered by [answer]. */
    private fun outside(key: ProviderKey, answer: suspend (ProviderKey, String) -> KeyReply): KeyCheckView = runBlocking {
        val store = KeyStore(KeyFile(settingsFileWith(dir.resolve("settings/.env"), "A=1\n")), mapOf(key.setting to KEY_ONE), answer)

        checkKey(store, key, listOf(KEY_ONE))
    }

    @Test
    fun `a check of a key that is set outside Proofset never says it is saved, for each provider and each answer that tells nothing`() {
        for (key in ProviderKey.entries) {
            val tells = listOf(
                "answered HTTP 500" to outside(key) { k, _ -> probeOf(k, HttpReply(500, "")) },
                "is limiting" to outside(key) { k, _ -> probeOf(k, HttpReply(429, "")) },
                "form Proofset does not read" to outside(key) { _, _ -> throw ImageGenerationException("a reply too large") },
                "could not be reached" to outside(key) { _, _ -> error("no route") },
                "did not answer" to outside(key) { _, _ -> throw SocketTimeoutException("slow") }
            )

            for ((part, view) in tells) {
                assertFalse(view.sentence.contains("saved"), "${key.id}: ${view.sentence}")
                assertTrue(view.sentence.contains("It is set outside Proofset."), "${key.id} ${part}: ${view.sentence}")
            }
        }
    }

    @Test
    fun `a refusal of a key that is set outside Proofset says where to change it, and a saved key keeps its words`() {
        val refused = outside(ProviderKey.OPENAI) { k, _ -> probeOf(k, HttpReply(401, "")) }

        assertEquals("OpenAI refused this key. It is set outside Proofset: change the variable and restart Proofset.", refused.sentence)
        assertEquals("OpenAI refused this key. It is saved: replace it or remove it.", openai(401, "").sentence)
    }

    private fun photoroom(status: Int, body: String) = check(ProviderKey.PHOTOROOM) { key, _ -> probeOf(key, HttpReply(status, body)) }

    @Test
    fun `an account read is an accepted key for Photoroom, with the images left in its sentence`() {
        val many = photoroom(200, """{"images":{"available":83,"subscription":100},"plan":"basic"}""")
        assertEquals(KeyCheckOutcome.ACCEPTED, many.outcome)
        assertEquals("Photoroom accepted this key. The account has 83 images left; the check read the account and used none.", many.sentence)
        assertEquals("photoroom", many.provider)
        assertEquals(
            "Photoroom accepted this key. The account has 1 image left; the check read the account and used none.",
            photoroom(200, """{"images":{"available":1}}""").sentence
        )
        assertEquals(
            "Photoroom accepted this key. It did not say how many images are left; the check read the account and used none.",
            photoroom(200, """{"balance":{},"plan":"enterprise"}""").sentence
        )
        assertEquals(KeyCheckOutcome.UNANSWERED, photoroom(200, "[]").outcome)
    }

    @Test
    fun `a Photoroom refusal says the account may be empty, and a 401 and a 403 are the refusals`() {
        val refused = photoroom(401, """{"error":{"message":"Unauthorized"}}""")
        assertEquals(KeyCheckOutcome.REFUSED, refused.outcome)
        assertEquals(
            "Photoroom refused this key. It is saved: replace it or remove it. Photoroom also answers this way when the account has no images left.",
            refused.sentence
        )
        assertEquals(KeyCheckOutcome.REFUSED, photoroom(403, "").outcome)
        assertEquals(KeyCheckOutcome.UNANSWERED, photoroom(402, """{"type":"payment-error"}""").outcome)
        assertEquals("Photoroom answered HTTP 402, so this check could not tell whether the key works. It is saved.", photoroom(402, """{"type":"payment-error"}""").sentence)
    }

    @Test
    fun `a 200 that is not the expected list, or has none, is not read and does not count as accepted`() {
        for (body in listOf("", "not json", "[]", """{"models": "none"}""", """{"data": []}""")) {
            val view = gemini(200, body)
            assertEquals(KeyCheckOutcome.UNANSWERED, view.outcome, body)
            assertEquals("Gemini answered in a form Proofset does not read, so the key was not checked. It is saved.", view.sentence)
        }

        assertEquals(KeyCheckOutcome.UNANSWERED, openai(200, """{"models": []}""").outcome)
    }

    @Test
    fun `a refusal says so with the provider's code word, and the statuses that mean a refusal are the ones named`() {
        val invalid = """{"error": {"code": 400, "status": "INVALID_ARGUMENT", "message": "API key not valid. Please pass a valid API key.", "details": [{"@type": "x", "reason": "API_KEY_INVALID"}]}}"""
        gemini(400, invalid).let {
            assertEquals(KeyCheckOutcome.REFUSED, it.outcome)
            assertEquals("Gemini refused this key (INVALID_ARGUMENT). It is saved: replace it or remove it.", it.sentence)
        }
        assertEquals(
            "Gemini refused this key (PERMISSION_DENIED). It is saved: replace it or remove it.",
            gemini(403, """{"error": {"status": "PERMISSION_DENIED"}}""").sentence
        )
        assertEquals(KeyCheckOutcome.REFUSED, gemini(401, "{}").outcome)
        assertEquals("Gemini refused this key. It is saved: replace it or remove it.", gemini(401, "not json").sentence)
        // A 400 that names INVALID_ARGUMENT is a refusal (the SDK's error holds the status word and not the reason of its
        // details, which "API_KEY_INVALID" was); a 400 of any other status tells nothing.
        assertEquals(KeyCheckOutcome.REFUSED, gemini(400, """{"error": {"status": "INVALID_ARGUMENT"}}""").outcome)
        assertEquals(KeyCheckOutcome.UNANSWERED, gemini(400, """{"error": {"status": "FAILED_PRECONDITION"}}""").outcome, "a 400 that is not an invalid key tells nothing")
        openai(401, """{"error": {"message": "Incorrect API key provided", "type": "invalid_request_error", "code": "invalid_api_key"}}""").let {
            assertEquals(KeyCheckOutcome.REFUSED, it.outcome)
            assertEquals("OpenAI refused this key (invalid_api_key). It is saved: replace it or remove it.", it.sentence)
        }
        assertEquals(
            "OpenAI refused this key (invalid_request_error). It is saved: replace it or remove it.",
            openai(401, """{"error": {"code": null, "type": "invalid_request_error"}}""").sentence
        )
        assertEquals(KeyCheckOutcome.UNANSWERED, openai(403, "{}").outcome, "a restricted but valid key can get a 403 from OpenAI")
    }

    @Test
    fun `a limit and another status each say what was and was not learned`() {
        assertEquals(
            "Gemini is limiting this account right now (HTTP 429, RESOURCE_EXHAUSTED), so the key was not checked. It is saved.",
            gemini(429, """{"error": {"status": "RESOURCE_EXHAUSTED"}}""").sentence
        )
        assertEquals("OpenAI is limiting this account right now (HTTP 429), so the key was not checked. It is saved.", openai(429, "").sentence)
        assertEquals(
            "Gemini answered HTTP 503 (UNAVAILABLE), so this check could not tell whether the key works. It is saved.",
            gemini(503, """{"error": {"status": "UNAVAILABLE"}}""").sentence
        )
        assertEquals("OpenAI answered HTTP 403, so this check could not tell whether the key works. It is saved.", openai(403, "{}").sentence)
    }

    @Test
    fun `no reply, a timeout and a reply that is too large each have their own sentence and none counts as a refusal`() {
        assertEquals(
            "Gemini could not be reached, so the key was not checked. It is saved. Check the internet connection.",
            check { _, _ -> KeyReply(0) }.sentence
        )
        assertEquals(KeyCheckOutcome.UNANSWERED, check { _, _ -> KeyReply(0) }.outcome)
        assertEquals(
            "OpenAI did not answer in 10 s, so the key was not checked. It is saved.",
            check(ProviderKey.OPENAI) { _, _ -> throw SocketTimeoutException("request timed out") }.sentence
        )
        assertEquals(
            "Gemini answered in a form Proofset does not read, so the key was not checked. It is saved.",
            check { _, _ -> throw ImageGenerationException("Gemini sent a reply of more than 256 KB, which is not read") }.sentence
        )
        assertEquals(
            "Gemini could not be reached, so the key was not checked. It is saved. Check the internet connection.",
            check { _, _ -> throw IllegalStateException("boom $KEY_ONE") }.sentence
        )
    }

    @Test
    fun `a provider that does not answer within the time is a timeout sentence and does not hold the check open`() {
        // The hard bound is withTimeoutOrNull over the 10 s of KEY_CHECK_TIMEOUT; this probe waits for ever, so the
        // test takes those 10 s.
        val view = check { _, _ -> awaitCancellation() }
        assertEquals(KeyCheckOutcome.UNANSWERED, view.outcome)
        assertEquals("Gemini did not answer in 10 s, so the key was not checked. It is saved.", view.sentence)
    }

    @Test
    fun `a refusal that echoes the key whole, masked or as its last characters shows none of it, and no link`() {
        val echoes = listOf(
            """{"error": {"message": "Incorrect API key provided: $KEY_ONE. See $link", "code": "invalid_api_key"}}""",
            """{"error": {"message": "Incorrect API key provided: test-key****one-test-key-one. You can find your API key at $link.", "code": "invalid_api_key"}}""",
            """{"error": {"message": "key ending in ...key-one", "code": "$KEY_ONE"}}""",
            """{"error": {"message": "x", "status": "$link", "details": [{"reason": "${KEY_ONE.replace("-", "_")}"}]}}"""
        )

        for (body in echoes) {
            for (key in ProviderKey.entries) {
                val view = check(key, listOf(KEY_ONE)) { _, _ -> probeOf(key, HttpReply(401, body)) }
                assertNoPiece(view.sentence, "the check sentence", KEY_ONE)
                assertFalse(
                    view.sentence.contains("http") || view.sentence.contains("example.invalid"),
                    "no link: ${view.sentence}"
                )
                assertEquals(KeyCheckOutcome.REFUSED, view.outcome)
            }
        }
    }

    @Test
    fun `a code word that is not letters and underscores only is left out, and one of a held key is removed`() {
        assertEquals(
            "Gemini refused this key. It is saved: replace it or remove it.",
            gemini(401, """{"error": {"status": "see https://example.invalid/x"}}""").sentence
        )
        assertEquals(
            "Gemini refused this key. It is saved: replace it or remove it.",
            gemini(401, """{"error": {"status": "AB"}}""").sentence
        )
        assertEquals(
            "Gemini refused this key. It is saved: replace it or remove it.",
            gemini(401, """{"error": {"status": "${"A".repeat(41)}"}}""").sentence
        )
    }

    @Test
    fun `the answer names the version of the key that was asked about, and only the saved key is sent`() = runBlocking {
        val sent = mutableListOf<String>()
        val store = KeyStore(KeyFile(dir.resolve("settings/.env")), emptyMap(), { _, value -> sent += value; KeyReply(200, listed = true) })
        store.save(ProviderKey.GEMINI, KEY_ONE)
        assertEquals(1, checkKey(store, ProviderKey.GEMINI, store.held()).version)
        store.save(ProviderKey.GEMINI, KEY_TWO)
        assertEquals(2, checkKey(store, ProviderKey.GEMINI, store.held()).version)
        assertEquals(listOf(KEY_ONE, KEY_TWO), sent)
    }

    @Test
    fun `there is nothing to check without a key, without a usable key or without a probe`() = runBlocking {
        val none = KeyStore(KeyFile(dir.resolve("settings/.env")), emptyMap(), { _, _ -> KeyReply(200, listed = true) })
        assertEquals(
            "no_key",
            assertFailsWith<ApiException> { checkKey(none, ProviderKey.OPENAI, emptyList()) }.code
        )
        assertEquals(
            "There is no OpenAI key to check. Save one first.",
            assertFailsWith<ApiException> { checkKey(none, ProviderKey.OPENAI, emptyList()) }.message
        )
        val unusable = KeyStore(
            null,
            mapOf(ProviderKey.GEMINI.setting to "has a space in it, copied wrongly"),
            { _, _ -> KeyReply(200, listed = true) }
        )
        val e = assertFailsWith<ApiException> { checkKey(unusable, ProviderKey.GEMINI, emptyList()) }
        assertEquals("key_unusable", e.code)
        assertEquals("The Gemini key has a character a key cannot have, so it cannot be sent to check it. Replace it.", e.message)
        val noProbe = KeyStore(null, mapOf(ProviderKey.GEMINI.setting to KEY_ONE), null)
        val p = assertFailsWith<ApiException> { checkKey(noProbe, ProviderKey.GEMINI, emptyList()) }
        assertEquals("provider_unavailable", p.code)
        assertEquals("This studio was not set up to check keys.", p.message)
    }
}
