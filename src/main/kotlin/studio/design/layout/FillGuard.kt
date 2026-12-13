package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind

/** The class and the kind of each finding the picture rules make of a plan. */
internal typealias FindingKinds = Set<Pair<AspectClass, Kind>>

/**
 * True when a filled plan is no worse than the plan as it was: the picture rules find no kind of fault in a class that they did not
 * find before ([after] held by [before]), and no size leaves out or squeezes a line that it kept ([leftOutAfter] held by
 * [leftOutBefore]). What the plan as it was had is read only when the filled plan has something for it to be compared with: an empty
 * set is held by every set. The one exception is a [directed] plan whose fill lifts a scrim or a headline off a product (a cover the
 * plan as it was had and the filled plan has not): the picture rules refuse the plan as it was, so a window that leaves out the
 * lines it has no room for is the lesser fault.
 */
internal fun fillIsNoWorse(
    directed: Boolean,
    before: () -> FindingKinds,
    after: FindingKinds,
    leftOutBefore: () -> Set<String>,
    leftOutAfter: Set<String>
): Boolean {
    val found by lazy(before)

    if (after.isNotEmpty() && !found.containsAll(after))
        return false

    if (leftOutAfter.isEmpty())
        return true

    val coverLifted = directed && found.any { (shape, kind) -> kind == Kind.COVER && (shape to kind) !in after }

    return coverLifted || leftOutBefore().containsAll(leftOutAfter)
}
