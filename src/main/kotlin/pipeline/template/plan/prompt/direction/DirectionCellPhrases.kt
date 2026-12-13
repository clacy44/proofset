package io.github.clacy44.creative.pipeline.template.plan.prompt.direction

import io.github.clacy44.creative.pipeline.template.plan.concept.planTypeWord
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.DirectionCell
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.named
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.phrase
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType

/** One axis of a cell as the model is told it: the [axis] and the [phrase] that CellRules names its value by. */
internal class CellPhrase(
    val axis: String,
    val phrase: String
)

/** The axes that [cell] assigns, in the order of the cell, each with the phrase of its value. */
internal fun cellPhrases(cell: DirectionCell): List<CellPhrase> = buildList {
    cell.skeleton?.let { add(CellPhrase("skeleton", it.phrase)) }
    cell.riders?.let { add(CellPhrase("riders", it.named())) }
    cell.ground?.let { add(CellPhrase("ground", it.phrase)) }
    cell.position?.let { add(CellPhrase("photograph", it.phrase())) }
    cell.contrast?.let { add(CellPhrase("type contrast", it.phrase)) }
    cell.tone?.let { add(CellPhrase("tone", toneCellPhrase(it))) }
}

/** The phrase of a toned backdrop in a cell: the tone's word and what it does, with the cut-out product staying in its colors on top. */
private fun toneCellPhrase(tone: PictureTone): String = when (tone) {
    PictureTone.DEEP -> "photo.tone \"deep\": the backdrop is black and white, darker and stronger in contrast, and the cut-out product stays in its colors on top"
    else -> "photo.tone \"${tone.name.lowercase()}\": the backdrop is black and white, and the cut-out product stays in its colors on top"
}

/**
 * The line that names the candidate numbered [layout] of the request when it is asked for a direction: its [style]
 * (none when the request has no style) and the phrases of its [cell].
 */
fun directedSiblingLine(layout: Int, style: Style?, cell: DirectionCell): String {
    val parts = listOfNotNull(style?.directionWord()) + cellPhrases(cell).map { it.phrase }

    return "layout $layout: ${parts.joinToString(", ")}"
}

/** The line that names the candidate numbered [layout] of the request when it is asked for a plan of the [family]. */
fun plainSiblingLine(layout: Int, family: PlanType): String = "layout $layout: a plan of the ${planTypeWord(family)} family"
