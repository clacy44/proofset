package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.variety.PlanSignature

/**
 * What a candidate of a request looks like once its answer has passed every check: its [signature], whether it
 * carries a studio design system ([system]), because two candidates that both do are held to a lower floor of likeness
 * than two that do not, and the art [direction] its plan carries, the one it was
 * expanded from, null for a plan the model wrote itself.
 */
internal class PassedSignature(
    val signature: PlanSignature,
    val system: Boolean,
    val direction: ArtDirection? = null
)
