package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanStance
import io.github.clacy44.creative.pipeline.template.plan.fill.FilledPlan
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsMeter
import io.github.clacy44.creative.pipeline.template.plan.fill.airyProblems
import io.github.clacy44.creative.pipeline.template.plan.fill.fillPlan
import io.github.clacy44.creative.pipeline.template.plan.fill.smallHeadlineProblems
import io.github.clacy44.creative.pipeline.template.plan.fit.FittedPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.clearFullPhotographs
import io.github.clacy44.creative.pipeline.template.plan.fit.fitLawStory
import io.github.clacy44.creative.pipeline.template.plan.fit.fitLawWords
import io.github.clacy44.creative.pipeline.template.plan.fit.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.CorrectedPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.MendedPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPictures
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts

/**
 * The studio's corrections, the fill and the stance a candidate is held to, which the judging calls: a test may put its
 * own in their place. [lawWords] is the fill of a plan that carries a direction (the fit of the words, LawWords.kt); [lawStory] is the story's law alone (its rows, its
 * photograph at the foot or across the top at a crop or an exact anchor, its logo's scale), which the judging tries when the guard turns [lawWords]' whole fill away; and [fullClear] is what follows [lawWords]
 * for a full photograph whose scene's product the scrim would cover (FullClear.kt). [fit] is the fit of the windows to the products
 * the studio knows the boxes of, which the picture stage runs before the picture rules (PlanFit.kt). [stance]
 * answers which stance the answer of a candidate is mended to and judged against: the
 * concept's own, or null for none, which judges the candidate as one that has no stance.
 */
internal class Corrections(
    val plan: (LayoutPlan) -> CorrectedPlan = ::mendPlan,
    val pictures: (
        AcceptedPlan,
        List<Format>,
        CreativeContent,
        BrandTokens,
        FontRegistry,
        List<LabeledFacts>
    ) -> MendedPlan? = ::mendPictures,
    val fill: (AcceptedPlan, WordsMeter?) -> FilledPlan = ::fillPlan,
    val airy: (LayoutPlan) -> List<String> = ::airyOfWritten,
    val smallHeadline: (AcceptedPlan, WordsMeter?) -> List<String> = ::smallHeadlineOfWritten,
    val stance: (PlanConcept) -> PlanStance? = { it.stance },
    val lawWords: (AcceptedPlan, WordsMeter) -> FilledPlan = { accepted, meter -> fitLawWords(accepted, meter).asFilled() },
    val lawStory: (AcceptedPlan, WordsMeter) -> FilledPlan = { accepted, meter -> fitLawStory(accepted, meter).asFilled() },
    val fullClear: (
        AcceptedPlan,
        List<Format>,
        CreativeContent,
        BrandTokens,
        FontRegistry,
        List<LabeledFacts>
    ) -> FilledPlan = ::clearFullPhotographs,
    val fit: (
        AcceptedPlan,
        List<Format>,
        CreativeContent,
        BrandTokens,
        FontRegistry,
        List<LabeledFacts>
    ) -> FittedPlan = ::fitPlan
)

/**
 * What a written plan leaves empty. A plan the laws expanded from an art direction is not asked: its cells are the laws', a
 * finding there names what the model cannot write, and the fit of the words fills it (LawWords.kt).
 */
private fun airyOfWritten(plan: LayoutPlan): List<String> = if (plan.direction == null) airyProblems(plan) else emptyList()

/** What a written plan's division of the frame costs the headline; not asked of an expanded direction, as [airyOfWritten]. */
private fun smallHeadlineOfWritten(accepted: AcceptedPlan, meter: WordsMeter?): List<String> =
    if (accepted.plan.direction == null) smallHeadlineProblems(accepted, meter) else emptyList()
