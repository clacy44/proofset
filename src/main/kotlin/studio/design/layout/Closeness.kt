package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.concept.MIN_DIFFERING_AXES
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.concept.differingAxes
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.LIGHT_ROLES
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.writtenCellOf
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.variety.MIN_SHOWN_DISTANCE
import io.github.clacy44.creative.pipeline.template.plan.variety.MIN_SIBLING_DISTANCE
import io.github.clacy44.creative.pipeline.template.plan.variety.PlanSignature
import io.github.clacy44.creative.pipeline.template.plan.variety.closenessProblems
import io.github.clacy44.creative.pipeline.template.plan.variety.distanceOf
import io.github.clacy44.creative.studio.design.look.keptShapes
import io.github.clacy44.creative.studio.design.look.spreadFaults

/**
 * How an answer looks like the designs it is compared with: the [siblings]
 * sentences for the candidates of its request that have passed and are too near, and the [shown] sentences for the
 * nearest design already made for the campaign when it is too near. Both empty is an answer that is its own.
 */
internal class Closeness(
    val siblings: List<String>,
    val shown: List<String>
)

/**
 * This answer, which passed every check and looks like a design already made for the campaign, as the refusal that asks
 * once for it to differ: the faults are [Judged.shownFaults], at the concept stage, and what passed is
 * drawn for the repair request.
 */
internal fun Judged.refusedAsAlike(): Judged = Judged(
    stage = "concept",
    outcome = "refusedByConcept",
    problems = spreadFaults(shownFaults, MAX_REASONS, MAX_REASONS).map { it.sentence },
    canRepair = true,
    fitted = fitted,
    mends = mends,
    corrected = corrected,
    faults = shownFaults,
    kept = keptShapes(shownFaults, compiled = true),
    drawable = accepted,
    askedAboutShown = true,
    directed = directed,
    answered = answered
)

/**
 * The least distance between candidate [concept] and a sibling that passed: [MIN_SIBLING_DISTANCE], and
 * [MIN_SHOWN_DISTANCE] between two candidates that both carry a studio system, because a system plan is the art
 * direction and a sentence that asks it to move its picture would contradict the system's own prompt.
 */
internal fun siblingFloor(concept: PlanConcept, passed: PassedSignature): Double =
    if (concept.system != null && passed.system) MIN_SHOWN_DISTANCE else MIN_SIBLING_DISTANCE

/**
 * True when the answer whose signature is [mine] and whose plan carries the art direction [written] is its own beside
 * [one], a candidate that has passed. Two directions are told apart by the five visible axes of their cells read
 * with [lightRoles] and must differ in at least [MIN_DIFFERING_AXES] of them, as their cells and the sentence of a
 * direction ask: the signature sees neither the seam nor the paint riders, so two directed splits on one ground are under
 * the floor whatever else they change. Any other pair must be its floor apart ([siblingFloor]).
 */
private fun ownBeside(
    mine: PlanSignature,
    written: ArtDirection?,
    one: PassedSignature,
    concept: PlanConcept,
    lightRoles: Set<Role>
): Boolean {
    val theirs = one.direction

    if (written == null || theirs == null)
        return distanceOf(mine, one.signature) >= siblingFloor(concept, one)

    return axesApart(written, theirs, lightRoles)
}

/**
 * True when the directions [mine] and [theirs] differ in at least [MIN_DIFFERING_AXES] of the five visible axes of their
 * cells, read with [lightRoles].
 */
private fun axesApart(mine: ArtDirection, theirs: ArtDirection, lightRoles: Set<Role>): Boolean =
    differingAxes(writtenCellOf(mine, lightRoles), writtenCellOf(theirs, lightRoles)) >= MIN_DIFFERING_AXES

/**
 * True when the answer whose signature is [mine] and whose plan carries the art direction [written] repeats [earlier], a
 * design made earlier for the campaign: when both carry a direction, the two differ in fewer than [MIN_DIFFERING_AXES] of
 * the five visible axes read with [lightRoles], for the reason [ownBeside] gives; any other pair is nearer than
 * [MIN_SHOWN_DISTANCE].
 */
private fun repeats(mine: PlanSignature, written: ArtDirection?, earlier: ShownDesign, lightRoles: Set<Role>): Boolean {
    val theirs = earlier.direction

    if (written == null || theirs == null)
        return distanceOf(mine, earlier.signature) < MIN_SHOWN_DISTANCE

    return !axesApart(written, theirs, lightRoles)
}

/**
 * How [mine], the signature of the answer of candidate [index] for [concept], looks like the others: the sentences for
 * every candidate in [passed] other than itself that it is not its own beside ([ownBeside], which reads the direction
 * its plan carries, [written], and [lightRoles] when it has one), and for the nearest of the designs [shown] that were
 * made earlier for the campaign among those it repeats ([repeats], which reads the same). The first candidate to pass
 * has nobody in [passed], so it has no sibling to be like.
 */
internal fun closenessOf(
    passed: Map<Int, PassedSignature>,
    shown: List<ShownDesign>,
    index: Int,
    concept: PlanConcept,
    mine: PlanSignature,
    written: ArtDirection? = null,
    lightRoles: Set<Role> = LIGHT_ROLES
): Closeness {
    val siblings = passed.entries
        .filter { it.key != index }
        .sortedBy { it.key }
        .flatMap { (other, one) ->
            if (ownBeside(mine, written, one, concept, lightRoles))
                emptyList()
            else
                closenessProblems(mine, one.signature, "layout $other, which has already passed", siblingFloor(concept, one), concept)
        }
    val nearest = shown.filter { repeats(mine, written, it, lightRoles) }.minByOrNull { distanceOf(mine, it.signature) }
    val earlier = nearest?.let {
        closenessProblems(mine, it.signature, "a design already made for this campaign", MIN_SHOWN_DISTANCE, concept)
    }

    return Closeness(siblings, earlier.orEmpty())
}
