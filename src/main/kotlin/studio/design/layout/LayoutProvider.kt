package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.generate.gemini.DEFAULT_GEMINI_LAYOUT_MODEL
import io.github.clacy44.creative.pipeline.generate.gemini.DEFAULT_LAYOUT_THINKING
import io.github.clacy44.creative.pipeline.generate.gemini.LAYOUT_THINKING_LEVELS
import io.github.clacy44.creative.pipeline.generate.openai.DEFAULT_OPENAI_LAYOUT_MODEL
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.keys.ProviderKey
import io.github.clacy44.creative.studio.keys.ProviderService
import io.github.clacy44.creative.studio.keys.providerKeyOf

/**
 * The setting that names the provider that writes layouts and looks at them: "gemini" or "openai", any case. Absent or
 * blank means gemini.
 */
const val LAYOUT_PROVIDER_SETTING = "LAYOUT_PROVIDER"

/** The setting that names the model that writes layouts; absent or blank means [DEFAULT_GEMINI_LAYOUT_MODEL]. */
const val LAYOUT_MODEL_SETTING = "GEMINI_LAYOUT_MODEL"

/** The setting that names the OpenAI model that writes layouts; absent or blank means [DEFAULT_OPENAI_LAYOUT_MODEL]. */
const val OPENAI_LAYOUT_MODEL_SETTING = "OPENAI_LAYOUT_MODEL"

/**
 * The setting that names how much the model thinks before it writes a layout (low, medium, high or xhigh); absent or
 * blank means [DEFAULT_LAYOUT_THINKING].
 */
const val LAYOUT_THINKING_SETTING = "GEMINI_LAYOUT_THINKING"

/**
 * The setting that names how much the OpenAI model reasons before it writes a layout, as its reasoning effort (low,
 * medium, high or xhigh); absent or blank means [DEFAULT_LAYOUT_THINKING].
 */
const val OPENAI_LAYOUT_THINKING_SETTING = "OPENAI_LAYOUT_THINKING"

/**
 * The setting that, set to "off", stops the product photographs from being sent with a request for layouts; the facts
 * about them are still stated.
 */
const val LAYOUT_PICTURE_SETTING = "GEMINI_LAYOUT_PICTURE"

/** What is wrong with the thinking setting [setting], in a sentence. */
fun layoutThinkingNote(setting: String = LAYOUT_THINKING_SETTING): String {
    val levels = LAYOUT_THINKING_LEVELS.dropLast(1).joinToString(", ")

    return "The setting $setting must be one of $levels or ${LAYOUT_THINKING_LEVELS.last()}."
}

/** What is wrong with the provider setting, in a sentence. */
fun layoutProviderNote(): String = "The setting $LAYOUT_PROVIDER_SETTING must be gemini or openai."

/** The providers that can write and look at designs: the ones whose keys are for models, not for cutting a product out. */
val DESIGN_PROVIDERS: List<ProviderKey> = listOf(ProviderKey.GEMINI, ProviderKey.OPENAI)

/** The provider a design request names, or 400 when it names one that cannot write designs. */
fun designProviderOf(value: String): ProviderKey =
    providerKeyOf(value)?.takeIf { it in DESIGN_PROVIDERS } ?: throw badRequest("The \"provider\" of a design must be gemini or openai.")

/**
 * The provider as a person reads it, from the id a writer, a looker or a locator reports: "Gemini", "OpenAI"; an id the
 * studio does not know has its first letter in capitals.
 */
fun providerLabelOf(id: String): String = providerKeyOf(id)?.label ?: id.replaceFirstChar { it.uppercase() }

/**
 * The setting that says whether, and how, the studio looks at a design that passed every check before it saves it: "on"
 * (look, and ask once for a mended layout when a fault is seen), "record" (look and only record what is seen, the
 * design is saved as it passed) or "off" (no look is made). Absent or blank means what [ProviderService.layoutLookMode]
 * says; any other word means "off", so that a word that is not understood sends nothing extra.
 */
const val LAYOUT_LOOK_SETTING = "GEMINI_LAYOUT_LOOK"

/** How a design that passed the checks is looked at (see [LAYOUT_LOOK_SETTING]). */
enum class LookMode { ON, RECORD, OFF }
