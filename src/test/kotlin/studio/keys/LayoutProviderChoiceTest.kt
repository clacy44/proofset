package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.pipeline.generate.AnswerSchema
import io.github.clacy44.creative.pipeline.generate.DesignLooker
import io.github.clacy44.creative.pipeline.generate.LayoutReply
import io.github.clacy44.creative.pipeline.generate.LayoutWriter
import io.github.clacy44.creative.pipeline.generate.LookClean
import io.github.clacy44.creative.pipeline.generate.LookResult
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import io.github.clacy44.creative.pipeline.generate.SubjectLocator
import io.github.clacy44.creative.pipeline.translate.Translator
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.examplesFolder
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

private const val GEMINI_KEY = "AIza-made-up-key-for-a-test"

private const val OPENAI_KEY = "sk-made-up-key-for-a-test"

/** Which provider writes layouts: the setting LAYOUT_PROVIDER, read as the Gemini settings are, with the studio's own factories replaced. */
class LayoutProviderChoiceTest {
    @TempDir
    lateinit var dir: Path

    /** What a factory was asked to build: the provider it stands for and the key, model and level it was given. */
    private data class Built(
        val provider: String,
        val key: String,
        val model: String,
        val thinking: String? = null
    )

    private val built = mutableListOf<Built>()

    private fun writer(provider: String, model: String, level: String) = object : LayoutWriter {
        override val id = provider
        override val model = model
        override val thinkingLevel = level

        override suspend fun write(
            system: String,
            prompt: String,
            pictures: List<PromptPicture>,
            thinking: String?,
            schema: AnswerSchema
        ): LayoutReply = error("no request is made in this test")
    }

    private fun looker(provider: String, model: String) = object : DesignLooker {
        override val id = provider
        override val model = model
        override val thinkingLevel = "low"

        override suspend fun look(pictures: List<PromptPicture>, sizes: List<String>): LookResult = LookClean()
    }

    private fun app(vararg settings: Pair<String, String>) = StudioApp(
        StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, examplesFolder),
        mapOf(*settings),
        layoutWriterFactory = { key, model, thinking ->
            built += Built("gemini", key, model, thinking)
            writer("gemini", model, thinking)
        },
        subjectLocatorFactory = { key, model, _ ->
            built += Built("gemini-locator", key, model)
            error("a locator is built by the factory of Gemini only: the test asks no more")
        },
        designLookerFactory = { key, model ->
            built += Built("gemini-looker", key, model)
            looker("gemini", model)
        },
        translatorFactory = { key, model ->
            built += Built("gemini-translator", key, model)
            error("a translator is built by the factory of Gemini only: the test asks no more")
        },
        openAiLayoutWriterFactory = { key, model, thinking ->
            built += Built("openai", key, model, thinking)
            writer("openai", model, thinking)
        },
        openAiDesignLookerFactory = { key, model ->
            built += Built("openai-looker", key, model)
            looker("openai", model)
        }
    )

    private fun refusal(block: () -> Unit): ApiException {
        val failure = assertFailsWith<ApiException> { block() }
        assertEquals("provider_unavailable", failure.code)

        return failure
    }

    @Test
    fun `with no setting, or gemini in any case, Gemini writes layouts on its own key, model and level and OpenAI's factory is not asked`() {
        for (word in listOf(null, "", "  ", "gemini", " Gemini ")) {
            built.clear()
            val settings = listOfNotNull("GEMINI_API_KEY" to GEMINI_KEY, "OPENAI_API_KEY" to OPENAI_KEY, word?.let { "LAYOUT_PROVIDER" to it })
            val service = app(*settings.toTypedArray()).providerService
            val made = service.layoutWriterFor()
            assertEquals("gemini", made.id)
            assertEquals(listOf(Built("gemini", GEMINI_KEY, "gemini-4-hydrogen", "medium")), built, "word: $word")
            assertEquals(ProviderKey.GEMINI, service.layoutProvider())
        }
    }

    @Test
    fun `openai writes layouts on the OpenAI key, with its own default model and level, and the Gemini settings are not read`() {
        for (word in listOf("openai", " OpenAI ")) {
            built.clear()
            val service = app(
                "GEMINI_API_KEY" to GEMINI_KEY,
                "OPENAI_API_KEY" to OPENAI_KEY,
                "LAYOUT_PROVIDER" to word,
                "GEMINI_LAYOUT_MODEL" to "gemini-test-1",
                "GEMINI_LAYOUT_THINKING" to "high"
            ).providerService
            val made = service.layoutWriterFor()
            assertEquals("openai", made.id)
            assertEquals(listOf(Built("openai", OPENAI_KEY, "gpt-6.2-sol", "medium")), built, "word: $word")
            assertEquals("gpt-6.2-sol", service.layoutModelId())
        }
    }

    @Test
    fun `the OpenAI model and level settings are read for openai only, and a setting of the other provider changes nothing`() {
        val openai = app(
            "OPENAI_API_KEY" to OPENAI_KEY,
            "LAYOUT_PROVIDER" to "openai",
            "OPENAI_LAYOUT_MODEL" to " gpt-6-luna ",
            "OPENAI_LAYOUT_THINKING" to "xhigh"
        ).providerService
        openai.layoutWriterFor()
        assertEquals(listOf(Built("openai", OPENAI_KEY, "gpt-6-luna", "xhigh")), built)
        built.clear()
        val gemini = app(
            "GEMINI_API_KEY" to GEMINI_KEY,
            "OPENAI_LAYOUT_MODEL" to "gpt-6-luna",
            "OPENAI_LAYOUT_THINKING" to "low"
        ).providerService
        gemini.layoutWriterFor()
        assertEquals(listOf(Built("gemini", GEMINI_KEY, "gemini-4-hydrogen", "medium")), built)
    }

    @Test
    fun `openai without an OpenAI key is refused as Gemini without a Gemini key is, with the provider's own note and no build`() {
        val noOpenAi = app("GEMINI_API_KEY" to GEMINI_KEY, "LAYOUT_PROVIDER" to "openai").providerService
        val openAiRefusal = refusal { noOpenAi.layoutWriterFor() }
        assertEquals("Not available: set OPENAI_API_KEY in the .env file and restart the studio.", openAiRefusal.message)
        assertNull(noOpenAi.layoutModelId())
        assertEquals(openAiRefusal.message, noOpenAi.layoutUnavailableNote())
        val noGemini = app("OPENAI_API_KEY" to OPENAI_KEY).providerService
        assertEquals("Not available: set GEMINI_API_KEY in the .env file and restart the studio.", refusal { noGemini.layoutWriterFor() }.message)
        assertEquals(emptyList(), built)
        val spaced = app("OPENAI_API_KEY" to "a key with spaces", "LAYOUT_PROVIDER" to "openai").providerService
        assertTrue(refusal { spaced.layoutWriterFor() }.message.orEmpty().startsWith("Not available: the key in OPENAI_API_KEY contains a character"))
    }

    @Test
    fun `a word that is not a level, a model name or a provider makes layouts unavailable with the sentence that names its setting`() {
        val level = app("OPENAI_API_KEY" to OPENAI_KEY, "LAYOUT_PROVIDER" to "openai", "OPENAI_LAYOUT_THINKING" to "minimal").providerService
        assertEquals("The setting OPENAI_LAYOUT_THINKING must be one of low, medium, high or xhigh.", refusal { level.layoutWriterFor() }.message)
        val model = app("OPENAI_API_KEY" to OPENAI_KEY, "LAYOUT_PROVIDER" to "openai", "OPENAI_LAYOUT_MODEL" to "Not A Model").providerService
        assertEquals(
            "The setting OPENAI_LAYOUT_MODEL is not a model name: use lower-case letters, digits, dots and hyphens, 64 characters at most.",
            refusal { model.layoutWriterFor() }.message
        )
        assertNull(model.layoutModelId())
        val word = app("GEMINI_API_KEY" to GEMINI_KEY, "OPENAI_API_KEY" to OPENAI_KEY, "LAYOUT_PROVIDER" to "claude").providerService
        assertNull(word.layoutProvider())
        assertEquals("The setting LAYOUT_PROVIDER must be gemini or openai.", refusal { word.layoutWriterFor() }.message)
        assertNull(word.layoutModelId())
        assertEquals(emptyList(), built)
    }

    @Test
    fun `the providers list says which provider writes layouts and with what model, on that entry only`() {
        val gemini = app("GEMINI_API_KEY" to GEMINI_KEY, "OPENAI_API_KEY" to OPENAI_KEY).providerService.providers()
        assertEquals(listOf(true, false), gemini.take(2).map { it.writesLayouts })
        assertEquals(listOf("gemini-4-hydrogen", null), gemini.take(2).map { it.layoutModel })
        val openai = app("GEMINI_API_KEY" to GEMINI_KEY, "OPENAI_API_KEY" to OPENAI_KEY, "LAYOUT_PROVIDER" to "openai").providerService.providers()
        assertEquals(listOf(false, true), openai.take(2).map { it.writesLayouts })
        assertEquals(listOf(null, "gpt-6.2-sol"), openai.take(2).map { it.layoutModel })
        val unkeyed = app("GEMINI_API_KEY" to GEMINI_KEY, "LAYOUT_PROVIDER" to "openai").providerService.providers()
        assertEquals(listOf(false, true), unkeyed.take(2).map { it.writesLayouts }, "the entry says so also when it has no key")
        assertEquals(listOf(null, null), unkeyed.take(2).map { it.layoutModel })
        assertFalse(unkeyed.last().writesLayouts)
    }

    @Test
    fun `the looker is the one of the provider that writes, on its key and model, and the setting off still means none`() {
        val openai = app("GEMINI_API_KEY" to GEMINI_KEY, "OPENAI_API_KEY" to OPENAI_KEY, "LAYOUT_PROVIDER" to "openai").providerService
        assertEquals("openai", assertNotNull(openai.designLookerFor()).id)
        assertEquals(listOf(Built("openai-looker", OPENAI_KEY, "gpt-6.2-sol")), built)
        built.clear()
        assertEquals("gemini", assertNotNull(app("GEMINI_API_KEY" to GEMINI_KEY, "OPENAI_API_KEY" to OPENAI_KEY).providerService.designLookerFor()).id)
        assertEquals(listOf(Built("gemini-looker", GEMINI_KEY, "gemini-4-hydrogen")), built)
        built.clear()
        val off = app("OPENAI_API_KEY" to OPENAI_KEY, "LAYOUT_PROVIDER" to "openai", "GEMINI_LAYOUT_LOOK" to "off").providerService
        assertNull(off.designLookerFor())
        assertNull(app("GEMINI_API_KEY" to GEMINI_KEY, "LAYOUT_PROVIDER" to "openai").providerService.designLookerFor(), "no OpenAI key, no looker")
        assertEquals(emptyList(), built)
    }

    @Test
    fun `nothing is sent to Gemini when OpenAI writes layouts - no locator - and the translator stays Gemini's, on its own model`() {
        val service = app(
            "GEMINI_API_KEY" to GEMINI_KEY,
            "OPENAI_API_KEY" to OPENAI_KEY,
            "LAYOUT_PROVIDER" to "openai",
            "GEMINI_LAYOUT_MODEL" to "gemini-test-1"
        ).providerService
        assertNull(service.subjectLocatorFor())
        assertEquals(emptyList(), built)
        runCatching { service.translatorFor() }
        assertEquals(listOf(Built("gemini-translator", GEMINI_KEY, "gemini-test-1")), built)
        val translatorRefusal = refusal { app("OPENAI_API_KEY" to OPENAI_KEY, "LAYOUT_PROVIDER" to "openai").providerService.translatorFor() }
        assertEquals("Not available: set GEMINI_API_KEY in the .env file and restart the studio.", translatorRefusal.message)
    }

    @Test
    fun `a request that names Gemini while OpenAI writes gets Gemini's writer and looker on its key, model and level, and the default stays OpenAI's`() {
        val service = app(
            "GEMINI_API_KEY" to GEMINI_KEY,
            "OPENAI_API_KEY" to OPENAI_KEY,
            "LAYOUT_PROVIDER" to "openai",
            "GEMINI_LAYOUT_MODEL" to "gemini-test-1",
            "GEMINI_LAYOUT_THINKING" to "high"
        ).providerService

        assertEquals("gemini", service.layoutWriterFor(ProviderKey.GEMINI).id)
        assertEquals(listOf(Built("gemini", GEMINI_KEY, "gemini-test-1", "high")), built)
        built.clear()
        assertEquals("gemini", assertNotNull(service.designLookerFor(ProviderKey.GEMINI)).id)
        assertEquals(listOf(Built("gemini-looker", GEMINI_KEY, "gemini-test-1")), built)
        built.clear()
        assertEquals("openai", service.layoutWriterFor().id)
        assertEquals(listOf(Built("openai", OPENAI_KEY, "gpt-6.2-sol", "medium")), built)
        assertEquals("high", service.layoutThinkingFor(ProviderKey.GEMINI))
        assertEquals("medium", service.layoutThinkingFor())
    }

    @Test
    fun `a request that names OpenAI while Gemini writes gets OpenAI's writer and looker, and no locator is asked`() {
        val service = app("GEMINI_API_KEY" to GEMINI_KEY, "OPENAI_API_KEY" to OPENAI_KEY, "OPENAI_LAYOUT_THINKING" to "low").providerService

        assertEquals("openai", service.layoutWriterFor(ProviderKey.OPENAI).id)
        assertEquals(listOf(Built("openai", OPENAI_KEY, "gpt-6.2-sol", "low")), built)
        built.clear()
        assertEquals("openai", assertNotNull(service.designLookerFor(ProviderKey.OPENAI)).id)
        assertEquals(listOf(Built("openai-looker", OPENAI_KEY, "gpt-6.2-sol")), built)
        built.clear()
        assertNull(service.subjectLocatorFor(ProviderKey.OPENAI))
        assertEquals(emptyList(), built)
    }

    @Test
    fun `a request that names a provider that cannot write is refused with that provider's own sentence and nothing is built`() {
        val noKey = app("GEMINI_API_KEY" to GEMINI_KEY).providerService
        assertEquals("Not available: set OPENAI_API_KEY in the .env file and restart the studio.", refusal { noKey.layoutWriterFor(ProviderKey.OPENAI) }.message)
        assertNull(noKey.designLookerFor(ProviderKey.OPENAI))
        val model = app("GEMINI_API_KEY" to GEMINI_KEY, "OPENAI_API_KEY" to OPENAI_KEY, "OPENAI_LAYOUT_MODEL" to "Bad").providerService
        assertEquals(
            "The setting OPENAI_LAYOUT_MODEL is not a model name: use lower-case letters, digits, dots and hyphens, 64 characters at most.",
            refusal { model.layoutWriterFor(ProviderKey.OPENAI) }.message
        )
        val level = app("GEMINI_API_KEY" to GEMINI_KEY, "OPENAI_API_KEY" to OPENAI_KEY, "OPENAI_LAYOUT_THINKING" to "minimal").providerService
        assertEquals("The setting OPENAI_LAYOUT_THINKING must be one of low, medium, high or xhigh.", refusal { level.layoutWriterFor(ProviderKey.OPENAI) }.message)
        assertNull(level.layoutThinkingFor(ProviderKey.OPENAI))
        assertEquals(emptyList(), built)
    }

    @Test
    fun `the providers list names the model each provider would write designs with, whoever writes, and none for an entry that cannot`() {
        for (writer in listOf(null, "openai")) {
            val settings = listOfNotNull("GEMINI_API_KEY" to GEMINI_KEY, "OPENAI_API_KEY" to OPENAI_KEY, writer?.let { "LAYOUT_PROVIDER" to it })
            val both = app(*settings.toTypedArray()).providerService.providers()
            assertEquals(listOf("gemini-4-hydrogen", "gpt-6.2-sol", null), both.map { it.designModel }, "writer: $writer")
        }

        val oneKey = app("GEMINI_API_KEY" to GEMINI_KEY, "LAYOUT_PROVIDER" to "openai").providerService.providers()
        assertEquals(listOf("gemini-4-hydrogen", null, null), oneKey.map { it.designModel })
        val badName = app("GEMINI_API_KEY" to GEMINI_KEY, "OPENAI_API_KEY" to OPENAI_KEY, "GEMINI_LAYOUT_MODEL" to "Not A Model").providerService.providers()
        assertEquals(listOf(null, "gpt-6.2-sol", null), badName.map { it.designModel })
        assertNull(badName.first().layoutModel, "a name that cannot be sent is no layout model either")
    }

    @Test
    fun `the providers list holds no piece of a held key, also in a model name that looks like a model`() {
        val settings = arrayOf(
            "GEMINI_API_KEY" to KEY_ONE,
            "OPENAI_API_KEY" to OPENAI_KEY,
            "OPENAI_LAYOUT_MODEL" to KEY_ONE,
            "GEMINI_LAYOUT_MODEL" to KEY_ONE.substring(0, 12),
            "OPENAI_IMAGE_MODEL" to KEY_ONE,
            "GEMINI_IMAGE_MODEL" to KEY_ONE.substring(4, 16)
        )

        for (writer in listOf(null, "openai")) {
            val chosen = listOfNotNull(*settings, writer?.let { "LAYOUT_PROVIDER" to it })
            val listed = app(*chosen.toTypedArray()).providerService.providers()
            val shown = listed.joinToString(" ") { "${it.model} ${it.designModel} ${it.layoutModel}" }

            assertNoPiece(shown, "the providers list (writer: $writer)", KEY_ONE)
            assertEquals(listOf(null, null, null), listed.map { it.designModel }, "writer: $writer")
            assertEquals(listOf(null, null, null), listed.map { it.layoutModel }, "writer: $writer")
            assertEquals(listOf(null, null, null), listed.map { it.model }, "the picture model, writer: $writer")
        }

        val ordinary = app("GEMINI_API_KEY" to KEY_ONE, "OPENAI_API_KEY" to OPENAI_KEY, "GEMINI_IMAGE_MODEL" to "gemini-pic-9")
        assertEquals(listOf("gemini-pic-9", "gpt-image-2.5-sunburst", null), ordinary.providerService.providers().map { it.model })
    }
}
