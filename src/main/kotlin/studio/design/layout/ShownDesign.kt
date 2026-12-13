package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.variety.PlanSignature

/**
 * What a design made earlier for the campaign looks like to the likeness check: its [signature], and the art
 * [direction] its saved plan carries, null for a plan the model wrote itself.
 */
internal class ShownDesign(
    val signature: PlanSignature,
    val direction: ArtDirection? = null
)
