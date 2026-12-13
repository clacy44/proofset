package io.github.clacy44.creative.studio.design.look

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.rules.word

/** The most distinct faults a repair request tells for one shape. */
internal const val MAX_FAULTS_PER_SHAPE = 4

/** The most distinct faults a repair request tells in all. */
internal const val MAX_FAULTS_IN_BRIEF = 12

/** The most characters of one reason in a repair request. */
internal const val MAX_REASON_LENGTH = 400

/** The word that heads the faults of the plan as a whole (its name, its idea, its family) in a repair request. */
private const val PLAN_HEADING =
    "plan"

/**
 * The standing line of a repair request that asks for the device to be kept: the moves that keep it come first and
 * leaving it out is the last resort.
 */
private const val KEEP_THE_DEVICE =
    "Mend each fault by keeping what you drew: " +
        "slide a device along its edge, " +
        "shrink it or lower its opacity before you move it elsewhere, " +
        "and leave a device out only when nothing else mends the fault."

/** [words] as a list in a sentence: "tall", "tall and square", "skyscraper, tall and square". */
internal fun wordsOf(words: List<String>): String =
    if (words.size <= 1) words.joinToString() else words.dropLast(1).joinToString(", ") + " and " + words.last()

/**
 * What the next request says about the answer the studio has judged: the plan as the studio corrected it ([plan],
 * compact text), the corrections it made ([mends]), the shapes that passed every check and are kept as they are
 * ([kept]), what is wrong with the others ([faults]), and the pieces the picture rules add: the shapes whose zoom and
 * focus the studio set ([fitted]), the smallest windows ([windows]) and the ranges of a window's width over its height
 * ([ranges]). [first] is the first request, which it repeats. [rendered] holds one line for each drawing of the
 * answer that goes with the request ("the tall shape at Half-page 300x600"); the request says what those pictures
 * are only when there are some.
 */
internal class RepairBrief(
    val first: String,
    val plan: String,
    val mends: List<Mend>,
    val kept: Set<AspectClass>,
    val faults: List<Fault>,
    val fitted: List<String> = emptyList(),
    val windows: List<String> = emptyList(),
    val ranges: List<String> = emptyList(),
    val rendered: List<String> = emptyList()
) {

    /**
     * The faults the request tells: distinct sentences, at most [MAX_FAULTS_PER_SHAPE] for a shape and
     * [MAX_FAULTS_IN_BRIEF] in all, taken one shape at a time so that every shape that failed is named.
     */
    val shown: List<Fault> = shownFaults(faults)

    /**
     * The request: the first request again, the answer as corrected, the corrections, the shapes that are kept, and the
     * faults of the others shape by shape.
     */
    fun text(): String = buildString {
        append(first)
        appendLine()
        appendLine()
        appendLine("Your previous answer, as the studio corrected it:")
        appendLine(plan)

        if (mends.isNotEmpty()) {
            appendLine("The studio made these corrections; keep them:")
            mends.forEach { appendLine("- ${mendLine(it)}") }
        }

        if (rendered.isNotEmpty())
            appendLine(refusalRenderedNote(rendered))

        val keptWords = planShapes.filter { it in kept }.map { it.word }

        if (keptWords.isNotEmpty())
            appendLine("These shapes passed every check and are kept exactly as they are; a change you make to them is ignored: ${wordsOf(keptWords)}. The type, the type set and the headline accent are kept as they are too.")

        appendLine(if (keptWords.isEmpty()) "Rewrite these shapes:" else "Rewrite only these shapes:")

        for ((heading, shapeFaults) in groupsOf(shown)) {
            appendLine(heading)
            shapeFaults.forEachIndexed { i, fault -> appendLine("${i + 1}. ${fault.sentence.take(MAX_REASON_LENGTH)}") }
        }

        if (shown.size < faults.distinctBy { it.shape to it.sentence.take(MAX_REASON_LENGTH) }.size)
            appendLine("Faults beyond these are left out of the list; the studio judges every check again on your answer.")

        appendLine(KEEP_THE_DEVICE)

        // The faults measure the plan the studio fitted, not the answer as it was written: say which shapes were
        // fitted, so that zoom and focus are not the model's to change.
        if (fitted.isNotEmpty())
            appendLine("The studio set zoom and focus of the photograph in ${wordsOf(fitted)}; change the windows, not zoom or focus.")

        if (windows.isNotEmpty()) {
            appendLine()
            appendLine("The smallest window of each shape named above, which the studio fits the photograph to:")
            windows.forEach { appendLine(it) }
        }

        if (ranges.isNotEmpty()) {
            appendLine()
            appendLine("Each shape named above keeps every product whole only when its window's width in cells divided by its height in cells is inside the range below for every product; where the window is already as wide as the artboard make it shorter, and where it is already as tall make it narrower:")
            ranges.forEach { appendLine(it) }
        }

        appendLine()
        append(
            if (keptWords.isEmpty())
                "Return the whole corrected plan as JSON only."
            else
                "Return the whole plan as JSON only, with the kept shapes copied unchanged."
        )
    }
}

/**
 * A correction as a line of a request: its sentence, with the shape in front of it unless the sentence already begins
 * with it.
 */
private fun mendLine(mend: Mend): String {
    val shape = mend.shape?.word ?: return mend.sentence
    val startsWithShape = mend.sentence.startsWith("$shape ") || mend.sentence.startsWith("$shape:")

    return if (startsWithShape) mend.sentence else "$shape: ${mend.sentence}"
}

/**
 * The faults grouped under their heading, the plan's own first and then the shapes in the order of [planShapes]; each
 * group keeps its faults in the order they came.
 */
private fun groupsOf(faults: List<Fault>): List<Pair<String, List<Fault>>> =
    (listOf<AspectClass?>(null) + planShapes).mapNotNull { shape ->
        faults
            .filter { it.shape == shape }
            .takeIf { it.isNotEmpty() }
            ?.let { (shape?.word ?: PLAN_HEADING) to it }
    }

/**
 * The faults a request tells out of [faults]: [spreadFaults] with [MAX_FAULTS_PER_SHAPE] for a shape and
 * [MAX_FAULTS_IN_BRIEF] in all.
 */
internal fun shownFaults(faults: List<Fault>): List<Fault> = spreadFaults(faults, MAX_FAULTS_PER_SHAPE, MAX_FAULTS_IN_BRIEF)

/**
 * At most [total] of [faults], and at most [perShape] under one shape, distinct sentences only, taken in rounds (the
 * first of each shape, then the second of each) so that a list cut short still names every shape that failed. They come
 * back in the order of [faults].
 */
internal fun spreadFaults(faults: List<Fault>, perShape: Int, total: Int): List<Fault> {
    val distinct = faults.distinctBy { it.shape to it.sentence.take(MAX_REASON_LENGTH) }
    val byShape = distinct.groupBy { it.shape }.values.map { it.take(perShape) }
    val picked = mutableSetOf<Fault>()
    var round = 0

    while (picked.size < total && round < perShape) {
        for (group in byShape)
            if (picked.size < total)
                group.getOrNull(round)?.let { picked += it }

        round++
    }

    return distinct.filter { it in picked }
}

/**
 * The request after an answer that is no plan (not JSON, cut off, a key in it): the first request again, the answer as
 * it was and the reasons.
 */
internal fun answerRepairText(first: String, answer: String, reasons: List<String>): String = buildString {
    append(first)
    appendLine()
    appendLine()
    appendLine("Your previous answer:")
    appendLine(answer)
    appendLine()
    appendLine("It was refused for these reasons:")
    reasons.take(MAX_REPAIR_REASONS).forEachIndexed { i, reason ->
        appendLine("${i + 1}. ${reason.take(MAX_REASON_LENGTH)}")
    }
    appendLine()
    append("Return the whole corrected plan as JSON only.")
}

/** The most reasons a request for an answer that is no plan tells. */
private const val MAX_REPAIR_REASONS = 16

/**
 * The first request again, then the answer that passed, the faults the look saw in the studio's own words, what the
 * first pictures are when the look's drawings ([rendered]) go with the request, and what is asked of the mended
 * answer.
 */
internal fun lookRepairText(
    first: String,
    answer: String,
    sentences: List<String>,
    fitted: List<String>,
    shapes: List<String>,
    rendered: List<String> = emptyList()
): String = buildString {
    append(first)
    appendLine()
    appendLine()
    appendLine("Your previous answer:")
    appendLine(answer)
    appendLine()
    appendLine("It passed every check, and was then looked at as finished pictures; these faults were seen:")
    sentences.take(MAX_REPAIR_REASONS).forEachIndexed { i, sentence ->
        appendLine("${i + 1}. ${sentence.take(MAX_REASON_LENGTH)}")
    }

    if (rendered.isNotEmpty())
        appendLine(lookRenderedNote(rendered))

    if (fitted.isNotEmpty())
        appendLine("The studio set zoom and focus of the photograph in ${wordsOf(fitted)}; change the windows, not zoom or focus.")

    appendLine(KEEP_THE_DEVICE)
    appendLine("Mend only these faults, in the ${wordsOf(shapes)} ${if (shapes.size == 1) "shape" else "shapes"}; write every other shape exactly as it is in your previous answer.")
    append("Return the whole corrected plan as JSON only.")
}
