package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.pipeline.generate.GeneratorName
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.examplesFolder
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import org.junit.jupiter.api.io.TempDir

private const val GEMINI_PICTURE_KEY = "gemini-key-for-a-test-4711"

private const val OPENAI_PICTURE_KEY = "openai-key-for-a-test-4712"

/** The picture models at the point of use: a name that cannot be sent is never sent, and what is listed is what is used. */
class PictureModelUseTest {
    @TempDir
    lateinit var dir: Path

    private val keys = mapOf("GEMINI_API_KEY" to GEMINI_PICTURE_KEY, "OPENAI_API_KEY" to OPENAI_PICTURE_KEY)

    private fun app(vararg settings: Pair<String, String>) = StudioApp(
        StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, examplesFolder),
        keys + mapOf(*settings)
    )

    private fun sentenceOf(setting: String) =
        "The setting $setting is not a model name: use lower-case letters, digits, dots and hyphens, 64 characters at most."

    private fun refusal(block: () -> Unit): ApiException {
        val failure = assertFailsWith<ApiException> { block() }
        assertEquals("provider_unavailable", failure.code)

        return failure
    }

    private val cases = listOf(
        Triple(GeneratorName.GEMINI, "GEMINI_IMAGE_MODEL", 0),
        Triple(GeneratorName.OPENAI, "OPENAI_IMAGE_MODEL", 1)
    )

    @Test
    fun `a picture model that is not a model name is refused where the generator is made, for both providers`() {
        for ((provider, setting, index) in cases) {
            for (name in listOf("Not A Model", "x".repeat(65), "-leading-hyphen", "has/slash")) {
                val service = app(setting to name).providerService
                val refused = refusal { service.generatorFor(provider) }

                assertEquals(sentenceOf(setting), refused.message, "$setting")
                assertNull(service.providers()[index].model, "$setting is not listed as a model")
            }
        }
    }

    @Test
    fun `a picture model that is a held key or a piece of one is refused, and no sentence holds it`() {
        for ((provider, setting, index) in cases) {
            val key = keys.getValue(if (provider == GeneratorName.GEMINI) "GEMINI_API_KEY" else "OPENAI_API_KEY")

            for (name in listOf(key, key.substring(2, 14))) {
                val service = app(setting to name).providerService
                val refused = refusal { service.generatorFor(provider) }

                assertEquals(sentenceOf(setting), refused.message, "$setting")
                assertNull(service.providers()[index].model, "$setting is not listed")
            }
        }
    }

    @Test
    fun `with no provider named, the first one with a key is asked for its picture model and refused for a name that cannot be sent`() {
        val service = app("GEMINI_IMAGE_MODEL" to "Not A Model").providerService

        assertEquals(sentenceOf("GEMINI_IMAGE_MODEL"), refusal { service.generatorFor(null) }.message)
    }

    @Test
    fun `a picture model that can be sent is the one listed, shown in Settings and used by the next picture call`() {
        for ((provider, setting, index) in cases) {
            val studio = app(setting to " picture-model-9 ")
            val service = studio.providerService

            assertEquals("picture-model-9", service.generatorFor(provider).model)
            assertEquals("picture-model-9", service.providers()[index].model)
            assertEquals("picture-model-9", effectiveOf(service, modelSettingOf(setting)!!))
        }
    }

    @Test
    fun `with no picture model set, the default is listed and used`() {
        val service = app().providerService

        assertEquals(service.providers()[0].model, service.generatorFor(GeneratorName.GEMINI).model)
        assertEquals(service.providers()[1].model, service.generatorFor(GeneratorName.OPENAI).model)
    }
}
