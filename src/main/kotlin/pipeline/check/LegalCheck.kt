package io.github.clacy44.creative.pipeline.check

import io.github.clacy44.creative.pipeline.model.Brand
import kotlinx.serialization.Serializable

/**
 * One prohibited word found in one message: which language's message, which word, and the full message text, for the
 * report.
 */
@Serializable
data class LegalFlag(
    val locale: String,
    val word: String,
    val message: String
)

/**
 * Finds prohibited words in the campaign message of each language, so a run can stop before any money is spent.
 * A word matches ignoring case and only as a whole word or phrase, judged with Unicode letters and digits.
 */
fun legalCheck(messages: Map<String, String>, brand: Brand): List<LegalFlag> =
    messages.flatMap { (locale, message) ->
        val words = (brand.prohibitedWords + brand.prohibitedWordsByLocale[locale].orEmpty()).distinct()
        words.filter { containsWholeWord(message, it) }.map { LegalFlag(locale, it, message) }
    }

private fun containsWholeWord(message: String, word: String): Boolean {
    // Not \b: it only knows ASCII letters, so "caf" would match inside "café".
    val pattern = """(?<![\p{L}\p{N}])${Regex.escape(word)}(?![\p{L}\p{N}])"""
    return Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(message)
}
