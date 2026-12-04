package io.github.clacy44.creative.localize

import io.github.clacy44.creative.model.Brief

/**
 * Where a creative's message text came from. MACHINE_TRANSLATED is the value a translator would set, and it is part
 * of the report.json vocabulary.
 */
enum class MessageSource { SUPPLIED, MACHINE_TRANSLATED }

/** A campaign message in one language, with where the text came from, which the report shows. */
data class LocalizedMessage(val text: String, val source: MessageSource)

/** True when the language part of a locale tag, the text before any "-", is English. */
fun isEnglish(locale: String): Boolean = locale.substringBefore("-").equals("en", ignoreCase = true)

/**
 * The message in each language to produce, keyed by locale: English first, then the market's language when
 * it is not English and the brief supplies a translation. A missing translation means English only.
 */
fun localizedMessages(brief: Brief): Map<String, LocalizedMessage> {
    val english = "en" to LocalizedMessage(brief.message, MessageSource.SUPPLIED)
    val locale = brief.market.locale
    val translation = brief.translations[locale]
    return if (isEnglish(locale) || translation == null) {
        mapOf(english)
    } else {
        mapOf(english, locale to LocalizedMessage(translation, MessageSource.SUPPLIED))
    }
}
