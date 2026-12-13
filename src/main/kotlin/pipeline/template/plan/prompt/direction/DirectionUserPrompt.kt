package io.github.clacy44.creative.pipeline.template.plan.prompt.direction

/** The line that ends the request of a candidate: what to answer. */
private const val ANSWER_LINE = "Answer with the art direction as one JSON object: name, idea and direction."

/** The line that ends the request of a revision. */
private const val REVISION_ANSWER_LINE =
    "Answer with ONE complete new direction as one JSON object: change what the person's direction asks and keep everything else of the direction above."

/**
 * The words of one candidate to art-direct: the brand and the campaign as the plain request writes them, the pictures,
 * the formats by shape with the key of the direction that places the photograph in each, then either the candidate (its
 * style, density and cell, the other candidates, the worked directions) or, for a revision, the direction to revise, and
 * the person's direction.
 */
fun directionUserPrompt(brief: DirectionBrief): String = buildString {
    appendBrandAndCampaign(brief.plan)
    appendLine()

    if (brief.plan.pictures.isNotEmpty()) {
        appendPictures(brief.plan.pictures)
        appendLine()
    }

    appendFormats(brief.plan.formats)
    appendLine()

    val revises = brief.revises

    if (revises == null)
        appendAssignment(brief)
    else
        appendRevision(brief, revises)

    appendPersonsDirection(brief.plan.direction)
    appendLine()
    append(if (revises == null) ANSWER_LINE else REVISION_ANSWER_LINE)
}
