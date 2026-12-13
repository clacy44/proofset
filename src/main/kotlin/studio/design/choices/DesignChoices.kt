package io.github.clacy44.creative.studio.design.choices

import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style

/** The style and the density a request asked for, once checked: null is "any" for the style and "no band" for the density. */
internal class DesignChoices(
    val style: Style?,
    val density: Density?
)
