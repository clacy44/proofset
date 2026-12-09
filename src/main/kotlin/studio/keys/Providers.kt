package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.pipeline.generate.GeneratorName
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.keys.model.ProviderInfo

/**
 * A provider id of a request ("gemini", "openai", "placeholder") as the pipeline's own [GeneratorName]; anything else
 * is a 400.
 */
fun parseProvider(value: String, field: String = "provider"): GeneratorName {
    val found = GeneratorName.entries.firstOrNull { it.flag == value }
    if (found == null) {
        val names = GeneratorName.entries.joinToString(", ") { it.flag }
        throw badRequest("The \"$field\" must be one of $names, but is \"${value.take(40)}\".")
    }

    return found
}

internal fun isSet(key: String?) = !key.isNullOrBlank()

/**
 * A key is carried in an HTTP header, which takes the printable ASCII characters (0x21 to 0x7E) and nothing else: no
 * space, no curly quote, no invisible character.
 */
internal fun usableKey(key: String?) = isSet(key) && key!!.all { it.code in 0x21..0x7E }

/** Forwards to [ProviderService.providers]. */
fun providers(app: StudioApp): List<ProviderInfo> = app.providerService.providers()
