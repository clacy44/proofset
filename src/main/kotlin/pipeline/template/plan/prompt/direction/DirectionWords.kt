package io.github.clacy44.creative.pipeline.template.plan.prompt.direction

import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord

/** The word of this choice as an answer writes it, in quotes. */
internal inline fun <reified E : Enum<E>> E.inQuotes(): String = "\"${directionWord()}\""

/** The words of these choices as an answer writes them, each in quotes, with commas between and "or" before the last. */
internal inline fun <reified E : Enum<E>> Iterable<E>.quotedOr(): String = map { it.inQuotes() }.joinedBy("or")

/** The words of these choices as an answer writes them, each in quotes, with commas between and "and" before the last. */
internal inline fun <reified E : Enum<E>> Iterable<E>.quotedAnd(): String = map { it.inQuotes() }.joinedBy("and")

/** [this] as a list in a sentence: "a", "a or b", "a, b or c", with [conjunction] as the word before the last item. */
internal fun List<String>.joinedBy(conjunction: String): String =
    if (size <= 1) joinToString() else dropLast(1).joinToString(", ") + " $conjunction " + last()

/** One paragraph: [sentences] joined by a space on one line, so that each sentence is one whole literal. */
internal fun StringBuilder.appendParagraph(vararg sentences: String) {
    appendLine(sentences.joinToString(" "))
}
