package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet

/**
 * What a style allows of the four axes on which the candidates of a request are made to differ: the families, the
 * motifs, the grounds and the type sets a concept of that style may have ([styleSets]).
 */
internal class StyleSet(
    val families: Set<PlanType>,
    val motifs: Set<PlanMotif>,
    val grounds: Set<PlanGround>,
    val typeSets: Set<TypeSet>
)
