package io.github.clacy44.creative.studio.design.look

/**
 * The paragraph of a repair request after a refusal that says what its first pictures are: the writer's previous
 * answer as the studio corrected and drew it, one picture for each line of [rendered] ("the tall shape at Half-page
 * 300x600"), and that the faults it tells follow below.
 */
internal fun refusalRenderedNote(rendered: List<String>): String = renderedNote(rendered, "corrected and drew it", "below")

/**
 * The paragraph of a look repair request that says what its first pictures are: the writer's previous answer as the
 * studio drew it, one picture for each line of [rendered], and that the faults it tells are the ones listed above.
 */
internal fun lookRenderedNote(rendered: List<String>): String = renderedNote(rendered, "drew it", "above")

private fun renderedNote(rendered: List<String>, drew: String, faults: String): String {
    val one = rendered.size == 1

    val opening = if (one) {
        "The first picture sent with this request is your previous answer as the studio $drew: it is ${rendered.single()}."
    } else {
        "The first ${rendered.size} pictures sent with this request are your previous answer as the studio $drew: ${listed(rendered)}."
    }

    val after = if (one) "it" else "them"
    val drawings = if (one) "drawing" else "drawings"
    val show = if (one) "it shows" else "they show"

    return listOf(
        opening,
        "Gray boxes stand in for the logo and for words this request does not send; they are not faults.",
        "The pictures after $after are the campaign's photographs, as in the first request.",
        "Look at the $drawings before you mend: $show the faults named $faults."
    ).joinToString(" ")
}

private fun listed(rendered: List<String>): String =
    rendered.mapIndexed { i, line -> if (i == 0) "picture 1 is $line" else "picture ${i + 1} $line" }.joinToString(", ")
