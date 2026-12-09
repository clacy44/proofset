package io.github.clacy44.creative.pipeline.template.plan.mend

import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan

/** A [plan] with the faults that are near misses corrected, and the corrections made ([mends]). */
data class CorrectedPlan(
    val plan: LayoutPlan,
    val mends: List<Mend>
)
