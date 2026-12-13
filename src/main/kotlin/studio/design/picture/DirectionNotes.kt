package io.github.clacy44.creative.studio.design.picture

import io.github.clacy44.creative.pipeline.template.plan.fit.fitSentence
import io.github.clacy44.creative.pipeline.template.plan.prompt.PlanPictureNote
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureFactSentence

/**
 * What the direction request says of a photograph whose product the studio measured, in place of the plain request's fit
 * sentence: a direction does not write a window, so it is told only that the studio fits the picture.
 */
const val DIRECTED_FIT_SENTENCE =
    "The studio sets the zoom and the focus itself so that the whole product shows as large as the photograph's part of the layout allows."

/**
 * The picture notes of [look] for the request of a candidate that is asked for an art direction: each photograph's kind
 * sentence as the plain request has it and, where the plain request has a fit sentence, [DIRECTED_FIT_SENTENCE]. There is
 * no window guide and no sentence that speaks of a window or of cells, because a direction writes neither.
 */
internal fun DesignLook.directionNotes(): List<PlanPictureNote> = notes.map { note ->
    val picture = pictures.firstOrNull { it.number == note.product } ?: return@map note
    val fit = DIRECTED_FIT_SENTENCE.takeIf { fitSentence(picture.facts) != null }

    PlanPictureNote(
        product = note.product,
        attached = note.attached,
        width = note.width,
        height = note.height,
        facts = listOfNotNull(pictureFactSentence(picture.facts), fit),
        overLimit = note.overLimit
    )
}
