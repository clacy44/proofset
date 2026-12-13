package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.template.plan.direct.rules.DirectionCell

/**
 * The rule of a cast, in one place: the cells [first] and [second] are different designs when they differ in at least
 * [MIN_DIFFERING_AXES] of the five axes and in at least one of skeleton, riders and ground. Only an axis that both cells
 * assign counts. A design that has the other's skeleton, riders and ground and only another photograph position and type
 * contrast is the same design mirrored or with another accent.
 */
internal fun differentDesigns(first: DirectionCell, second: DirectionCell): Boolean {
    val ofSystem = listOf(first.skeleton to second.skeleton, first.riders to second.riders, first.ground to second.ground)
        .any { (a, b) -> a != null && b != null && a != b }

    return ofSystem && differingAxes(first, second) >= MIN_DIFFERING_AXES
}
