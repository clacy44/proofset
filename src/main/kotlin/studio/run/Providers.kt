package io.github.clacy44.creative.studio.run

import io.github.clacy44.creative.pipeline.generate.GEMINI_IMAGE_MODEL_SETTING
import io.github.clacy44.creative.pipeline.generate.GEMINI_KEY_SETTING
import io.github.clacy44.creative.pipeline.generate.GeneratorName
import io.github.clacy44.creative.pipeline.generate.OPENAI_IMAGE_MODEL_SETTING
import io.github.clacy44.creative.pipeline.generate.OPENAI_KEY_SETTING
import io.github.clacy44.creative.pipeline.generate.gemini.DEFAULT_GEMINI_IMAGE_MODEL
import io.github.clacy44.creative.pipeline.generate.openai.DEFAULT_OPENAI_IMAGE_MODEL
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.keys.ProviderKey
import io.github.clacy44.creative.studio.keys.notSetNote
import io.github.clacy44.creative.studio.keys.unusableNote
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.model.ProviderInfo

/**
 * A provider id of a request ("gemini", "openai", "placeholder") as the pipeline's own [GeneratorName]; anything else
 * is a 400.
 */
fun parseProvider(value: String, field: String = "provider"): GeneratorName =
    GeneratorName.entries.firstOrNull { it.flag == value }
        ?: throw badRequest("The \"$field\" must be one of ${GeneratorName.entries.joinToString(", ") { it.flag }}, but is \"${value.take(40)}\".")

private fun isSet(key: String?) = !key.isNullOrBlank()

/**
 * A key is carried in an HTTP header, which takes the printable ASCII characters (0x21 to 0x7E) and nothing else: no
 * space, no curly quote, no invisible character.
 */
internal fun usableKey(key: String?) = isSet(key) && key!!.all { it.code in 0x21..0x7E }

/**
 * The image providers: whether each is usable (its key is set; the key itself is never reported), its model, and what
 * it can do.
 */
fun providers(app: StudioApp): List<ProviderInfo> {
    val geminiKey = app.setting(GEMINI_KEY_SETTING)
    val openaiKey = app.setting(OPENAI_KEY_SETTING)
    val gemini = usableKey(geminiKey)
    val openai = usableKey(openaiKey)
    return listOf(
        ProviderInfo(
            "gemini",
            gemini,
            usesReference = true,
            model = app.setting(GEMINI_IMAGE_MODEL_SETTING)?.takeIf { it.isNotBlank() } ?: DEFAULT_GEMINI_IMAGE_MODEL,
            isPlaceholder = false,
            note = when {
                gemini -> "Ready. Can build a picture around a product reference photo."
                isSet(geminiKey) -> unusableNote(app, ProviderKey.GEMINI)
                else -> notSetNote(app, ProviderKey.GEMINI)
            },
            layoutModel = layoutModelFor(app, gemini)
        ),
        ProviderInfo(
            "openai",
            openai,
            usesReference = false,
            model = app.setting(OPENAI_IMAGE_MODEL_SETTING)?.takeIf { it.isNotBlank() } ?: DEFAULT_OPENAI_IMAGE_MODEL,
            isPlaceholder = false,
            note = when {
                openai -> "Ready. Does not use a reference photo."
                isSet(openaiKey) -> unusableNote(app, ProviderKey.OPENAI)
                else -> notSetNote(app, ProviderKey.OPENAI)
            }
        ),
        ProviderInfo(
            "placeholder", true, usesReference = false, model = null, isPlaceholder = true,
            note = "Draws a flat stand-in picture. No provider is called. A creative that uses it is marked To fix in review until a real picture replaces it."
        )
    )
}
