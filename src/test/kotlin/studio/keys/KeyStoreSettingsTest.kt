package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.studio.api.ApiException
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir

class KeyStoreSettingsTest {
    @TempDir
    lateinit var dir: Path

    private val file: Path get() = dir.resolve("settings").resolve(".env")

    private fun store(text: String? = null, environment: Map<String, String> = emptyMap(), withFile: Boolean = true): KeyStore {
        if (text != null)
            settingsFileWith(file, text)

        return KeyStore(if (withFile) KeyFile(file) else null, environment, null)
    }

    private fun refusal(block: suspend () -> Unit): ApiException = assertFailsWith<ApiException> { runBlocking { block() } }

    @Test
    fun `a save puts every name in the file, keeps every other line byte for byte and makes the names current`() = runBlocking {
        val original = "# my settings\r\nGEMINI_API_KEY=$KEY_ONE\r\nOTHER = 1\r\nGEMINI_LAYOUT_MODEL=old-model\r\n"
        val store = store(original)
        val before = store.current()

        store.saveSettings(mapOf("GEMINI_LAYOUT_MODEL" to "gemini-test-2", "GEMINI_LAYOUT_THINKING" to "high"))

        assertEquals(
            "# my settings\r\nGEMINI_API_KEY=$KEY_ONE\r\nOTHER = 1\r\nGEMINI_LAYOUT_MODEL=gemini-test-2\r\nGEMINI_LAYOUT_THINKING=high\r\n",
            withContext(Dispatchers.IO) { Files.readString(file) }
        )
        assertEquals("gemini-test-2", store.current()["GEMINI_LAYOUT_MODEL"])
        assertEquals("high", store.current()["GEMINI_LAYOUT_THINKING"])
        assertEquals(KEY_ONE, store.current()["GEMINI_API_KEY"])
        assertEquals("old-model", before["GEMINI_LAYOUT_MODEL"], "the map taken before the save is not changed by it")
    }

    @Test
    fun `a null removes the line and the name from what is current`() = runBlocking {
        val store = store("A=1\nGEMINI_LAYOUT_MODEL=gemini-test-2\nGEMINI_LAYOUT_THINKING=high\n")

        store.saveSettings(mapOf("GEMINI_LAYOUT_MODEL" to null))

        assertEquals("A=1\nGEMINI_LAYOUT_THINKING=high\n", withContext(Dispatchers.IO) { Files.readString(file) })
        assertNull(store.current()["GEMINI_LAYOUT_MODEL"])
        assertEquals("high", store.current()["GEMINI_LAYOUT_THINKING"])
    }

    @Test
    fun `a name the environment sets is refused with the name in the details and the file is not touched`() {
        val store = store("A=1\nGEMINI_LAYOUT_MODEL=from-file\n", mapOf("GEMINI_LAYOUT_MODEL" to "from-environment"))
        val before = Files.readAllBytes(file)

        val refused = refusal { store.saveSettings(mapOf("GEMINI_LAYOUT_THINKING" to "high", "GEMINI_LAYOUT_MODEL" to "gemini-test-2")) }

        assertEquals("setting_from_environment", refused.code)
        assertEquals("GEMINI_LAYOUT_MODEL", refused.details!!.getValue("setting").jsonPrimitive.content)
        assertEquals(environmentSentence("GEMINI_LAYOUT_MODEL"), refused.message)
        assertContentEquals(before, Files.readAllBytes(file))
        assertEquals("from-environment", store.current()["GEMINI_LAYOUT_MODEL"])
        assertNull(store.current()["GEMINI_LAYOUT_THINKING"], "a change that was refused is not half published")
    }

    @Test
    fun `a blank variable does not hide the file and does not refuse a save`() = runBlocking {
        val store = store("GEMINI_LAYOUT_MODEL=from-file\n", mapOf("GEMINI_LAYOUT_MODEL" to "  "))

        assertFalse(store.fromEnvironment("GEMINI_LAYOUT_MODEL"))
        store.saveSettings(mapOf("GEMINI_LAYOUT_MODEL" to "gemini-test-2"))

        assertEquals("gemini-test-2", store.current()["GEMINI_LAYOUT_MODEL"])
    }

    @Test
    fun `a studio with no settings file answers keys_fixed`() {
        val store = store(withFile = false)

        assertEquals("keys_fixed", refusal { store.saveSettings(mapOf("GEMINI_LAYOUT_MODEL" to "gemini-test-2")) }.code)
        assertNull(store.current()["GEMINI_LAYOUT_MODEL"])
    }

    @Test
    fun `a provider key is not a setting this changes`() {
        val store = store("A=1\n")

        assertFailsWith<IllegalArgumentException> { runBlocking { store.saveSettings(mapOf("GEMINI_API_KEY" to KEY_ONE)) } }
        assertFailsWith<IllegalArgumentException> { runBlocking { store.saveSettings(mapOf("OPENAI_API_KEY" to null)) } }
        assertEquals("A=1\n", Files.readString(file))
    }

    @Test
    fun `a settings save does not move the version of a key and leaves the held keys as they were`() = runBlocking {
        val store = store("GEMINI_API_KEY=$KEY_ONE\n")

        store.saveSettings(mapOf("GEMINI_LAYOUT_MODEL" to "gemini-test-2"))

        assertEquals(0, store.version(ProviderKey.GEMINI))
        assertEquals(0, store.version(ProviderKey.OPENAI))
        assertEquals(listOf(KEY_ONE), store.held())
    }

    @Test
    fun `a file that cannot be written is a 500 with a fixed sentence and nothing is published`() {
        settingsFileWith(file, "A=1\n")
        val store = KeyStore(KeyFile(file) { _, _ -> throw IOException("the move failed with GEMINI_LAYOUT_MODEL=secret-looking") }, emptyMap(), null)

        val refused = refusal { store.saveSettings(mapOf("GEMINI_LAYOUT_MODEL" to "gemini-test-2")) }

        assertEquals("settings_not_saved", refused.code)
        assertEquals("The model settings could not be saved: Proofset's settings file could not be written. Nothing was changed.", refused.message)
        assertEquals("A=1\n", Files.readString(file))
        assertNull(store.current()["GEMINI_LAYOUT_MODEL"])
    }
}
