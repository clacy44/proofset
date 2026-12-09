package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.examplesFolder
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.jupiter.api.io.TempDir

/**
 * F8c: a run that names no provider chooses by the rule GET /api/providers uses (a key that can be sent), not by a
 * non-blank key.
 */
class ProviderChoiceTest {
    @TempDir
    lateinit var dir: Path

    private fun app(vararg settings: Pair<String, String>) = StudioApp(
        StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, examplesFolder),
        mapOf(*settings)
    )

    @Test
    fun `with no provider named the run takes the first one the providers list calls available, else the placeholder`() {
        // A key with a space is non-blank and not usable: the list says Gemini is not available, so the run does not
        // pick it.
        val spaced = app("GEMINI_API_KEY" to "a key with spaces")
        assertEquals(false, spaced.providerService.providers().first { it.id == "gemini" }.available)
        assertEquals("placeholder", spaced.providerService.generatorFor(null).id)
        // Gemini's key unusable and OpenAI's usable: OpenAI.
        val second = app("GEMINI_API_KEY" to "a key with spaces", "OPENAI_API_KEY" to "sk-made-up-key-for-a-test")
        assertEquals("openai", second.providerService.generatorFor(null).id)
        // Both usable: Gemini first, as the list orders them.
        val both = app(
            "GEMINI_API_KEY" to "AIza-made-up-key-for-a-test",
            "OPENAI_API_KEY" to "sk-made-up-key-for-a-test"
        )
        assertEquals("gemini", both.providerService.generatorFor(null).id)
        assertEquals("placeholder", app().providerService.generatorFor(null).id)
    }
}
