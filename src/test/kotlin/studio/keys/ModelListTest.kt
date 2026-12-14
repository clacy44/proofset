package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.pipeline.generate.KeyReply
import io.github.clacy44.creative.pipeline.generate.ListedModel
import io.github.clacy44.creative.pipeline.generate.ModelListing
import java.net.SocketTimeoutException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.runBlocking

private val GENERATES = listOf("generateContent")

class ModelListTest {
    private fun fits(setting: ModelSetting, vararg models: ListedModel) = models.map { setting.fits(it) }

    @Test
    fun `a Gemini language model must name generateContent and must not say it cannot think`() {
        val models = arrayOf(
            ListedModel("none"),
            ListedModel("other", listOf("embedContent"), thinking = true),
            ListedModel("silent", GENERATES),
            ListedModel("thinks", GENERATES, thinking = true),
            ListedModel("cannot", GENERATES, thinking = false),
            ListedModel("many", listOf("embedContent", "generateContent"), thinking = true)
        )

        assertEquals(listOf(false, false, true, true, false, true), fits(ModelSetting.GEMINI_LANGUAGE, *models))
    }

    @Test
    fun `a Gemini picture model must name generateContent and nothing else is asked of it`() {
        val models = arrayOf(
            ListedModel("none"),
            ListedModel("other", listOf("embedContent")),
            ListedModel("silent", GENERATES),
            ListedModel("cannot", GENERATES, thinking = false)
        )

        assertEquals(listOf(false, false, true, true), fits(ModelSetting.GEMINI_PICTURE, *models))
    }

    @Test
    fun `an OpenAI model of any name fits both OpenAI model settings, and no setting that is not a model name fits one`() {
        val models = arrayOf(
            ListedModel("text-embedding-made-up"),
            ListedModel("speech-made-up", thinking = false),
            ListedModel("gpt-made-up", GENERATES)
        )

        for (setting in listOf(ModelSetting.OPENAI_LANGUAGE, ModelSetting.OPENAI_PICTURE))
            assertEquals(listOf(true, true, true), fits(setting, *models), setting.setting)

        for (setting in ModelSetting.entries.filterNot { it.isModel() })
            assertEquals(listOf(false, false, false), fits(setting, *models), setting.setting)
    }

    @Test
    fun `the names offered are those a save would take, without duplicates, in plain string order`() {
        val models = listOf("gemini-10", "gemini-1.5", "b", "a", "a", "Bad Name", KEY_ONE, "x".repeat(65), "with space", "gemini-1.5")
            .map { ListedModel(it, GENERATES) }

        val offered = ModelSetting.GEMINI_PICTURE.choicesFrom(models, listOf(KEY_ONE))

        assertEquals(listOf("a", "b", "gemini-1.5", "gemini-10"), offered)

        val piece = listOf(ListedModel(KEY_ONE.take(12), GENERATES))

        assertEquals(emptyList(), ModelSetting.GEMINI_PICTURE.choicesFrom(piece, listOf(KEY_ONE)))
    }

    private val models = listOf(ListedModel("model-test-a"))
    private var clock = 0L
    private val asked = mutableListOf<Pair<ProviderKey, String>>()
    private var answer: suspend () -> ModelListing = { ModelListing(KeyReply(200, listed = true), models) }
    private val lists = ModelLists({ key, value ->
        asked += key to value
        answer()
    }, { clock })

    private fun listing(version: Int = 1, refresh: Boolean = false, key: ProviderKey = ProviderKey.GEMINI) =
        runBlocking { lists.listing(key, KEY_ONE, version, refresh) }

    @Test
    fun `a list is kept for five minutes, and a request to refresh, the time, or a new key asks again`() {
        assertTrue(listing().asked)
        assertEquals(listOf(ProviderKey.GEMINI to KEY_ONE), asked)

        clock += MODEL_LIST_TTL.inWholeMilliseconds - 1

        val kept = listing()

        assertFalse(kept.asked)
        assertEquals(1, asked.size, "the lister was not called again")
        assertEquals(listOf("model-test-a"), kept.listing.models.map { it.name })
        assertEquals(200, kept.listing.reply.status)

        assertTrue(listing(refresh = true).asked)
        assertEquals(2, asked.size)

        assertFalse(listing().asked, "a refresh keeps its own answer")

        clock += 5.minutes.inWholeMilliseconds

        assertTrue(listing().asked)
        assertEquals(3, asked.size)

        assertTrue(listing(version = 2).asked, "a new key version is never answered from the old list")
        assertEquals(4, asked.size)
    }

    @Test
    fun `each provider has its own list`() {
        assertTrue(listing(key = ProviderKey.GEMINI).asked)
        assertTrue(listing(key = ProviderKey.OPENAI).asked)
        assertFalse(listing(key = ProviderKey.GEMINI).asked)
        assertFalse(listing(key = ProviderKey.OPENAI).asked)
    }

    @Test
    fun `a failed listing is never kept, whether it is a status or a throw, and the next request asks again`() {
        answer = { ModelListing(KeyReply(503)) }

        assertTrue(listing().asked)
        assertTrue(listing().asked)

        answer = { throw SocketTimeoutException() }

        assertFailsWith<SocketTimeoutException> { listing() }
        assertFailsWith<SocketTimeoutException> { listing() }
        assertEquals(4, asked.size)

        answer = { ModelListing(KeyReply(200, listed = true), models) }

        assertTrue(listing().asked)
        assertFalse(listing().asked)
    }

    @Test
    fun `a refusal of the key removes the list kept for it, so that no later request is answered from it`() {
        for (status in listOf(401, 403)) {
            clock = 0
            answer = { ModelListing(KeyReply(200, listed = true), models) }

            assertTrue(listing(version = status).asked)
            assertFalse(listing(version = status).asked, "control: the list is kept")

            answer = { ModelListing(KeyReply(status)) }

            assertTrue(listing(version = status, refresh = true).asked)

            answer = { ModelListing(KeyReply(200, listed = true), models) }

            assertTrue(listing(version = status).asked, "the list kept before the refusal is gone, so $status is asked again")
        }
    }

    @Test
    fun `a failure that is no refusal of the key keeps the list asked for earlier`() {
        assertTrue(listing().asked)

        answer = { ModelListing(KeyReply(503)) }

        assertTrue(listing(refresh = true).asked)
        assertFalse(listing().asked, "an unwell provider does not take away a list that was read")
    }
}
