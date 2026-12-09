package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.generate.gemini.DEFAULT_GEMINI_LAYOUT_MODEL
import io.github.clacy44.creative.pipeline.generate.gemini.DEFAULT_LAYOUT_THINKING
import io.github.clacy44.creative.pipeline.generate.gemini.LAYOUT_THINKING_LEVELS
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.keys.ProviderService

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

/** Forwards to [ProviderService.layoutModelId]. */
fun layoutModelId(app: StudioApp): String? = app.providerService.layoutModelId()

/** Forwards to [ProviderService.layoutUnavailableNote]. */
fun layoutUnavailableNote(app: StudioApp): String = app.providerService.layoutUnavailableNote()

/** What is wrong with the thinking setting, in a sentence. */
fun layoutThinkingNote(): String {
    val levels = LAYOUT_THINKING_LEVELS.dropLast(1).joinToString(", ")

    return "The setting $LAYOUT_THINKING_SETTING must be one of $levels or ${LAYOUT_THINKING_LEVELS.last()}."
}

/**
 * The setting that says whether, and how, the studio looks at a design that passed every check before it saves it: "on"
 * (look, and ask once for a mended layout when a fault is seen), "record" (look and only record what is seen, the
 * design is saved as it passed) or "off" (no look is made). Absent or blank means what [layoutLookMode] says; any other
 * word means "off", so that a word that is not understood sends nothing extra.
 */
const val LAYOUT_LOOK_SETTING = "GEMINI_LAYOUT_LOOK"

/** How a design that passed the checks is looked at (see [LAYOUT_LOOK_SETTING]). */
enum class LookMode { ON, RECORD, OFF }

/** Forwards to [ProviderService.layoutLookMode]. */
fun layoutLookMode(app: StudioApp): LookMode = app.providerService.layoutLookMode()

/** Forwards to [ProviderService.layoutPicturesOn]. */
fun layoutPicturesOn(app: StudioApp): Boolean = app.providerService.layoutPicturesOn()
