package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.studio.keys.model.KeySource
import io.github.clacy44.creative.studio.keys.model.ModelSettingView
import io.github.clacy44.creative.studio.studioJson
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class ModelSettingTest {
    @TempDir
    lateinit var dir: Path

    private val noSecrets = emptyList<String>()

    private fun viewsOf(text: String? = null, environment: Map<String, String> = emptyMap()): Map<String, ModelSettingView> {
        val settings = dir.resolve("settings").resolve(".env")

        if (text != null)
            settingsFileWith(settings, text)

        val studio = keyedStudio(dir, environment, settings)

        return modelSettingsView(studio.app, null).settings.associateBy { it.setting }
    }

    @Test
    fun `with nothing set the eight settings come in the order of the entries, each from nowhere and in effect as its default`() {
        val view = modelSettingsView(keyedStudio(dir).app, null)

        assertEquals(ModelSetting.entries.map { it.setting }, view.settings.map { it.setting })
        assertEquals(8, view.settings.size)
        assertNull(view.lockedReason)

        for ((setting, shown) in ModelSetting.entries.zip(view.settings)) {
            assertEquals(KeySource.NONE, shown.source, setting.setting)
            assertEquals(setting.default, shown.effective, setting.setting)
            assertNull(shown.value, setting.setting)
            assertNull(shown.problem, setting.setting)
            assertTrue(shown.editable, setting.setting)
            assertFalse(shown.listable, setting.setting)
            assertEquals(setting.provider?.id, shown.provider, setting.setting)
            assertEquals(setting.choices, shown.choices, setting.setting)
        }
    }

    @Test
    fun `a provider written with spaces and capitals is shown and in effect as the word the reader reads`() {
        val shown = viewsOf("LAYOUT_PROVIDER=\" OpenAI \"\nGEMINI_LAYOUT_LOOK=Record\n").getValue("LAYOUT_PROVIDER")

        assertEquals("openai", shown.value)
        assertEquals("openai", shown.effective)
        assertEquals(KeySource.FILE, shown.source)
        assertNull(shown.problem)
    }

    @Test
    fun `a look that is not a mode has no value, is in effect as off and says why`() {
        val shown = viewsOf("GEMINI_LAYOUT_LOOK=maybe\n").getValue("GEMINI_LAYOUT_LOOK")

        assertNull(shown.value)
        assertEquals("off", shown.effective)
        assertEquals(ModelSetting.LOOK.readProblem(), shown.problem)
        assertEquals("GEMINI_LAYOUT_LOOK is set to a word that is not on, record or off, so no look is made.", shown.problem)
        assertEquals(KeySource.FILE, shown.source)
    }

    @Test
    fun `a thinking effort that is not a level has no value and none in effect, and says why`() {
        val shown = viewsOf("GEMINI_LAYOUT_THINKING=extreme\n").getValue("GEMINI_LAYOUT_THINKING")

        assertNull(shown.value)
        assertNull(shown.effective)
        assertEquals(
            "GEMINI_LAYOUT_THINKING is set to a word that is not low, medium, high or xhigh, so Gemini cannot write designs until an effort is chosen here.",
            shown.problem
        )
    }

    @Test
    fun `a model name with a capital has no value and none in effect, and says why`() {
        val shown = viewsOf("OPENAI_LAYOUT_MODEL=GPT-6\n").getValue("OPENAI_LAYOUT_MODEL")

        assertNull(shown.value)
        assertNull(shown.effective)
        assertEquals(
            "OPENAI_LAYOUT_MODEL is set to something that is not a model name, so this model is not asked until the name is replaced or reset.",
            shown.problem
        )
    }

    @Test
    fun `a picture model that cannot be sent is not quoted and its problem says it is not used`() {
        val shown = viewsOf("GEMINI_IMAGE_MODEL=Some Model\n").getValue("GEMINI_IMAGE_MODEL")

        assertNull(shown.value)
        assertNull(shown.effective)
        assertEquals(
            "GEMINI_IMAGE_MODEL is set to something that is not a model name, so this picture model is not used until the name is replaced or reset.",
            shown.problem
        )
    }

    @Test
    fun `a model name that is a held key is never shown, whatever the field`() {
        val view = modelSettingsView(
            keyedStudio(
                dir,
                settingsFile = settingsFileWith(
                    dir.resolve("settings").resolve(".env"),
                    "GEMINI_API_KEY=$KEY_ONE\nGEMINI_LAYOUT_MODEL=$KEY_ONE\nGEMINI_IMAGE_MODEL=$KEY_ONE\n"
                )
            ).app,
            null
        )
        val text = studioJson.encodeToString(view)

        assertNoPiece(text, "the models view", KEY_ONE)

        val language = view.settings.first { it.setting == "GEMINI_LAYOUT_MODEL" }
        assertEquals(ModelSetting.GEMINI_LANGUAGE.readProblem(), language.problem)
        assertNull(language.value)
        assertNull(language.effective)
        assertNotNull(view.settings.first { it.setting == "GEMINI_IMAGE_MODEL" }.problem)
    }

    @Test
    fun `a setting the environment sets says so and cannot be changed, and a locked studio changes none`() {
        val studio = keyedStudio(dir, environment = mapOf("GEMINI_LAYOUT_MODEL" to "gemini-env-1"))
        val shown = modelSettingsView(studio.app, null).settings.first { it.setting == "GEMINI_LAYOUT_MODEL" }

        assertEquals(KeySource.ENVIRONMENT, shown.source)
        assertEquals("gemini-env-1", shown.value)
        assertFalse(shown.editable)

        val locked = modelSettingsView(studio.app, KeyLock("keys_fixed", KEYS_FIXED_SENTENCE))

        assertEquals(KEYS_FIXED_SENTENCE, locked.lockedReason)
        assertTrue(locked.settings.none { it.editable })
    }

    @Test
    fun `each refusal of a change has its sentence and each good value has none`() {
        val secrets = listOf(KEY_ONE)

        assertEquals(
            "A model name is lower-case letters, digits, dots and hyphens, starts with a letter or a digit, and has at most 64 characters.",
            ModelSetting.GEMINI_LANGUAGE.changeProblem("Not A Name", secrets)
        )
        assertEquals("That looks like a key, not a model name. Keys go in Provider keys.", ModelSetting.OPENAI_PICTURE.changeProblem(KEY_ONE, secrets))
        assertEquals("That looks like a key, not a model name. Keys go in Provider keys.", ModelSetting.GEMINI_PICTURE.changeProblem(KEY_ONE.take(12), secrets))
        assertEquals("The thinking effort must be low, medium, high or xhigh.", ModelSetting.GEMINI_THINKING.changeProblem("extreme", secrets))
        assertEquals("The thinking effort must be low, medium, high or xhigh.", ModelSetting.OPENAI_THINKING.changeProblem("High", secrets))
        assertEquals("Designs are written by gemini or openai.", ModelSetting.WRITER.changeProblem("placeholder", secrets))
        assertEquals("The look must be on, record or off.", ModelSetting.LOOK.changeProblem("maybe", secrets))

        assertNull(ModelSetting.GEMINI_LANGUAGE.changeProblem("gemini-test-2", secrets))
        assertNull(ModelSetting.OPENAI_PICTURE.changeProblem("gpt-image-2.5-sunburst", noSecrets))
        assertNull(ModelSetting.GEMINI_THINKING.changeProblem("xhigh", secrets))
        assertNull(ModelSetting.OPENAI_THINKING.changeProblem("low", secrets))
        assertNull(ModelSetting.WRITER.changeProblem("openai", secrets))
        assertNull(ModelSetting.LOOK.changeProblem("record", secrets))
    }

    @Test
    fun `modelSettingOf finds the eight names and nothing else`() {
        assertEquals(ModelSetting.entries, ModelSetting.entries.map { modelSettingOf(it.setting) })
        assertNull(modelSettingOf("GEMINI_LAYOUT_PICTURE"))
        assertNull(modelSettingOf("GEMINI_API_KEY"))
        assertNull(modelSettingOf("gemini_layout_model"))
    }
}
