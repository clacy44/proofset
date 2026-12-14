package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.keys.model.KeySource
import io.github.clacy44.creative.studio.keys.model.ModelSettingView
import io.github.clacy44.creative.studio.keys.model.ModelSettingsView

/**
 * The eight model settings as the studio reads them now, in the order of [ModelSetting], and [KeyLock.sentence] as the
 * reason none can be changed when [lock] is set. A value the file or the environment holds is shown only when it is an
 * allowed value that holds no key; otherwise the view says what is wrong with it without quoting it.
 */
fun modelSettingsView(app: StudioApp, lock: KeyLock?): ModelSettingsView {
    val secrets = app.providerService.secretValues()

    return ModelSettingsView(ModelSetting.entries.map { viewOf(app, it, lock, secrets) }, lock?.sentence)
}

/** The view of [setting]: where it comes from, what is set, what would be used, and whether it can be changed. */
private fun viewOf(app: StudioApp, setting: ModelSetting, lock: KeyLock?, secrets: List<String>): ModelSettingView {
    val store = app.keyStore
    val raw = app.providerService.setting(setting.setting)
    val held = raw?.trim()?.takeIf { it.isNotEmpty() }
    val fromEnvironment = store?.fromEnvironment(setting.setting) == true
    val value = held?.let { readWordOf(setting, it) }?.takeIf { setting.accepts(it) && isShown(it, secrets) }
    val effective = effectiveOf(app.providerService, setting)?.takeIf { isShown(it, secrets) }

    return ModelSettingView(
        setting = setting.setting,
        provider = setting.provider?.id,
        choices = setting.choices,
        default = setting.default,
        value = value,
        effective = effective,
        source = sourceOf(fromEnvironment, held != null, store != null),
        editable = lock == null && store != null && !fromEnvironment,
        problem = if (held != null && value == null) setting.readProblem() else null,
        listable = isListable(app, setting)
    )
}

/**
 * True when the studio can ask for the list of models of [setting]: it is a model name, the store has a lister and the key
 * of its provider is set and one that can be sent.
 */
private fun isListable(app: StudioApp, setting: ModelSetting): Boolean {
    val provider = setting.provider ?: return false

    return setting.isModel() && app.keyStore?.lister != null && usableKey(app.providerService.setting(provider.setting))
}

/**
 * Where a setting comes from: the environment when it sets one, else the settings file when a value is held, else
 * nowhere. A studio with no key store has no file, so a value it has came from the environment.
 */
private fun sourceOf(fromEnvironment: Boolean, isHeld: Boolean, hasStore: Boolean): KeySource = when {
    fromEnvironment || (isHeld && !hasStore) -> KeySource.ENVIRONMENT
    isHeld -> KeySource.FILE
    else -> KeySource.NONE
}

/** [held] as the setting's reader reads it: the provider and the look are read in any case, so they are shown in lower case. */
private fun readWordOf(setting: ModelSetting, held: String): String =
    if (setting == ModelSetting.WRITER || setting == ModelSetting.LOOK) held.lowercase() else held

/** True when [text] holds no key the studio holds, nor a piece of one. */
internal fun isShown(text: String, secrets: Collection<String>): Boolean = redactConfigured(text, secrets) == text

/** What the studio's own readers make of [setting] now, or null when the reader finds nothing it can use. */
internal fun effectiveOf(service: ProviderService, setting: ModelSetting): String? {
    val provider = setting.provider

    return when (setting) {
        ModelSetting.WRITER -> service.layoutProvider()?.id
        ModelSetting.LOOK -> service.layoutLookMode().name.lowercase()
        ModelSetting.GEMINI_LANGUAGE, ModelSetting.OPENAI_LANGUAGE ->
            provider?.let { service.configuredModel(it) }?.takeIf { setting.accepts(it) }
        ModelSetting.GEMINI_THINKING, ModelSetting.OPENAI_THINKING -> provider?.let { service.layoutThinkingFor(it) }
        ModelSetting.GEMINI_PICTURE, ModelSetting.OPENAI_PICTURE ->
            service.providers().firstOrNull { it.id == provider?.id }?.model?.takeIf { setting.accepts(it) }
    }
}
