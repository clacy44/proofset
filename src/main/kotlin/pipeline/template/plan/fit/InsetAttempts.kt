package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.direct.law.Axis
import io.github.clacy44.creative.pipeline.template.plan.fill.counted
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.word

/** The most columns a window of an upright class is narrowed by on each side. */
private const val INSET_STEPS = 3

/**
 * The layouts of [layout] with its window of an upright class narrowed by one to [INSET_STEPS] columns on each side (the window
 * stays centered, so the product does too): a window of the same rows that is narrower is as good a window for a whole pack as a
 * taller one, where the words leave no more rows. None for a side class, a window that does not span the artboard, or a layout
 * with no picture.
 */
internal fun insetAttempts(shape: AspectClass, layout: ShapeLayout, axis: Axis, noun: String): Sequence<Attempt> {
    val picture = layout.picture
    val area = picture?.area

    if (picture == null || area == null || axis != Axis.UPRIGHT || area.x != 0 || area.w != GRID)
        return emptySequence()

    return (1..INSET_STEPS).asSequence().map {
        val sentence = "The ${shape.word} narrows the photograph's window to ${counted(GRID - 2 * it, "column")}, centered, so that the whole $noun shows."

        Attempt(layout.copy(picture = picture.copy(area = area.copy(x = it, w = GRID - 2 * it))), sentence)
    }
}
