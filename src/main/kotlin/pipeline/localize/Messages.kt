package io.github.clacy44.creative.pipeline.localize

import io.github.clacy44.creative.pipeline.model.Brief

/**
 * Where a creative's message text came from. MACHINE_TRANSLATED is the value a translator would set, and it is part
 * of the report.json vocabulary.
 */
enum class MessageSource { SUPPLIED, MACHINE_TRANSLATED }

/** A campaign message in one language, with where the text came from, which the report shows. */
data class LocalizedMessage(
    val text: String,
    val source: MessageSource
)

/**
 * The tag of the language a brief is written in: its `message` is the headline in it, and it is always the first
 * language produced.
 */
const val BASE_LANGUAGE = "en"

/** True when the language part of a locale tag, the text before any "-", is English. */
fun isEnglish(locale: String): Boolean = locale.substringBefore("-").equals(BASE_LANGUAGE, ignoreCase = true)

/**
 * The message in each language to produce, keyed by locale, in this order: English; the market's language when it is
 * not English and the brief supplies a translation for it; then every other key of the translations that has text, in
 * the order of the map. A blank text or a blank key is no language, the tag "en" (in any letter case) is the English
 * already there, and so is the English market's own key; a tag that differs from an earlier one only in letter case is
 * the same language (its creatives share a file name). A market without a translation of its own still gets the other
 * languages; none at all means English only.
 */
fun localizedMessages(brief: Brief): Map<String, LocalizedMessage> {
    val messages = linkedMapOf(BASE_LANGUAGE to LocalizedMessage(brief.message, MessageSource.SUPPLIED))
    val market = brief.market.locale

    if (!isEnglish(market)) {
        brief.translations[market]?.let { messages[market] = LocalizedMessage(it, MessageSource.SUPPLIED) }
    }

    for ((tag, text) in brief.translations) {
        val ownEnglish = isEnglish(market) && tag.equals(market, ignoreCase = true)
        if (tag.isBlank() || text.isBlank() || ownEnglish || messages.keys.any { it.equals(tag, ignoreCase = true) }) {
            continue
        }
        messages[tag] = LocalizedMessage(text, MessageSource.SUPPLIED)
    }

    return messages
}
