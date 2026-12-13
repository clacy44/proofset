package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID

/**
 * [layout], the compiled layout of [shape], with its picture centered on the exact anchor the plan keeps for the class ([LayoutPlan.pictureAnchors]) and drawn as given (the builder does
 * not move a crop that was measured). Only a photograph over the whole artboard takes it: a class whose window was laid beside the words after the anchor was found draws its named focus.
 */
internal fun LayoutPlan.anchored(layout: ClassLayout, shape: AspectClass): ClassLayout {
    val anchor = pictureAnchors?.get(shape) ?: return layout
    val hero = layout.hero ?: return layout

    if (layouts[shape]?.picture?.area != Area(0, 0, GRID, GRID))
        return layout

    return layout.copy(hero = hero.copy(focusX = anchor.x, focusY = anchor.y, exact = true))
}
