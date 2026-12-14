package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.pipeline.generate.GEMINI_IMAGE_MODEL_SETTING
import io.github.clacy44.creative.pipeline.generate.OPENAI_IMAGE_MODEL_SETTING
import io.github.clacy44.creative.pipeline.generate.gemini.DEFAULT_GEMINI_IMAGE_MODEL
import io.github.clacy44.creative.pipeline.generate.gemini.DEFAULT_GEMINI_LAYOUT_MODEL
import io.github.clacy44.creative.pipeline.generate.gemini.DEFAULT_LAYOUT_THINKING
import io.github.clacy44.creative.pipeline.generate.gemini.LAYOUT_THINKING_LEVELS
import io.github.clacy44.creative.pipeline.generate.gemini.isModelId
import io.github.clacy44.creative.pipeline.generate.openai.DEFAULT_OPENAI_IMAGE_MODEL
import io.github.clacy44.creative.pipeline.generate.openai.DEFAULT_OPENAI_LAYOUT_MODEL
import io.github.clacy44.creative.studio.design.layout.DESIGN_PROVIDERS
import io.github.clacy44.creative.studio.design.layout.LAYOUT_LOOK_SETTING
import io.github.clacy44.creative.studio.design.layout.LAYOUT_MODEL_SETTING
import io.github.clacy44.creative.studio.design.layout.LAYOUT_PROVIDER_SETTING
import io.github.clacy44.creative.studio.design.layout.LAYOUT_THINKING_SETTING
import io.github.clacy44.creative.studio.design.layout.OPENAI_LAYOUT_MODEL_SETTING
import io.github.clacy44.creative.studio.design.layout.OPENAI_LAYOUT_THINKING_SETTING

/** 400: a model name that cannot be sent. */
private const val MODEL_NAME_SENTENCE = "A model name is lower-case letters, digits, dots and hyphens, starts with a letter or a digit, and has at most 64 characters."

/** 400: a model name that is a held key or a piece of one. */
private const val LOOKS_LIKE_KEY_SENTENCE = "That looks like a key, not a model name. Keys go in Provider keys."

/** 400: a thinking effort that is not a level. */
private const val THINKING_SENTENCE = "The thinking effort must be low, medium, high or xhigh."

/** 400: a writer that is not a provider that can write designs. */
private const val WRITER_SENTENCE = "Designs are written by gemini or openai."

/** 400: a look mode that is not one. */
private const val LOOK_SENTENCE = "The look must be on, record or off."

/**
 * One setting the Models part of Settings shows and changes: its [setting] name (in the settings file and the
 * environment), the [provider] whose card holds it (null for the two that serve both), its [default], and the [choices]
 * it takes (null for a model name, which is chosen from the provider's list and checked by isModelId). The order of the entries is the order of the
 * answer.
 */
enum class ModelSetting(
    val setting: String,
    val provider: ProviderKey?,
    val default: String,
    val choices: List<String>?
) {

    WRITER(LAYOUT_PROVIDER_SETTING, null, ProviderKey.GEMINI.id, DESIGN_PROVIDERS.map { it.id }),
    LOOK(LAYOUT_LOOK_SETTING, null, "on", listOf("on", "record", "off")),
    GEMINI_LANGUAGE(LAYOUT_MODEL_SETTING, ProviderKey.GEMINI, DEFAULT_GEMINI_LAYOUT_MODEL, null),
    GEMINI_THINKING(LAYOUT_THINKING_SETTING, ProviderKey.GEMINI, DEFAULT_LAYOUT_THINKING, LAYOUT_THINKING_LEVELS),
    GEMINI_PICTURE(GEMINI_IMAGE_MODEL_SETTING, ProviderKey.GEMINI, DEFAULT_GEMINI_IMAGE_MODEL, null),
    OPENAI_LANGUAGE(OPENAI_LAYOUT_MODEL_SETTING, ProviderKey.OPENAI, DEFAULT_OPENAI_LAYOUT_MODEL, null),
    OPENAI_THINKING(OPENAI_LAYOUT_THINKING_SETTING, ProviderKey.OPENAI, DEFAULT_LAYOUT_THINKING, LAYOUT_THINKING_LEVELS),
    OPENAI_PICTURE(OPENAI_IMAGE_MODEL_SETTING, ProviderKey.OPENAI, DEFAULT_OPENAI_IMAGE_MODEL, null),
}

/** The setting called [name] in the settings file and the environment, or null when the Models part does not show it. */
fun modelSettingOf(name: String): ModelSetting? = ModelSetting.entries.firstOrNull { it.setting == name }

/** True for a setting that takes a model name. */
internal fun ModelSetting.isModel() = choices == null

/** True for a setting that takes a thinking level. */
private fun ModelSetting.isThinking() = this == ModelSetting.GEMINI_THINKING || this == ModelSetting.OPENAI_THINKING

/** True when [value] is one the setting takes: one of its choices, or a model name that can be sent. */
internal fun ModelSetting.accepts(value: String): Boolean = choices?.contains(value) ?: isModelId(value)

/**
 * Why [value] cannot be saved for this setting, in a sentence that never quotes it; null when it can. [secrets] are the
 * key values the studio holds: a model name that is one of them or a piece of one is refused.
 */
fun ModelSetting.changeProblem(value: String, secrets: Collection<String>): String? = when {
    isModel() && !isModelId(value) -> MODEL_NAME_SENTENCE
    isModel() && redactConfigured(value, secrets) != value -> LOOKS_LIKE_KEY_SENTENCE
    isThinking() && value !in LAYOUT_THINKING_LEVELS -> THINKING_SENTENCE
    this == ModelSetting.WRITER && !accepts(value) -> WRITER_SENTENCE
    this == ModelSetting.LOOK && !accepts(value) -> LOOK_SENTENCE
    else -> null
}

/**
 * What is wrong with the value that the file or the environment holds for this setting, in a sentence that never quotes
 * it.
 */
fun ModelSetting.readProblem(): String {
    val label = provider?.label

    return when {
        this == ModelSetting.WRITER -> "$setting is set to a word that is not gemini or openai, so no design can be made until a provider is chosen here."
        this == ModelSetting.LOOK -> "$setting is set to a word that is not on, record or off, so no look is made."
        isThinking() -> "$setting is set to a word that is not low, medium, high or xhigh, so $label cannot write designs until an effort is chosen here."
        this == ModelSetting.GEMINI_LANGUAGE || this == ModelSetting.OPENAI_LANGUAGE ->
            "$setting is set to something that is not a model name, so this model is not asked until the name is replaced or reset."
        else -> "$setting is set to something that is not a model name, so this picture model is not used until the name is replaced or reset."
    }
}

/**
 * The sentence for a setting that the environment sets: the environment is read before the settings file, so a value
 * saved for [name] here would not be used.
 */
fun environmentSentence(name: String): String = "$name comes from the environment variable of that name, which Proofset reads before its settings file, so a value saved here would not be used. Change or clear the variable and restart Proofset."
