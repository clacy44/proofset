package io.github.clacy44.creative.pipeline.template.plan.mend

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLayouts
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout

/**
 * These layouts with [layout] as the layout of [shape]; the wide and strip shapes are not the plan's to write, so they
 * change nothing.
 */
internal fun PlanLayouts.with(shape: AspectClass, layout: ShapeLayout): PlanLayouts = when (shape) {
    AspectClass.SKYSCRAPER -> copy(skyscraper = layout)
    AspectClass.TALL -> copy(tall = layout)
    AspectClass.PORTRAIT -> copy(portrait = layout)
    AspectClass.SQUARE -> copy(square = layout)
    AspectClass.LANDSCAPE -> copy(landscape = layout)
    AspectClass.WIDE, AspectClass.STRIP -> this
}

internal fun LayoutPlan.with(shape: AspectClass, layout: ShapeLayout): LayoutPlan = copy(layouts = layouts.with(shape, layout))
