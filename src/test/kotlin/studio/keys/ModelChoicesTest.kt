package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.KeyReply
import io.github.clacy44.creative.pipeline.generate.ListedModel
import io.github.clacy44.creative.pipeline.generate.ModelListing
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.keys.model.ModelChoicesRequest
import io.github.clacy44.creative.studio.keys.model.ModelChoicesView
import io.github.clacy44.creative.studio.keys.model.ModelListOutcome
import io.github.clacy44.creative.studio.studioJson
import java.net.SocketTimeoutException
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

private const val ONLY = "so only the default and the model in use are listed"

class ModelChoicesTest {
    @TempDir
    lateinit var dir: Path

    private val logs = CapturedLogs()

    @AfterTest
    fun detachLogs() = logs.detach()

    private fun studio(text: String = "GEMINI_API_KEY=$KEY_ONE\nOPENAI_API_KEY=$KEY_TWO\n") =
        keyedStudio(dir, settingsFile = settingsFileWith(dir.resolve("settings").resolve(".env"), text))

    private fun choices(
        studio: KeyedStudio,
        setting: String,
        refresh: Boolean = false,
        lister: suspend (ProviderKey, String) -> ModelListing
    ): ModelChoicesView {
        var view: ModelChoicesView? = null
        val secrets = studio.app.providerService.secretValues()

        runTest { view = modelChoices(studio.store, ModelLists(lister), ModelChoicesRequest(setting, refresh), secrets) }

        return checkNotNull(view)
    }

    private fun answering(reply: KeyReply, models: List<ListedModel> = emptyList()): suspend (ProviderKey, String) -> ModelListing =
        { _, _ -> ModelListing(reply, models) }

    @Test
    fun `a listing is the names that fit, sorted, with no sentence, and the lister got the saved key of the setting's provider`() {
        val asked = mutableListOf<Pair<ProviderKey, String>>()
        val models = listOf(
            ListedModel("model-test-b", listOf("generateContent"), thinking = true),
            ListedModel("model-test-a", listOf("generateContent")),
            ListedModel("model-test-embed", listOf("embedContent")),
            ListedModel("model-test-quiet", listOf("generateContent"), thinking = false),
            ListedModel("Bad Name", listOf("generateContent")),
            ListedModel(KEY_ONE, listOf("generateContent"))
        )

        val view = choices(studio(), "GEMINI_LAYOUT_MODEL") { key, value ->
            asked += key to value
            ModelListing(KeyReply(200, listed = true), models)
        }

        assertEquals(ModelListOutcome.LISTED, view.outcome)
        assertEquals(listOf("model-test-a", "model-test-b"), view.models)
        assertNull(view.sentence)
        assertEquals("GEMINI_LAYOUT_MODEL", view.setting)
        assertEquals("gemini", view.provider)
        assertEquals(listOf(ProviderKey.GEMINI to KEY_ONE), asked)
        assertNoPiece(studioJson.encodeToString(view), "the answer", KEY_ONE, KEY_TWO)
        assertTrue(logs.messages.contains("Listed the Gemini models: listed (6 listed)."), logs.messages.toString())
        assertFalse(logs.text.contains("model-test"), "no model name is logged")
        assertNoPiece(logs.text, "the log", KEY_ONE, KEY_TWO)

        val picture = choices(studio(), "GEMINI_IMAGE_MODEL") { _, _ -> ModelListing(KeyReply(200, listed = true), models) }

        assertEquals(listOf("model-test-a", "model-test-b", "model-test-quiet"), picture.models)
    }

    @Test
    fun `a list in which no model fits, or which is empty, is listed with its own sentence`() {
        val embedding = answering(KeyReply(200, listed = true), listOf(ListedModel("model-test-embed", listOf("embedContent"))))

        for (lister in listOf(embedding, answering(KeyReply(200, listed = true)))) {
            val view = choices(studio(), "GEMINI_LAYOUT_MODEL", lister = lister)

            assertEquals(ModelListOutcome.LISTED, view.outcome)
            assertEquals(emptyList(), view.models)
            assertEquals("Gemini lists no model that fits here.", view.sentence)
        }


        val openAi = choices(studio(), "OPENAI_IMAGE_MODEL", lister = answering(KeyReply(200, listed = true)))

        assertEquals("OpenAI lists no model that fits here.", openAi.sentence)
    }

    @Test
    fun `each answer that is not a list has its own sentence and outcome, word for word`() {
        val refusedGemini = "Gemini refused the saved key, $ONLY. Check the key in Provider keys."
        val gemini = "Gemini"
        val cases = listOf(
            Triple(KeyReply(401), "GEMINI_LAYOUT_MODEL", refusedGemini),
            Triple(KeyReply(403), "GEMINI_IMAGE_MODEL", refusedGemini),
            Triple(KeyReply(400, "INVALID_ARGUMENT"), "GEMINI_LAYOUT_MODEL", refusedGemini),
            Triple(KeyReply(401), "OPENAI_LAYOUT_MODEL", "OpenAI refused the saved key, $ONLY. Check the key in Provider keys."),
            Triple(KeyReply(429), "GEMINI_LAYOUT_MODEL", "Gemini is limiting this account right now (HTTP 429), $ONLY. Try again in a minute."),
            Triple(KeyReply(0), "GEMINI_LAYOUT_MODEL", "$gemini could not be reached, $ONLY. Check the internet connection."),
            Triple(KeyReply(503), "GEMINI_LAYOUT_MODEL", "$gemini answered HTTP 503, $ONLY."),
            Triple(KeyReply(400, "OTHER_WORD"), "GEMINI_LAYOUT_MODEL", "$gemini answered HTTP 400, $ONLY."),
            Triple(KeyReply(403), "OPENAI_IMAGE_MODEL", "OpenAI answered HTTP 403, $ONLY.")
        )

        for ((reply, setting, sentence) in cases) {
            val view = choices(studio(), setting, lister = answering(reply, listOf(ListedModel("model-test-a", listOf("generateContent")))))

            assertEquals(ModelListOutcome.UNANSWERED, view.outcome, sentence)
            assertEquals(sentence, view.sentence)
            assertEquals(emptyList(), view.models, "a refused listing offers nothing")
        }

        assertTrue(logs.messages.contains("Listed the Gemini models: unanswered (HTTP 401)."), logs.messages.toString())
        assertTrue(logs.messages.contains("Listed the OpenAI models: unanswered (HTTP 403)."), logs.messages.toString())
    }

    @Test
    fun `a lister that times out, never answers, cannot be read, or fails is an unanswered list with its own sentence and no key anywhere`() {
        val timedOut = "Gemini did not answer in 10 s, $ONLY."

        assertEquals(timedOut, choices(studio(), "GEMINI_LAYOUT_MODEL") { _, _ -> throw SocketTimeoutException("slow $KEY_ONE") }.sentence)
        assertEquals(timedOut, choices(studio(), "GEMINI_LAYOUT_MODEL") { _, _ -> awaitCancellation() }.sentence)

        val unreadable = choices(studio(), "GEMINI_IMAGE_MODEL") { _, _ -> throw ImageGenerationException("a reply that was too large") }

        assertEquals("Gemini answered in a form Proofset does not read, $ONLY.", unreadable.sentence)

        val failed = choices(studio(), "GEMINI_IMAGE_MODEL") { _, _ -> error("broken with $KEY_ONE") }

        assertEquals("Gemini could not be reached, $ONLY. Check the internet connection.", failed.sentence)
        assertEquals(ModelListOutcome.UNANSWERED, failed.outcome)
        assertTrue(logs.messages.contains("Listing the Gemini models failed with IllegalStateException."), logs.messages.toString())
        assertTrue(logs.messages.contains("Listed the Gemini models: unanswered."), logs.messages.toString())
        assertNoPiece(logs.text, "the log", KEY_ONE)
    }

    @Test
    fun `every refusal has its status, code and sentence, and asks no provider`() {
        fun refusal(setting: String, text: String = "GEMINI_API_KEY=$KEY_ONE\nOPENAI_API_KEY=$KEY_TWO\n"): ApiException =
            assertFailsWith<ApiException> { choices(studio(text), setting) { _, _ -> error("a refused request asks no provider") } }

        for (name in listOf("GEMINI_LAYOUT_THINKING", "LAYOUT_PROVIDER", "GEMINI_API_KEY", "NOT_A_SETTING")) {
            val notModel = refusal(name)

            assertEquals("Only a model name has a list.", notModel.message)
            assertEquals(400, notModel.status.value)
        }

        val noKey = refusal("GEMINI_LAYOUT_MODEL", "OPENAI_API_KEY=$KEY_TWO\n")

        assertEquals("no_key", noKey.code)
        assertEquals(409, noKey.status.value)
        assertEquals("There is no Gemini key to ask with. Save one in Provider keys.", noKey.message)

        val unusable = refusal("GEMINI_LAYOUT_MODEL", "GEMINI_API_KEY=has a space in it key\n")

        assertEquals("key_unusable", unusable.code)
        assertEquals("The Gemini key has a character a key cannot have, so it cannot be sent. Replace it.", unusable.message)

        val studio = studio()
        val noLister = assertFailsWith<ApiException> {
            runTest { modelChoices(studio.store, null, ModelChoicesRequest("GEMINI_LAYOUT_MODEL"), emptyList()) }
        }

        assertEquals("provider_unavailable", noLister.code)
        assertEquals("This studio was not set up to list models.", noLister.message)
    }
}
