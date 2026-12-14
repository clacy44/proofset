package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.pipeline.generate.DesignLooker
import io.github.clacy44.creative.pipeline.generate.GEMINI_IMAGE_MODEL_SETTING
import io.github.clacy44.creative.pipeline.generate.GEMINI_KEY_SETTING
import io.github.clacy44.creative.pipeline.generate.GeneratorName
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.LayoutWriter
import io.github.clacy44.creative.pipeline.generate.OPENAI_IMAGE_MODEL_SETTING
import io.github.clacy44.creative.pipeline.generate.OPENAI_KEY_SETTING
import io.github.clacy44.creative.pipeline.generate.SubjectLocator
import io.github.clacy44.creative.pipeline.generate.gemini.DEFAULT_GEMINI_IMAGE_MODEL
import io.github.clacy44.creative.pipeline.generate.gemini.DEFAULT_GEMINI_LAYOUT_MODEL
import io.github.clacy44.creative.pipeline.generate.gemini.DEFAULT_LAYOUT_THINKING
import io.github.clacy44.creative.pipeline.generate.gemini.LAYOUT_THINKING_LEVELS
import io.github.clacy44.creative.pipeline.generate.gemini.isModelId
import io.github.clacy44.creative.pipeline.generate.openai.DEFAULT_OPENAI_IMAGE_MODEL
import io.github.clacy44.creative.pipeline.generate.openai.DEFAULT_OPENAI_LAYOUT_MODEL
import io.github.clacy44.creative.pipeline.generate.openai.openAiLayoutWriter
import io.github.clacy44.creative.pipeline.generate.photoroom.PHOTOROOM_KEY_SETTING
import io.github.clacy44.creative.pipeline.translate.Translator
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.design.layout.LAYOUT_LOOK_SETTING
import io.github.clacy44.creative.studio.design.layout.LAYOUT_MODEL_SETTING
import io.github.clacy44.creative.studio.design.layout.LAYOUT_PICTURE_SETTING
import io.github.clacy44.creative.studio.design.layout.LAYOUT_PROVIDER_SETTING
import io.github.clacy44.creative.studio.design.layout.LAYOUT_THINKING_SETTING
import io.github.clacy44.creative.studio.design.layout.LookMode
import io.github.clacy44.creative.studio.design.layout.OPENAI_LAYOUT_MODEL_SETTING
import io.github.clacy44.creative.studio.design.layout.OPENAI_LAYOUT_THINKING_SETTING
import io.github.clacy44.creative.studio.design.layout.layoutProviderNote
import io.github.clacy44.creative.studio.design.layout.layoutThinkingNote
import io.github.clacy44.creative.studio.keys.model.KeySource
import io.github.clacy44.creative.studio.keys.model.ProviderInfo
import java.nio.file.Files
import java.nio.file.Path

private const val UNUSABLE_CHARACTER =
    "has a character a key cannot have (a space, a curly quote or an invisible character, often from copying it)"

/**
 * The provider logic of the studio: which providers can be used and how each is made, from the settings as they are
 * when it is asked. [settings] is what the studio was built with; [keyStore], when there is one, holds the current
 * ones. The factories are the seams that tests replace; the layout writer and the design looker of OpenAI are the ones
 * that the setting $LAYOUT_PROVIDER_SETTING can choose in place of Gemini's.
 */
class ProviderService(
    private val settings: Map<String, String>,
    private val keyStore: KeyStore?,
    private val generatorFactory: (GeneratorName?, Map<String, String>) -> ImageGenerator,
    private val layoutWriterFactory: (apiKey: String, model: String, thinking: String) -> LayoutWriter,
    private val subjectLocatorFactory: ((apiKey: String, model: String, holdsKey: (String) -> Boolean) -> SubjectLocator)?,
    private val designLookerFactory: ((apiKey: String, model: String) -> DesignLooker)?,
    private val translatorFactory: ((apiKey: String, model: String) -> Translator)?,
    private val openAiLayoutWriterFactory: (apiKey: String, model: String, thinking: String) -> LayoutWriter =
        ::openAiLayoutWriter,
    private val openAiDesignLookerFactory: ((apiKey: String, model: String) -> DesignLooker)? = null
) : SecretSource {

    /**
     * The image providers: whether each is usable (its key is set; the key itself is never reported), its model, and
     * what it can do. A model name that cannot be sent, or that holds a key or a piece of one, is not reported (the picture
     * model, the layout model and the design model alike): the list is sent as it is.
     */
    fun providers(): List<ProviderInfo> {
        val geminiKey = setting(GEMINI_KEY_SETTING)
        val openaiKey = setting(OPENAI_KEY_SETTING)
        val gemini = usableKey(geminiKey)
        val openai = usableKey(openaiKey)
        val secrets = secretValues()

        return listOf(
            ProviderInfo(
                id = "gemini",
                available = gemini,
                usesReference = true,
                model = pictureModel(GEMINI_IMAGE_MODEL_SETTING, DEFAULT_GEMINI_IMAGE_MODEL, secrets),
                isPlaceholder = false,
                note = when {
                    gemini -> "Ready. Can build a picture around a product reference photo."
                    isSet(geminiKey) -> unusableNote(ProviderKey.GEMINI)
                    else -> notSetNote(ProviderKey.GEMINI)
                },
                layoutModel = layoutModelFor(ProviderKey.GEMINI, gemini)?.takeIf { isShown(it, secrets) },
                writesLayouts = layoutProvider() == ProviderKey.GEMINI,
                designModel = designModelFor(ProviderKey.GEMINI, gemini)?.takeIf { isShown(it, secrets) }
            ),
            ProviderInfo(
                id = "openai",
                available = openai,
                usesReference = false,
                model = pictureModel(OPENAI_IMAGE_MODEL_SETTING, DEFAULT_OPENAI_IMAGE_MODEL, secrets),
                isPlaceholder = false,
                note = when {
                    openai -> "Ready. Does not use a reference photo."
                    isSet(openaiKey) -> unusableNote(ProviderKey.OPENAI)
                    else -> notSetNote(ProviderKey.OPENAI)
                },
                layoutModel = layoutModelFor(ProviderKey.OPENAI, openai)?.takeIf { isShown(it, secrets) },
                writesLayouts = layoutProvider() == ProviderKey.OPENAI,
                designModel = designModelFor(ProviderKey.OPENAI, openai)?.takeIf { isShown(it, secrets) }
            ),
            ProviderInfo(
                id = "placeholder",
                available = true,
                usesReference = false,
                model = null,
                isPlaceholder = true,
                note = "Draws a flat stand-in picture. No provider is called. A creative that uses it is marked To fix in review until a real picture replaces it."
            )
        )
    }

    /**
     * The picture model the setting called [name] holds (its blanks left off), or [default] when it holds none; null when
     * what it holds is not a model name that can be sent, or is a key in [secrets] or a piece of one. This is the name the
     * generator is built with, so it is what the next picture call uses.
     */
    private fun pictureModel(name: String, default: String, secrets: Collection<String>): String? =
        (setting(name)?.trim()?.takeIf { it.isNotEmpty() } ?: default).takeIf { isModelId(it) && isShown(it, secrets) }

    /**
     * The image generator for [name], built through the generator factory this service was given, which is the
     * pipeline's chooseGenerator by default (null picks the first available: Gemini, then OpenAI, then the
     * placeholder). A provider whose key is not set is a 409 provider_unavailable, worded as GET /api/providers words
     * it; so is one whose picture model is not a name that can be sent, which is never sent as it is.
     */
    fun generatorFor(name: GeneratorName?): ImageGenerator {
        if (name == GeneratorName.GEMINI || name == GeneratorName.OPENAI) {
            val info = providers().first { it.id == name.flag }

            if (!info.available)
                throw conflict("provider_unavailable", info.note)
        }

        // No provider named: the first one /api/providers says is available (a key that can be sent in a header, not
        // merely a non-blank one),
        // else the placeholder; the same rule for the page that lists the providers and for the run.
        val chosen = name
            ?: providers().firstOrNull { it.available && !it.isPlaceholder }
                ?.let { info -> GeneratorName.entries.first { it.flag == info.id } }
            ?: GeneratorName.PLACEHOLDER

        // One reading of the settings for the check and for the build: a key removed in between is a 409, never an
        // exception from the build.
        val snapshot = settingsNow()
        ProviderKey.entries.firstOrNull { it.id == chosen.flag }?.let {
            keyIn(snapshot, it)
            requirePictureModel(it)
        }

        return generatorFactory(chosen, snapshot)
    }

    /** 409 provider_unavailable when the picture model of [key] is not a name that can be sent, in the words of the design models. */
    private fun requirePictureModel(key: ProviderKey) {
        if (providers().first { it.id == key.id }.model == null)
            throw conflict("provider_unavailable", notModelNameNote(pictureSettingOf(key)))
    }

    /**
     * The writer of layout plans, on the key of the provider that a request names ([chosen]) or, when it names none, the
     * one that [layoutProvider] names, with that provider's model and thinking level. A key that is not set, or one that
     * cannot be sent, or a model name that cannot go into a request, or a thinking word that is not a level, is a 409
     * provider_unavailable, worded as the providers' own note words it.
     */
    fun layoutWriterFor(chosen: ProviderKey? = null): LayoutWriter {
        val provider = chosen ?: layoutProvider() ?: throw conflict("provider_unavailable", layoutProviderNote())
        val model = designModelOf(provider) ?: throw conflict("provider_unavailable", unavailableNoteOf(provider))
        val thinking = layoutThinkingFor(provider) ?: throw conflict("provider_unavailable", layoutThinkingNote(thinkingSettingOf(provider)))
        val factory = if (provider == ProviderKey.OPENAI) openAiLayoutWriterFactory else layoutWriterFactory

        return factory(keyNow(provider), model, thinking)
    }

    /**
     * The locator of a product in a photograph, on the Gemini key and the model of the layout writer: it exists only
     * where a layout writer of Gemini does, so a server that has OpenAI write layouts, one without a usable key, or one
     * with a name for the model that cannot be sent, has none, and neither has a studio built with no factory. When a
     * request names its provider ([chosen]) that provider takes the place of the one [layoutProvider] names, so a
     * request that names OpenAI has none. The key check it is given is the one a brief is held to ([holdsKey] with the
     * configured keys). The designer asks for one when it makes layouts, and never for a standard design or a kept one.
     */
    fun subjectLocatorFor(chosen: ProviderKey? = null): SubjectLocator? {
        val factory = subjectLocatorFactory ?: return null

        if ((chosen ?: layoutProvider()) != ProviderKey.GEMINI)
            return null

        val model = designModelOf(ProviderKey.GEMINI) ?: return null

        return factory(keyNow(ProviderKey.GEMINI), model) { holdsKey(it, secretValues()) }
    }

    /**
     * The translator, on the Gemini key and the model that GEMINI_LAYOUT_MODEL names (it is Gemini's whichever provider
     * writes the layouts). A key that is not set, or one that cannot be sent, or a model name that cannot go into a
     * request, is a 409 provider_unavailable, worded as the providers' own note words it (as for [layoutWriterFor]); so
     * is a studio built with no factory.
     */
    fun translatorFor(): Translator {
        val model = translatorModelId() ?: throw conflict("provider_unavailable", unavailableNoteOf(ProviderKey.GEMINI))
        val factory = translatorFactory ?: throw conflict("provider_unavailable", "This studio was not set up to write translations.")

        return factory(keyNow(ProviderKey.GEMINI), model)
    }

    /**
     * The looker at the finished pictures of a design, on the key and the model of the layout writer, of the provider that
     * a request names ([chosen]) or, when it names none, the one that [layoutProvider] names: it exists only where a
     * layout writer does, so a server without a usable key, or a name for the model that cannot be sent, has none, and
     * neither has a studio built with no factory for that provider, nor one whose setting [LAYOUT_LOOK_SETTING] says
     * "off" (or a word that is not a mode). The designer asks for one when it makes layouts, and never for a standard
     * design or a kept one.
     */
    fun designLookerFor(chosen: ProviderKey? = null): DesignLooker? {
        val provider = chosen ?: layoutProvider() ?: return null
        val factory = (if (provider == ProviderKey.OPENAI) openAiDesignLookerFactory else designLookerFactory) ?: return null

        if (layoutLookMode() == LookMode.OFF)
            return null

        val model = designModelOf(provider) ?: return null

        return factory(keyNow(provider), model)
    }

    /** True when at least one provider that makes real pictures has its key set. */
    fun hasRealProvider(): Boolean = providers().any { it.available && !it.isPlaceholder }

    /**
     * The values of every provider key this studio has held since it started (the ones set at start, and every one
     * saved here since, replaced or removed ones included), so that a message can have them removed. Never log or send
     * these.
     */
    override fun secretValues(): List<String> {
        val atStart = listOf(GEMINI_KEY_SETTING, OPENAI_KEY_SETTING, PHOTOROOM_KEY_SETTING).mapNotNull { settings[it] }
        val held = keyStore?.held().orEmpty()

        return (atStart + held)
            .filter { it.isNotBlank() }
            .distinct()
    }

    /**
     * The settings as they are now: the key store's current map when the studio has one, else the settings it was built
     * with. One call is one moment.
     */
    internal fun settingsNow(): Map<String, String> = keyStore?.current() ?: settings

    /** One setting by name (an API key, say), or null. Never log the value. */
    fun setting(name: String): String? = settingsNow()[name]

    /**
     * The provider that writes layouts, from the setting $LAYOUT_PROVIDER_SETTING: absent, blank or "gemini" is Gemini,
     * "openai" is OpenAI (the word is trimmed and any case); any other word is null, and no layout can be made.
     */
    fun layoutProvider(): ProviderKey? =
        when (setting(LAYOUT_PROVIDER_SETTING).orEmpty().trim().lowercase()) {
            "", ProviderKey.GEMINI.id -> ProviderKey.GEMINI
            ProviderKey.OPENAI.id -> ProviderKey.OPENAI
            else -> null
        }

    /**
     * The model that would write a layout now: the setting or the default, when the provider that writes layouts has a
     * key that can be sent and the name is one that can go into a request; null otherwise. This is what GET
     * /api/providers reports as the layout model.
     */
    fun layoutModelId(): String? {
        val provider = layoutProvider() ?: return null

        return layoutModelFor(provider, providers().first { it.id == provider.id }.available)
    }

    /**
     * [layoutModelId] for a caller that already knows whether [provider] is [available] (the provider list, which is
     * what [layoutModelId] reads): the model of [provider], when it is the one that writes layouts.
     */
    fun layoutModelFor(provider: ProviderKey, available: Boolean): String? =
        designModelFor(provider, available).takeIf { layoutProvider() == provider }

    /**
     * The model that [provider] would write designs with if a request chose it, whether or not [layoutProvider] names it:
     * its setting or its default, when it is [available] and the name can go into a request; null otherwise.
     */
    fun designModelFor(provider: ProviderKey, available: Boolean): String? =
        configuredModel(provider).takeIf { available && isModelId(it) }

    /** [designModelFor] with the availability of [provider] read from the provider list, as [layoutModelId] reads it. */
    private fun designModelOf(provider: ProviderKey): String? =
        designModelFor(provider, providers().first { it.id == provider.id }.available)

    /**
     * Why no layout can be made now, in a sentence: the setting of the provider when it is not a provider, the
     * provider's own note when it has no usable key, else what is wrong with the model name.
     */
    fun layoutUnavailableNote(): String = layoutProvider()?.let { unavailableNoteOf(it) } ?: layoutProviderNote()

    /**
     * The thinking level that would be sent: the setting of the provider that writes layouts ([chosen] when a request
     * names another) or the default; null when the setting is a word that is not a level (a level is written as it is
     * listed).
     */
    fun layoutThinkingFor(chosen: ProviderKey? = null): String? {
        val provider = chosen ?: layoutProvider() ?: return null
        val level = setting(thinkingSettingOf(provider))?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_LAYOUT_THINKING

        return level.takeIf { it in LAYOUT_THINKING_LEVELS }
    }

    /**
     * The model of the Gemini translator: the setting or the default, when Gemini has a key that can be sent and the name
     * can go into a request; null otherwise.
     */
    private fun translatorModelId(): String? {
        val model = configuredModel(ProviderKey.GEMINI)
        val available = providers().first { it.id == ProviderKey.GEMINI.id }.available

        return model.takeIf { available && isModelId(it) }
    }

    /** Why [key]'s provider cannot write now: its own note when it has no usable key, else what is wrong with the model name. */
    private fun unavailableNoteOf(key: ProviderKey): String {
        val info = providers().first { it.id == key.id }

        if (!info.available)
            return info.note

        return notModelNameNote(modelSettingOf(key))
    }

    /**
     * The look mode the setting says: the one place the default is decided. Absent or blank is on; the word is trimmed
     * and any case; a word that is not a mode is off.
     */
    fun layoutLookMode(): LookMode {
        val word = setting(LAYOUT_LOOK_SETTING).orEmpty().trim().lowercase()

        return when (word) {
            "", "on" -> LookMode.ON
            "record" -> LookMode.RECORD
            else -> LookMode.OFF
        }
    }

    /**
     * True unless the setting $LAYOUT_PICTURE_SETTING says "off": whether the photographs of a campaign's products go
     * with the request.
     */
    fun layoutPicturesOn(): Boolean {
        val word = setting(LAYOUT_PICTURE_SETTING).orEmpty().trim()

        return !word.equals("off", ignoreCase = true)
    }

    /**
     * The providers note of a provider with no key: it points at Settings when the studio has a key store, else at the
     * .env file, as it always did.
     */
    fun notSetNote(key: ProviderKey): String =
        if (keyStore != null) {
            "Not available: add ${key.withArticle()} key in Settings."
        } else {
            "Not available: set ${key.setting} in the .env file and restart the studio."
        }

    /**
     * The providers note of a provider whose key cannot be sent in a header; it says where the key is to be corrected.
     */
    fun unusableNote(key: ProviderKey): String {
        val store = keyStore
            ?: return "Not available: the key in ${key.setting} contains a character a key cannot have (a space, a curly quote or an invisible character, often from copying it). " +
                "Paste it again in the .env file and restart the studio."

        return if (store.source(key) == KeySource.ENVIRONMENT) {
            "Not available: the ${key.label} key in the environment variable ${key.setting} $UNUSABLE_CHARACTER. Correct the variable and restart Proofset."
        } else {
            "Not available: the ${key.label} key $UNUSABLE_CHARACTER. Paste it again in Settings."
        }
    }

    /**
     * The end of the sentence that says no picture can be made: what to do about it, in Settings when the studio has a
     * key store.
     */
    fun addKeyHint(): String =
        if (keyStore != null)
            "Upload a photo, or add a provider key in Settings."
        else
            "Upload a photo, or add a provider key and restart the studio."

    /**
     * The usable key of [key] in [settings], or 409 provider_unavailable worded as the providers list words it; the one
     * read a build makes of a key.
     */
    internal fun keyIn(settings: Map<String, String>, key: ProviderKey): String {
        val value = settings[key.setting]

        if (value == null || !usableKey(value)) {
            val note = if (value.isNullOrBlank()) notSetNote(key) else unusableNote(key)
            throw conflict("provider_unavailable", note)
        }

        return value
    }

    /**
     * The key of [key] in the current settings, or 409 provider_unavailable worded as the providers list words it: a
     * key removed after its check is a refusal, never a 500.
     */
    fun keyNow(key: ProviderKey): String = keyIn(settingsNow(), key)

    /**
     * The reason the settings file cannot be changed by this studio, or null when it can: no store, or a file inside a
     * folder the studio stores, serves, levels, exports or starts from. [workspaceRoot] and [config] name those
     * folders.
     */
    fun keyLockOf(workspaceRoot: Path, config: StudioConfig): KeyLock? {
        val file = keyStore?.file ?: return KeyLock("keys_fixed", KEYS_FIXED_SENTENCE)
        val folders = listOfNotNull(workspaceRoot, config.workspace, config.examples, config.web)
        val unsafe = folders.any { folder -> isInside(file.path, folder) }

        return if (unsafe) KeyLock("settings_file_unsafe", SETTINGS_FILE_UNSAFE_SENTENCE) else null
    }

    /** The model name the settings give [provider] for its designs, or the default when there is none; not checked. */
    internal fun configuredModel(provider: ProviderKey): String =
        setting(modelSettingOf(provider))?.trim()?.takeIf { it.isNotEmpty() } ?: defaultModelOf(provider)
}

private fun pictureSettingOf(provider: ProviderKey) =
    if (provider == ProviderKey.OPENAI) OPENAI_IMAGE_MODEL_SETTING else GEMINI_IMAGE_MODEL_SETTING

/** Why a model cannot be used when the setting called [setting] holds what is not a model name; it never quotes the value. */
private fun notModelNameNote(setting: String) =
    "The setting $setting is not a model name: use lower-case letters, digits, dots and hyphens, 64 characters at most."

private fun modelSettingOf(provider: ProviderKey) =
    if (provider == ProviderKey.OPENAI) OPENAI_LAYOUT_MODEL_SETTING else LAYOUT_MODEL_SETTING

private fun thinkingSettingOf(provider: ProviderKey) =
    if (provider == ProviderKey.OPENAI) OPENAI_LAYOUT_THINKING_SETTING else LAYOUT_THINKING_SETTING

private fun defaultModelOf(provider: ProviderKey) =
    if (provider == ProviderKey.OPENAI) DEFAULT_OPENAI_LAYOUT_MODEL else DEFAULT_GEMINI_LAYOUT_MODEL

/** The label of this provider with the article that goes before it: "an OpenAI", "a Gemini". */
private fun ProviderKey.withArticle() = (if (this == ProviderKey.OPENAI) "an " else "a ") + label

/**
 * True when [path] is [folder] or lies under it, by the written paths and by the real ones (so a link or a short name
 * cannot hide it).
 */
private fun isInside(path: Path, folder: Path): Boolean = path.toAbsolutePath().normalize().startsWith(folder.toAbsolutePath().normalize()) || realPathOf(path).startsWith(realPathOf(folder))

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

    val resolvedExisting = existing?.let { runCatching { it.toRealPath() }.getOrNull() }
    val real = resolvedExisting ?: return path.toAbsolutePath().normalize()

    return below.fold(real) { resolved, name -> resolved.resolve(name) }
}
