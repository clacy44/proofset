package io.github.clacy44.creative.pipeline.template.plan.mend

import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan

/**
 * A plan the studio corrected: [accepted] is the corrected plan, which passed the written rules and compiled, and
 * [mends] says what was changed.
 */
class MendedPlan(
    val accepted: AcceptedPlan,
    val mends: List<Mend>
)
