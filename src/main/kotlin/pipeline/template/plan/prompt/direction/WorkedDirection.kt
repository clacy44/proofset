package io.github.clacy44.creative.pipeline.template.plan.prompt.direction

import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style

/**
 * A direction written for another campaign, shown to a candidate to teach the format: the [style] and the [density]
 * it is an example of, and its [answer] with the three keys the studio writes (style, density and system) left out.
 */
class WorkedDirection(
    val style: Style,
    val density: Density,
    val answer: DirectedAnswer
)
