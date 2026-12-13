package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend

/**
 * What the picture stage came to for one plan: the plan as the studio fitted it, the shapes it fitted, and the picture
 * rules' sentences for it, and the [mends] that tell the windows the fit laid anew.
 */
internal class PictureJudgment(
    val accepted: AcceptedPlan,
    val fitted: List<String>,
    val problems: List<String>,
    val mends: List<Mend> = emptyList()
)
