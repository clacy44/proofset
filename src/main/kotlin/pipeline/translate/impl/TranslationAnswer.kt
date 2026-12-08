package io.github.clacy44.creative.pipeline.translate.impl

import io.github.clacy44.creative.pipeline.generate.impl.readShortAnswer
import io.github.clacy44.creative.pipeline.generate.impl.stringOrNull
import io.github.clacy44.creative.pipeline.translate.CopyField
import io.github.clacy44.creative.pipeline.translate.FieldFailed
import io.github.clacy44.creative.pipeline.translate.FieldOutcome
import io.github.clacy44.creative.pipeline.translate.FieldWritten
import io.github.clacy44.creative.pipeline.translate.TranslationRequest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** The key of the answer in which the model says it will not write the words. */
internal const val REFUSAL_KEY = "refusal"

/** What reading an answer comes to. */
internal sealed interface AnswerReading {
    /** The answer was in shape: one outcome for each field that was asked for. */
    data class Fields(val fields: Map<CopyField, FieldOutcome>) : AnswerReading

    /** The model refused; [reason] is its sentence, or null when it gave none. */
    data class Refused(val reason: String?) : AnswerReading

    /** The answer is not in the shape that was asked for; [sentence] says why. */
    data class Unusable(val sentence: String) : AnswerReading
}

/**
 * Reads the model's [text] as the answer to [request]. The answer is one JSON object. Its keys are the names of the
 * fields that were asked for, each with a string (the badge: a list of strings), or the one key "refusal" with a
 * sentence. A key that is not the name of a field is an unusable answer; a field that was not asked for is ignored.
 * Each field that was asked for is checked on its own by [checkField], so one bad field does not cost the others.
 * Total, whatever the text is.
 */
internal fun readTranslation(text: String, request: TranslationRequest): AnswerReading = readShortAnswer(text, { AnswerReading.Unusable(it) }) { root ->
    val answer = root as? JsonObject ?: return@readShortAnswer AnswerReading.Unusable("The answer was not one JSON object.")
    val named = CopyField.entries.map { it.key }.toSet()
    val stranger = answer.keys.firstOrNull { it != REFUSAL_KEY && it !in named }
    when {
        REFUSAL_KEY in answer -> refusedBy(answer)
        stranger != null -> AnswerReading.Unusable("The answer had a field that was not asked for.")
        else -> AnswerReading.Fields(request.source.keys.sortedBy { it.ordinal }.associateWith { field -> checkField(field, answer[field.key], request) })
    }
}

/** A refusal is the one key "refusal" with a sentence; anything else beside it is not the shape that was asked for. */
private fun refusedBy(answer: JsonObject): AnswerReading {
    val sentence = answer.getValue(REFUSAL_KEY).stringOrNull()
    return when {
        answer.size > 1 -> AnswerReading.Unusable("The answer refused and also held words.")
        sentence == null -> AnswerReading.Unusable("The refusal was not a sentence.")
        else -> AnswerReading.Refused(sentence)
    }
}

/**
 * The outcome for [field] from what the answer holds under its key ([element], null when it holds none): the shape
 * first, then each line, then the names.
 */
internal fun checkField(field: CopyField, element: JsonElement?, request: TranslationRequest): FieldOutcome {
    val lines = when (val read = linesOf(field, element)) {
        is Lines.Read -> read.lines
        is Lines.Bad -> return FieldFailed(read.problem)
    }
    val problem = lines.firstNotNullOfOrNull { lineProblem(field, it) }
        ?: lines.size.takeIf { it > field.lines }?.let { "It had $it lines, and at most ${field.lines} fit." }
        ?: nameProblem(request.source.getValue(field).joinToString(" "), lines.joinToString(" "), request.namesToKeep)
        ?: avoidProblem(lines, request.wordsToAvoid)
    return if (problem == null) FieldWritten(lines) else FieldFailed(problem)
}

private sealed interface Lines {
    data class Read(val lines: List<String>) : Lines

    data class Bad(val problem: String) : Lines
}

/**
 * The trimmed lines of [element]: one string for a field of one line, a list of strings for the badge; blank badge
 * lines are left out.
 */
private fun linesOf(field: CopyField, element: JsonElement?): Lines {
    if (element == null) return Lines.Bad("The answer had nothing for this field.")
    val raw = when {
        field.lines == 1 -> listOf(element.stringOrNull() ?: return Lines.Bad("It was not text."))
        else -> ((element as? JsonArray) ?: return Lines.Bad("It was not a list of lines.")).map { it.stringOrNull() ?: return Lines.Bad("It was not a list of lines.") }
    }
    val lines = raw.map { it.trim() }.filter { it.isNotEmpty() }
    return if (lines.isEmpty()) Lines.Bad("It was empty.") else Lines.Read(lines)
}

/**
 * What is wrong with one [line] of [field] by itself, or null: a line break or another control character inside it, or
 * more characters than the field allows.
 */
private fun lineProblem(field: CopyField, line: String): String? = when {
    line.any { it == '\n' || it == '\r' } -> "It ran over more than one line."
    line.any { it.isISOControl() } -> "It held a control character."
    line.length > field.limit -> "It had ${line.length} characters, and the limit is ${field.limit}."
    else -> null
}

/**
 * The first of [avoid] that the [lines] hold, as a sentence; null when none is there. A word or phrase is found
 * whatever its letter case, and only where a letter or digit does not run on at either end (so "sale" is not found
 * inside "wholesale").
 */
private fun avoidProblem(lines: List<String>, avoid: List<String>): String? {
    val text = lines.joinToString(" ")
    return avoid
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .firstOrNull { word -> wholeWord(word).containsMatchIn(text) }
        ?.let { "It used \"$it\", which the brand kit asks to avoid." }
}

/** The pattern for [word] as a whole word or phrase, ignoring letter case. */
private fun wholeWord(word: String): Regex = Regex(
    "(?<![\\p{L}\\p{N}])" + Regex.escape(word) + "(?![\\p{L}\\p{N}])",
    RegexOption.IGNORE_CASE
)

/**
 * The first of [names] that the [source] words hold and the [written] words do not (ignoring letter case), as a
 * sentence; null when every name stayed.
 */
private fun nameProblem(source: String, written: String, names: List<String>): String? =
    names.firstOrNull { source.contains(it, ignoreCase = true) && !written.contains(it, ignoreCase = true) }
        ?.let { "It changed the name \"$it\", which has to stay as it is." }
