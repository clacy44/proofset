package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.PlanProof
import io.github.clacy44.creative.pipeline.template.plan.variety.PlanSignature
import io.github.clacy44.creative.studio.design.look.Fault

/**
 * What came of one answer. [accepted] and [proof] are set only when it passed everything; [fitted] names the shapes
 * whose zoom or focus the studio set before it judged the picture. Every stage is judged on every answer that is a
 * plan, so [faults] holds all of them, each under its shape, and [problems] is the same list as the sentences an event
 * and the answer file carry (no more than [MAX_REASONS]). [corrected] is the plan as the studio corrected it and kept
 * its passed shapes (null for an answer that is no plan), [mends] says what was corrected, and [kept] are the shapes
 * that every stage judged and found nothing in. [drawable] is the plan as the studio fitted it whenever it compiled, so
 * that a refused answer can be drawn for the repair request; it is null for an answer that is no plan. [signature] is
 * what an accepted answer of a candidate with a concept looks like (the likeness check read it); [alikeEarlier] is true
 * when it is accepted although it looks like a design already made for the campaign, because it was asked once to be
 * less like it; [askedAboutShown] is true when the refusal asks that, and [shownFaults] are the sentences that would ask
 * it of an answer that passed and looks like such a design, for the caller to use when a call may follow it. [directed] is
 * true when the answer was asked for as an art direction, and [answered] is the direction as the model wrote it (null
 * when the answer was no direction); [corrected] is then the plan the studio expanded from it.
 */
internal data class Judged(
    val stage: String,
    val outcome: String,
    val problems: List<String>,
    val canRepair: Boolean,
    val accepted: AcceptedPlan? = null,
    val proof: PlanProof? = null,
    val fitted: List<String> = emptyList(),
    val pictureProblems: List<String> = emptyList(),
    val mends: List<Mend> = emptyList(),
    val corrected: LayoutPlan? = null,
    val faults: List<Fault> = emptyList(),
    val kept: Set<AspectClass> = emptySet(),
    val drawable: AcceptedPlan? = null,
    val signature: PlanSignature? = null,
    val alikeEarlier: Boolean = false,
    val askedAboutShown: Boolean = false,
    val shownFaults: List<Fault> = emptyList(),
    val directed: Boolean = false,
    val answered: DirectedAnswer? = null
)
