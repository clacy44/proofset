package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.pipeline.generate.GEMINI_KEY_SETTING
import io.github.clacy44.creative.pipeline.generate.OPENAI_KEY_SETTING
import io.github.clacy44.creative.studio.StudioApp

/**
 * The providers whose keys the settings can hold: [id] names one in the routes, [label] in sentences, [setting] in the
 * settings file and the environment.
 */
enum class ProviderKey(
    val id: String,
    val label: String,
    val setting: String
) {
    GEMINI("gemini", "Gemini", GEMINI_KEY_SETTING),
    OPENAI("openai", "OpenAI", OPENAI_KEY_SETTING),
}

/** The provider called [id] in a route, or null when there is none. */
fun providerKeyOf(id: String): ProviderKey? = ProviderKey.entries.firstOrNull { it.id == id }

/** The fewest characters a key saved here has. */
const val MIN_KEY_LENGTH = 20

/** The most characters a key saved here has. */
const val MAX_KEY_LENGTH = 512

/** 409 keys_fixed: the studio was built without a settings file. */
const val KEYS_FIXED_SENTENCE = "This studio was started without a settings file, so its keys cannot be changed here."

/** 409 settings_file_unsafe: the settings file lies in a folder the studio stores, serves or starts from. */
const val SETTINGS_FILE_UNSAFE_SENTENCE =
    "Keys cannot be saved here: the settings file is inside a folder the studio stores, serves or starts from. Start the studio from another folder."

/** Why [value] cannot be saved as a key, in a sentence that never quotes it; null when it can. */
fun keyProblem(value: String): String? = when {
    value.isBlank() -> "Paste the key first."
    value.any { it.code !in 0x21..0x7E || it == '"' || it == '\'' } ->
        "A key has no spaces, quotes or invisible characters, but this one has one, often from copying it. Paste it again."
    value.length !in MIN_KEY_LENGTH..MAX_KEY_LENGTH ->
        "A key is $MIN_KEY_LENGTH to $MAX_KEY_LENGTH characters long, but this one has ${value.length}."
    else -> null
}

/** Forwards to [ProviderService.addKeyHint]. */
fun addKeyHint(app: StudioApp): String = app.providerService.addKeyHint()

/** Forwards to [ProviderService.keyIn]. */
internal fun StudioApp.keyIn(settings: Map<String, String>, key: ProviderKey): String =
    providerService.keyIn(settings, key)

/** Why the studio cannot change keys: a [code] for the client and the [sentence] of it. */
class KeyLock(
    val code: String,
    val sentence: String
)

/** Forwards to [ProviderService.keyLockOf]. */
fun keyLockOf(app: StudioApp): KeyLock? = app.providerService.keyLockOf(app.workspace.root, app.config)
