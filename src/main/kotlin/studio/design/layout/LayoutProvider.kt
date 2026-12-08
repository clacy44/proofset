package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.generate.gemini.DEFAULT_GEMINI_LAYOUT_MODEL
import io.github.clacy44.creative.pipeline.generate.gemini.DEFAULT_LAYOUT_THINKING
import io.github.clacy44.creative.pipeline.generate.gemini.LAYOUT_THINKING_LEVELS
import io.github.clacy44.creative.pipeline.generate.gemini.isModelId
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.keys.providers

/** The setting that names the model that writes layouts; absent or blank means [DEFAULT_GEMINI_LAYOUT_MODEL]. */
const val LAYOUT_MODEL_SETTING = "GEMINI_LAYOUT_MODEL"

/**
 * The setting that names how much the model thinks before it writes a layout (low, medium, high or xhigh); absent or
 * blank means [DEFAULT_LAYOUT_THINKING].
 */
const val LAYOUT_THINKING_SETTING = "GEMINI_LAYOUT_THINKING"

/**
 * The setting that, set to "off", stops the product photographs from being sent with a request for layouts; the facts
 * about them are still stated.
 */
const val LAYOUT_PICTURE_SETTING = "GEMINI_LAYOUT_PICTURE"

private fun configuredModel(app: StudioApp): String = app.setting(LAYOUT_MODEL_SETTING)?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_GEMINI_LAYOUT_MODEL

/**
 * The model that would write a layout now: the setting or the default, when Gemini has a key that can be sent and the
 * name is one that can go into a request; null otherwise. This is what GET /api/providers reports as the layout model.
 */
fun layoutModelId(app: StudioApp): String? = layoutModelFor(app, providers(app).first { it.id == "gemini" }.available)

/**
 * [layoutModelId] for a caller that already knows whether Gemini [available] (the provider list, which is what
 * [layoutModelId] reads).
 */
fun layoutModelFor(app: StudioApp, available: Boolean): String? = configuredModel(app).takeIf { available && isModelId(it) }

/**
 * Why no layout can be made now, in a sentence: the provider's own note when Gemini has no usable key, else what is
 * wrong with the model name.
 */
fun layoutUnavailableNote(app: StudioApp): String {
    val gemini = providers(app).first { it.id == "gemini" }
    if (!gemini.available) return gemini.note
    return "The setting $LAYOUT_MODEL_SETTING is not a model name: use lower-case letters, digits, dots and hyphens, 64 characters at most."
}

/**
 * The thinking level that would be sent: the setting or the default; null when the setting is a word that is not a
 * level (a level is written as it is listed).
 */
fun layoutThinkingFor(app: StudioApp): String? =
    (app.setting(LAYOUT_THINKING_SETTING)?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_LAYOUT_THINKING).takeIf { it in LAYOUT_THINKING_LEVELS }

/** What is wrong with the thinking setting, in a sentence. */
fun layoutThinkingNote(): String =
    "The setting $LAYOUT_THINKING_SETTING must be one of ${LAYOUT_THINKING_LEVELS.dropLast(1).joinToString(", ")} or ${LAYOUT_THINKING_LEVELS.last()}."

/**
 * The setting that says whether, and how, the studio looks at a design that passed every check before it saves it: "on"
 * (look, and ask once for a mended layout when a fault is seen), "record" (look and only record what is seen, the
 * design is saved as it passed) or "off" (no look is made). Absent or blank means what [layoutLookMode] says; any other
 * word means "off", so that a word that is not understood sends nothing extra.
 */
const val LAYOUT_LOOK_SETTING = "GEMINI_LAYOUT_LOOK"

/** How a design that passed the checks is looked at (see [LAYOUT_LOOK_SETTING]). */
enum class LookMode { ON, RECORD, OFF }

/**
 * The look mode the setting says: the one place the default is decided. Absent or blank is on; the word is trimmed and
 * any case; a word that is not a mode is off.
 */
fun layoutLookMode(app: StudioApp): LookMode {
    val word = app.setting(LAYOUT_LOOK_SETTING).orEmpty().trim().lowercase()
    return when (word) {
        "", "on" -> LookMode.ON
        "record" -> LookMode.RECORD
        else -> LookMode.OFF
    }
}

/**
 * True unless the setting $LAYOUT_PICTURE_SETTING says "off": whether the photographs of a campaign's products go with
 * the request.
 */
fun layoutPicturesOn(app: StudioApp): Boolean = !app
    .setting(LAYOUT_PICTURE_SETTING)
    .orEmpty()
    .trim()
    .equals("off", ignoreCase = true)
