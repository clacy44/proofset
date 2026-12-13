package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.fill.FilledPlan
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsMeter
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout

/**
 * [this] fill of the words, and [cleared] the clearing of the full photographs that followed it (clearFullPhotographs): the plan
 * is the cleared one, and a class the clearing laid anew (a shape that is not among its kept ones: the photograph set in a window beside the words) keeps no fill mend of the words, since the layout those words fitted is
 * not the one that is drawn. A class whose photograph the clearing placed or cropped keeps the layout the words fitted, and so the sentences that tell it, with the clearing's own after them.
 * [this] when the clearing changed nothing.
 */
internal fun FilledPlan.thenCleared(cleared: FilledPlan): FilledPlan {
    if (cleared.mends.isEmpty())
        return this

    val replaced = (cleared.shapes - cleared.kept.toSet()).toSet()

    return FilledPlan(
        accepted = cleared.accepted,
        shapes = (shapes + cleared.shapes).distinct(),
        mends = mends.filterNot { it.kind == MendKind.FILL && it.shape in replaced } + cleared.mends,
        refusals = refusals + cleared.refusals
    )
}

/**
 * [this] fill, and the story's law decided again where the clearing gave the tall class another window than [wasTall]: the story the words stage decided was laid in a window that is no longer
 * drawn, so the plan's story fields are reset, [lawStory] reads the plan as it is drawn, and the story mends of the words (the ones that name no class) are replaced by the law's own. [this]
 * when the tall class's window is as it was, or the plan cannot be compiled with the story fields reset.
 */
internal fun FilledPlan.thenStoried(lawStory: (AcceptedPlan, WordsMeter) -> FilledPlan, meter: WordsMeter, wasTall: ShapeLayout): FilledPlan {
    if (accepted.plan.direction == null || accepted.plan.layouts.tall.picture == wasTall.picture)
        return this

    val bare = accepted.plan.copy(storyRows = null, storyAtFoot = false, storyAtTop = false, storyCrop = null, storyLogoScale = null)
    val template = (compilePlan(bare, accepted.template.id) as? PlanResult.Ok<Template>)?.value ?: return this
    val storied = lawStory(AcceptedPlan(bare, template), meter)

    return FilledPlan(
        accepted = storied.accepted,
        shapes = shapes,
        mends = mends.filterNot { it.shape == null && it.kind == MendKind.FILL } + storied.mends,
        refusals = refusals
    )
}
