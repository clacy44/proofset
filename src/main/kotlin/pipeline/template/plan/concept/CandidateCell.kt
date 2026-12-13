package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.DirectionCell

/**
 * What one candidate of a request is asked to be: its [style] and the [cell] it is assigned inside that style, a value
 * on each of the five visible axes of a design that the style's grid offers. An axis that the grid has no value for is
 * null in the cell and is not checked.
 */
data class CandidateCell(
    val style: Style,
    val cell: DirectionCell
)
