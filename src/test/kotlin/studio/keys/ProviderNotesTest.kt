package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.run.providers
import io.github.clacy44.creative.studio.testApp
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.jupiter.api.io.TempDir

class ProviderNotesTest {
    @TempDir
    lateinit var dir: Path

    private fun notes(app: StudioApp) = providers(app).associate { it.id to it.note }

    @Test
    fun `a studio with a key store points at Settings, and one without keeps the sentences that are true for it`() {
        val with = keyedStudio(dir.resolve("a")).app
        assertEquals("Not available: add a Gemini key in Settings.", notes(with)["gemini"])
        assertEquals("Not available: add an OpenAI key in Settings.", notes(with)["openai"])
        val without = testApp(dir.resolve("b"))
        assertEquals(
            "Not available: set GEMINI_API_KEY in the .env file and restart the studio.",
            notes(without)["gemini"]
        )
        assertEquals(
            "Not available: set OPENAI_API_KEY in the .env file and restart the studio.",
            notes(without)["openai"]
        )
    }

    @Test
    fun `a key that cannot be sent is worded by where it can be corrected - Settings for a saved one, the variable for an environment one, the file for a studio with no store`() {
        val spaced = "a key with a space in it, 24 chars"
        val saved = keyedStudio(
            dir.resolve("c"),
            settingsFile = settingsFileWith(dir.resolve("c/settings/.env"), "GEMINI_API_KEY=$spaced\n")
        ).app
        assertEquals(
            "Not available: the Gemini key has a character a key cannot have (a space, a curly quote or an invisible character, often from copying it). Paste it again in Settings.",
            notes(saved)["gemini"]
        )
        val environment = keyedStudio(dir.resolve("d"), environment = mapOf("OPENAI_API_KEY" to spaced)).app
        assertEquals(
            "Not available: the OpenAI key in the environment variable OPENAI_API_KEY has a character a key cannot have (a space, a curly quote or an invisible character, often from copying it). Correct the variable and restart Proofset.",
            notes(environment)["openai"]
        )
        val fixed = testApp(dir.resolve("e"), mapOf("GEMINI_API_KEY" to spaced))
        assertEquals(
            "Not available: the key in GEMINI_API_KEY contains a character a key cannot have (a space, a curly quote or an invisible character, often from copying it). Paste it again in the .env file and restart the studio.",
            notes(fixed)["gemini"]
        )
    }

    @Test
    fun `the sentence that says no picture can be made points at Settings only where there is a store`() {
        assertEquals(
            "Upload a photo, or add a provider key in Settings.",
            addKeyHint(keyedStudio(dir.resolve("f")).app)
        )
        assertEquals(
            "Upload a photo, or add a provider key and restart the studio.",
            addKeyHint(testApp(dir.resolve("g")))
        )
    }
}
