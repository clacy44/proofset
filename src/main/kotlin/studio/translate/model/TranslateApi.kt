package io.github.clacy44.creative.studio.translate.model

import kotlinx.serialization.Serializable

/**
 * The words of a campaign in one language, as the brief form holds them: the headline, the supporting line, the
 * eyebrow, the button text, the legal line and the badge lines.
 */
@Serializable
data class TranslateWords(
    val headline: String = "",
    val eyebrow: String = "",
    val subheadline: String = "",
    val cta: String = "",
    val legal: String = "",
    val badge: List<String> = emptyList()
)

/**
 * POST /api/translations: write [source] (the words in English, as the form holds them now, saved or not) in
 * [targetLocale] for the market [region] and the [audience], in the tone of voice of the brand kit [brandId].
 * [productNames] are the names of the campaign's products, which stay as they are.
 */
@Serializable
data class TranslateRequest(
    val brandId: String,
    val targetLocale: String,
    val region: String = "",
    val audience: String = "",
    val productNames: List<String> = emptyList(),
    val source: TranslateWords
)

/**
 * What came of one field: the [lines] that passed every check (one for most fields, the badge's lines for the badge),
 * or the [problem] that says why there are none.
 */
@Serializable
data class TranslatedField(
    val lines: List<String> = emptyList(),
    val problem: String? = null
)

/**
 * The usage counts of the call exactly as the provider sent them; a count it did not send is left out. Nothing here is
 * computed.
 */
@Serializable
data class TranslateUsage(
    val inputTokens: Long? = null,
    val outputTokens: Long? = null,
    val thoughtTokens: Long? = null,
    val totalTokens: Long? = null
)

/**
 * The answer to a translation request. [fields] has one entry for each field that was asked for (every field of the
 * source that has words), by the name the API gives it. [elapsedMs] is the time the call took, measured by the server;
 * [usage] is what the provider reported, or none when it reported nothing.
 */
@Serializable
data class TranslateResponse(
    val locale: String,
    val provider: String,
    val model: String,
    val elapsedMs: Long,
    val fields: Map<String, TranslatedField>,
    val usage: TranslateUsage? = null
)
