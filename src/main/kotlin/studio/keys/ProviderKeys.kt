package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.pipeline.generate.GEMINI_KEY_SETTING
import io.github.clacy44.creative.pipeline.generate.OPENAI_KEY_SETTING
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.model.KeySource
import io.github.clacy44.creative.studio.run.usableKey
import java.nio.file.Files
import java.nio.file.Path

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

private const val UNUSABLE_CHARACTER = "has a character a key cannot have (a space, a curly quote or an invisible character, often from copying it)"

/** Why [value] cannot be saved as a key, in a sentence that never quotes it; null when it can. */
fun keyProblem(value: String): String? = when {
    value.isBlank() -> "Paste the key first."
    value.any { it.code !in 0x21..0x7E || it == '"' || it == '\'' } ->
        "A key has no spaces, quotes or invisible characters, but this one has one, often from copying it. Paste it again."
    value.length !in MIN_KEY_LENGTH..MAX_KEY_LENGTH -> "A key is $MIN_KEY_LENGTH to $MAX_KEY_LENGTH characters long, but this one has ${value.length}."
    else -> null
}

/** The label of this provider with the article that goes before it: "an OpenAI", "a Gemini". */
private fun ProviderKey.withArticle() = (if (this == ProviderKey.OPENAI) "an " else "a ") + label

/**
 * The providers note of a provider with no key: it points at Settings when the studio has a key store, else at the .env
 * file, as it always did.
 */
fun notSetNote(app: StudioApp, key: ProviderKey): String =
    if (app.keyStore != null) "Not available: add ${key.withArticle()} key in Settings." else "Not available: set ${key.setting} in the .env file and restart the studio."

/** The providers note of a provider whose key cannot be sent in a header; it says where the key is to be corrected. */
fun unusableNote(app: StudioApp, key: ProviderKey): String {
    val store = app.keyStore
        ?: return "Not available: the key in ${key.setting} contains a character a key cannot have (a space, a curly quote or an invisible character, often from copying it). Paste it again in the .env file and restart the studio."
    return if (store.source(key) == KeySource.ENVIRONMENT) {
        "Not available: the ${key.label} key in the environment variable ${key.setting} $UNUSABLE_CHARACTER. Correct the variable and restart Proofset."
    } else {
        "Not available: the ${key.label} key $UNUSABLE_CHARACTER. Paste it again in Settings."
    }
}

/**
 * The end of the sentence that says no picture can be made: what to do about it, in Settings when the studio has a key
 * store.
 */
fun addKeyHint(app: StudioApp): String =
    if (app.keyStore != null) "Upload a photo, or add a provider key in Settings." else "Upload a photo, or add a provider key and restart the studio."

/**
 * The usable key of [key] in [settings], or 409 provider_unavailable worded as the providers list words it; the one
 * read a build makes of a key.
 */
internal fun StudioApp.keyIn(settings: Map<String, String>, key: ProviderKey): String {
    val value = settings[key.setting]
    if (value == null || !usableKey(value)) throw conflict("provider_unavailable", if (value.isNullOrBlank()) notSetNote(this, key) else unusableNote(this, key))
    return value
}

/**
 * The key of [key] in the current settings, or 409 provider_unavailable worded as the providers list words it: a key
 * removed after its check is a refusal, never a 500.
 */
fun StudioApp.keyNow(key: ProviderKey): String = keyIn(settingsNow(), key)

/** Why the studio cannot change keys: a [code] for the client and the [sentence] of it. */
class KeyLock(
    val code: String,
    val sentence: String
)

/**
 * The reason the settings file cannot be changed by this studio, or null when it can: no store, or a file inside a
 * folder the studio stores, serves, levels, exports or starts from.
 */
fun keyLockOf(app: StudioApp): KeyLock? {
    val file = app.keyStore?.file ?: return KeyLock("keys_fixed", KEYS_FIXED_SENTENCE)
    val unsafe = listOfNotNull(app.workspace.root, app.config.workspace, app.config.examples, app.config.web).any { folder -> isInside(file.path, folder) }
    return if (unsafe) KeyLock("settings_file_unsafe", SETTINGS_FILE_UNSAFE_SENTENCE) else null
}

/**
 * True when [path] is [folder] or lies under it, by the written paths and by the real ones (so a link or a short name
 * cannot hide it).
 */
private fun isInside(path: Path, folder: Path): Boolean =
    path.toAbsolutePath().normalize().startsWith(folder.toAbsolutePath().normalize()) || realPathOf(path).startsWith(realPathOf(folder))

/**
 * [path] made real as far as it exists: the first folder above it that exists is resolved, and the names below are put
 * back.
 */
private fun realPathOf(path: Path): Path {
    var existing: Path? = path.toAbsolutePath().normalize()
    val below = ArrayDeque<Path>()
    while (existing != null && !Files.exists(existing)) {
        existing.fileName?.let { below.addFirst(it) }
        existing = existing.parent
    }
    val real = existing?.let { runCatching { it.toRealPath() }.getOrNull() } ?: return path.toAbsolutePath().normalize()
    return below.fold(real) { resolved, name -> resolved.resolve(name) }
}
