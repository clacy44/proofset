package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.proof.PlanProof
import io.github.clacy44.creative.studio.design.model.LayoutLookRecord

/**
 * What a candidate that passed is saved as: the plan and its proof, the number of the call whose answer it is, and what
 * the look at it came to (null when none was due). [score] is what scoring the plan's richness came to when that was
 * already done (the look-repair guard does it), else null. [alikeEarlier] is true for a design that looks like one already
 * made for the campaign, which it was asked once not to ([Judged.alikeEarlier]). [arrangementNote] is the sentence for the design's
 * card when its arrangement is still the same as another design's at many sizes, and null when it is not.
 */
internal class ToSave(
    val accepted: AcceptedPlan,
    val proof: PlanProof,
    val attempts: Int,
    val look: LayoutLookRecord?,
    val mends: List<Mend> = emptyList(),
    val score: PlanScore? = null,
    val alikeEarlier: Boolean = false,
    val arrangementNote: String? = null
) {

    fun withLook(record: LayoutLookRecord) = ToSave(accepted, proof, attempts, record, mends, score, alikeEarlier, arrangementNote)

    /** The same plan with the arrangement sentence [note] for its card (null for none). */
    fun withNote(note: String?) = ToSave(accepted, proof, attempts, look, mends, score, alikeEarlier, note)

    /** The same plan with its richness [scored]. */
    fun withScore(scored: PlanScore) = ToSave(accepted, proof, attempts, look, mends, scored, alikeEarlier, arrangementNote)
}
