package io.github.clacy44.creative.pipeline.template.plan.proof.ground

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.limitRatio
import io.github.clacy44.creative.pipeline.render.color.missedRatio
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Finding
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import io.github.clacy44.creative.pipeline.template.plan.rules.word

/** What the sentences tell the writer to do about a shape that spoils the ground under the words. */
private const val REPAIR = "move that shape off the words, make it fainter, or take it out"

/** Whether the words of [this] lie where their worst ground does not give them the contrast they need. */
private fun WordsGroundMeasure.unreadable(): Boolean = worst < needed

/**
 * Whether the ground under the words of [this] changes more than a calm ground does ([CALM_GROUND_MAX]): asked of the
 * small texts only.
 */
private fun WordsGroundMeasure.restless(): Boolean = small && calm > CALM_GROUND_MAX

/** Why the words cannot be read on the ground under them. */
private fun WordsGroundMeasure.groundReason(): String {
    val lying = if (worstLayer == GROUND_NAME) "on the ground" else "where $worstLayer lies under them"

    return "its words have contrast ${missedRatio(worst, needed, 1)} to 1 $lying and need ${limitRatio(needed, 1)} to 1; $REPAIR"
}

/** Why the ground under the words is not calm. */
private fun WordsGroundMeasure.calmReason(): String =
    "the ground under its words is not calm: ${calmLayer ?: GROUND_NAME} changes it by ${missedRatio(calm, CALM_GROUND_MAX, 1)} to 1 where it lies over part of a line, and the most a calm ground changes is ${limitRatio(CALM_GROUND_MAX, 1)} to 1; $REPAIR"

/**
 * The sentences of the proof for one built [document]: each begins with the slot of a text whose words cannot be read on
 * the ground under them, in the order of the layers. The calm ground is not part of the proof: it is a finding of the
 * designer's picture stage ([wordsGroundFindings]). [renderContext] is the one the proof measured the text in; [shape] is
 * the shape of the size.
 */
internal fun wordsGroundProblems(document: CreativeDocument, renderContext: RenderContext, shape: AspectClass): List<String> =
    wordsGroundMeasures(document, renderContext, shape)
        .filter { it.unreadable() }
        .map { "${it.slot}: ${it.groundReason()}" }

/**
 * The findings of the picture rules for the [measures] of one run: for each shape, the text whose words are furthest below
 * the contrast they need ([Kind.WORDS_GROUND]) and the small text with the steepest step in its ground
 * ([Kind.WORDS_GROUND_CALM]), each in a sentence that begins with the shape, the slot and the size.
 */
internal fun wordsGroundFindings(measures: List<WordsGroundMeasure>): List<Finding> =
    measures.groupBy { it.shape }.values.flatMap { group ->
        listOfNotNull(
            group.filter { it.unreadable() }.minByOrNull { it.worst - it.needed }?.let {
                finding(Kind.WORDS_GROUND, it, it.groundReason())
            },
            group.filter { it.restless() }.maxByOrNull { it.calm }?.let {
                finding(Kind.WORDS_GROUND_CALM, it, it.calmReason())
            }
        )
    }

private fun finding(kind: Kind, measure: WordsGroundMeasure, reason: String): Finding =
    Finding(
        kind = kind,
        shape = measure.shape,
        label = null,
        sentence = "${measure.shape.word} ${measure.slot} (${measure.where}): $reason"
    )
