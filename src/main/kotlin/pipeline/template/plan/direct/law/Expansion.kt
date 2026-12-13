package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan

/**
 * What [expandDirection] gives: the [plan] with all seven layouts written, and the [notes], in the order the laws made
 * them, of what the laws left out or changed. The same direction and campaign always give an equal expansion.
 */
data class Expansion(
    val plan: LayoutPlan,
    val notes: List<LawNote>
)
