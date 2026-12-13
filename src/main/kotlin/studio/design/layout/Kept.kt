package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan

/**
 * The plan of the last answer of a candidate that was judged as a plan, with the shapes that passed every check in it:
 * what the next answer's passed shapes are taken from.
 */
internal class Kept(
    val plan: LayoutPlan,
    val shapes: Set<AspectClass>
)
