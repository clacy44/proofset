package io.github.clacy44.creative.pipeline.template.plan.mend

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.FittedPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.PictureJob
import io.github.clacy44.creative.pipeline.template.plan.fit.fitPlan

/**
 * [accepted] fitted again by the engine's own fit for [sizes] (every size of the job when none is given), with the mends the fit
 * tells for the windows it lays anew, which [PictureJob.fitted] leaves out.
 */
internal fun PictureJob.refit(accepted: AcceptedPlan, sizes: List<Format> = formats): FittedPlan = fitPlan(
    accepted = accepted,
    formats = sizes,
    content = content,
    tokens = tokens,
    fonts = fonts,
    pictures = pictures
)

/**
 * True when this fit laid the window of [shape] anew by the laws (it tells a window mend of that class): the plan it returns then
 * has a window that is not the one that was given, and a step that was judged on it did not hold by itself.
 */
internal fun FittedPlan.laysAnew(shape: AspectClass): Boolean = mends.any { it.shape == shape && it.kind == MendKind.WINDOW_CUT }
