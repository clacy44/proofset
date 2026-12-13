package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.richness.PlanRichness

/**
 * What scoring the richness of one plan came to: the [richness] (with its standard and gain), the [millis] the scoring
 * took, which the layoutSaved event tells, and whether it was [measured]. A score that was not measured ([NOT_SCORED])
 * has numbers that stand for nothing, and nothing is told or decided from them.
 */
internal class PlanScore(
    val richness: PlanRichness,
    val millis: Long,
    val measured: Boolean
)
