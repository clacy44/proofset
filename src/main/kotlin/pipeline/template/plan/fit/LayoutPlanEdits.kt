package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.mend.with
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Picture
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout

/** [this] with [layout] as the layout of [shape], the wide banner and the strip included. */
internal fun LayoutPlan.withLayout(shape: AspectClass, layout: ShapeLayout): LayoutPlan = when (shape) {
    AspectClass.WIDE -> copy(layouts = layouts.copy(wide = layout))
    AspectClass.STRIP -> copy(layouts = layouts.copy(strip = layout))
    else -> with(shape, layout)
}

internal fun LayoutPlan.withPictures(changes: Map<AspectClass, Picture>): LayoutPlan {
    fun ShapeLayout.at(shape: AspectClass): ShapeLayout = changes[shape]?.let { copy(picture = it) } ?: this

    return copy(
        layouts = layouts.copy(
            skyscraper = layouts.skyscraper.at(AspectClass.SKYSCRAPER),
            tall = layouts.tall.at(AspectClass.TALL),
            portrait = layouts.portrait.at(AspectClass.PORTRAIT),
            square = layouts.square.at(AspectClass.SQUARE),
            landscape = layouts.landscape.at(AspectClass.LANDSCAPE),
            wide = layouts.wide?.at(AspectClass.WIDE),
            strip = layouts.strip?.at(AspectClass.STRIP)
        )
    )
}
