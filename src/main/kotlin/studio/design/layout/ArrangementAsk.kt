package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.directionLikenessText
import io.github.clacy44.creative.pipeline.template.plan.proof.PlanProof
import io.github.clacy44.creative.studio.design.arrangementNoteOf
import io.github.clacy44.creative.studio.design.look.Fault
import io.github.clacy44.creative.studio.design.look.keptShapes

/** [accepted], whose [proof] kept the prints, as a design of the production at place [index]; null when the proof kept none. */
internal fun printedOf(index: Int, accepted: AcceptedPlan, proof: PlanProof): PrintedDesign? =
    proof.prints.takeIf { it.isNotEmpty() }?.let { PrintedDesign(index, accepted.plan.name, it) }

/** The one true sentence for the card of [mine], which has the same arrangement as the design [this] names at some sizes. */
internal fun Alike.noteFor(mine: PrintedDesign): String = arrangementNoteOf(mine.name, other.name, shared.size, compared)

/**
 * This answer, which passed every check and has the same arrangement as design [alike] of its production, as the refusal that asks once for it to differ: the one fault is
 * the likeness text ([directionLikenessText]), for the plan as a whole, and what passed is drawn for the repair request.
 */
internal fun Judged.refusedAsArrangement(alike: Alike): Judged {
    val faults = listOf(Fault(shape = null, sentence = directionLikenessText(alike.other.index, alike.shared, alike.compared)))

    return Judged(
        stage = "concept",
        outcome = "refusedByConcept",
        problems = faults.map { it.sentence },
        canRepair = true,
        fitted = fitted,
        mends = mends,
        corrected = corrected,
        faults = faults,
        kept = keptShapes(faults, compiled = true),
        drawable = accepted,
        directed = directed,
        answered = answered
    )
}

/** This ask without the cell's photograph position, which the likeness text asks to move: the other four axes of the cell stay. */
internal fun DirectedAsk.withoutPosition() = DirectedAsk(
    style = style,
    density = density,
    cell = cell.copy(position = null),
    family = family,
    lightRoles = lightRoles,
    brief = brief,
    pick = pick,
    colors = colors
)
