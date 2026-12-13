package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.concept.workedPlanFor
import io.github.clacy44.creative.pipeline.template.plan.variety.mendVariety
import io.github.clacy44.creative.studio.design.look.Fault

/** The sentence of a reply that holds the plan it was asked to change. */
private const val SAME_LAYOUT_SENTENCE = "The model returned the same layout."

/** The sentence of a reply that holds the studio's own design that it was shown as the worked example. */
private const val SAME_AS_EXAMPLE_SENTENCE = "The model returned the studio's own design."

/**
 * The refusal of [accepted] when it is no new composition: it is the source of a revision, or the studio's worked
 * example of the family. Null when it is neither. The plan with its windows corrected ([mendedPictures]) is asked
 * the same, so that a window made larger cannot turn a plan into a copy that is saved. The worked example counts as it
 * stands and as the variety mend ([mendVariety]) leaves it, because an answer of a candidate that has a stance is mended
 * to it before it is judged.
 */
internal fun sameAsKnown(plan: DesignPlan, concept: PlanConcept?, accepted: AcceptedPlan): Judged? {
    // A revision that changes nothing is no answer to the direction; the reason can be mended, so it is asked again
    // once with it.
    if (plan.sourceDigest != null && planDigest(accepted.plan) == plan.sourceDigest)
        return sameLayout(SAME_LAYOUT_SENTENCE)

    // The worked example is the studio's design of the family, the one the request showed: an answer that is it is
    // not a new composition.
    if (planDigest(accepted.plan) in concept?.let { workedDigests(it) }.orEmpty())
        return sameLayout(SAME_AS_EXAMPLE_SENTENCE)

    return null
}

/** The digests of the worked example of [concept], as it stands and as the variety mend leaves it; none without one. */
private fun workedDigests(concept: PlanConcept): Set<String> {
    val worked = workedPlanFor(concept) ?: return emptySet()

    return setOf(planDigest(worked), planDigest(mendVariety(worked, concept).plan))
}

private fun sameLayout(sentence: String) = Judged(
    stage = "rules",
    outcome = "refusedAsSame",
    problems = listOf(sentence),
    canRepair = true,
    faults = listOf(Fault(shape = null, sentence = sentence))
)
