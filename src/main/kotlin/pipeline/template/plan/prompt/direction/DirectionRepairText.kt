package io.github.clacy44.creative.pipeline.template.plan.prompt.direction

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofFault
import io.github.clacy44.creative.pipeline.template.plan.rules.word

/** The most reasons a request for an answer that is no direction tells. */
private const val MAX_REPAIR_REASONS = 16

/** The most characters of one reason in a request for an answer that is no direction. */
private const val MAX_REASON_LENGTH = 400

/** The line that ends every repair request: the whole direction again, in the candidate's style, density and cell. */
private const val RETURN_LINE = "Return the whole corrected direction as one JSON object: name, idea and direction. Keep this candidate's style, density and cell."

/**
 * The request after an answer that is no art direction (not JSON, cut off, a key in it): the first request again, the
 * answer as it was and the reasons.
 */
fun directionAnswerRepairText(first: String, answer: String, reasons: List<String>): String = buildString {
    append(first)
    appendLine()
    appendLine()
    appendLine("Your previous answer:")
    appendLine(answer)
    appendLine()
    appendLine("The answer could not be read as an art direction for these reasons:")
    reasons.take(MAX_REPAIR_REASONS).forEachIndexed { i, reason -> appendLine("${i + 1}. ${reason.take(MAX_REASON_LENGTH)}") }
    appendLine()
    append(RETURN_LINE)
}

/**
 * The request after a direction the studio expanded and judged: the first request again, the [previous] direction as
 * text, what the studio changed or left out of it ([mends]), the paragraph that says what the first pictures are when
 * the studio drew its layouts ([rendered], one line for each drawing), the [faults] by class of size, each class with
 * the keys of the direction that decide it, and the line that asks for the whole corrected direction. The sentences of
 * the faults are measured facts and are printed as they are.
 */
fun directionRepairText(
    first: String,
    previous: String,
    mends: List<Mend>,
    faults: List<ProofFault>,
    rendered: List<String>
): String = buildString {
    append(first)
    appendLine()
    appendLine()
    appendLine("Your previous direction:")
    appendLine(previous)

    if (mends.isNotEmpty()) {
        appendLine("The studio expanded it into a layout for every size by its laws. It changed or left out these, and it will do so again for the same words:")
        mends.forEach { appendLine("- ${mendLine(it)}") }
    }

    if (rendered.isNotEmpty())
        appendLine(directionRenderedNote(rendered))

    if (faults.isNotEmpty()) {
        appendParagraph(
            "The layouts made from it were refused for these faults, by class of size.",
            "Where a sentence names cells, columns, rows, panels or windows, those are the studio's to set: change the words of your direction named after each class instead."
        )
        (AspectClass.entries + null).forEach { shape ->
            appendClass(shape, faults.filter { it.shape == shape }.map { it.sentence }.distinct())
        }
    }

    appendLine()
    append(RETURN_LINE)
}

/** The faults of one class of size (or of the whole design, for null), then the keys of the direction that decide them. */
private fun StringBuilder.appendClass(shape: AspectClass?, sentences: List<String>) {
    if (sentences.isEmpty())
        return

    val where = if (shape == null) "whole design" else "${shape.word} class"

    appendLine()
    sentences.forEachIndexed { i, sentence -> appendLine("${i + 1}. $sentence") }
    appendLine("In the $where, your direction decides this through: ${keysDeciding(shape).joinedBy("and")}.")
}

/** A correction as a line of a request: its sentence, with the class in front of it unless the sentence already begins with it. */
private fun mendLine(mend: Mend): String {
    val shape = mend.shape?.word ?: return mend.sentence
    val startsWithShape = mend.sentence.startsWith("$shape ") || mend.sentence.startsWith("$shape:")

    return if (startsWithShape) mend.sentence else "$shape: ${mend.sentence}"
}
