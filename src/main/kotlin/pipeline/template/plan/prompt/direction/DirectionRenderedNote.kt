package io.github.clacy44.creative.pipeline.template.plan.prompt.direction

/**
 * The paragraph of a repair request that says what its first pictures are: the writer's previous direction as the studio
 * expanded, corrected and drew it, one picture for each line of [rendered] ("the tall shape at Half-page 300x600"), and
 * that the faults it tells follow below. Singular for one picture, plural for several.
 */
internal fun directionRenderedNote(rendered: List<String>): String {
    val one = rendered.size == 1

    val opening = if (one)
        "The first picture sent with this request is your previous direction as the studio expanded, corrected and drew it: it is ${rendered.single()}."
    else
        "The first ${rendered.size} pictures sent with this request are your previous direction as the studio expanded, corrected and drew it: ${listed(rendered)}."

    val after = if (one) "it" else "them"
    val drawings = if (one) "drawing" else "drawings"
    val show = if (one) "it shows" else "they show"

    return listOf(
        opening,
        "Gray boxes stand in for the logo and for words this request does not send; they are not faults.",
        "The pictures after $after are the campaign's photographs, as in the first request.",
        "Look at the $drawings before you mend: $show the faults named below."
    ).joinToString(" ")
}

private fun listed(rendered: List<String>): String =
    rendered.mapIndexed { i, line -> if (i == 0) "picture 1 is $line" else "picture ${i + 1} $line" }.joinToString(", ")
