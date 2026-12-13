package io.github.clacy44.creative.pipeline.template.plan.prompt.direction

import io.github.clacy44.creative.pipeline.template.plan.direct.codec.encodeDirected
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord

/** The WORKED DIRECTIONS section: what they are for, then each under its style and density. */
internal fun StringBuilder.appendWorked(examples: List<WorkedDirection>) {
    appendLine("WORKED DIRECTIONS")
    appendParagraph(
        "Two directions written for other campaigns, in styles other than yours.",
        "They show the format only: do not copy their choices."
    )

    for (example in examples) {
        appendLine("style: ${example.style.directionWord()}, density: ${example.density.directionWord()}")
        appendLine(encodeDirected(example.answer))
    }
}
