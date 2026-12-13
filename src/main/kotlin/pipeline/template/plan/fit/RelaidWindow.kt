package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout

/** The layout of a class re-laid so that its window shows every known product whole, the pair that fits it there, and the [mend] that tells it. */
internal class RelaidWindow(
    val layout: ShapeLayout,
    val choice: FitChoice,
    val mend: Mend,
    val storyRows: Int? = null,
    val others: Map<AspectClass, ShapeLayout> = emptyMap()
)
