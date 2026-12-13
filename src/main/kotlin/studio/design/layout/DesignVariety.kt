package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.LIGHT_ROLES
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.variety.MIN_SHOWN_DISTANCE
import io.github.clacy44.creative.pipeline.template.plan.variety.PlanSignature
import io.github.clacy44.creative.pipeline.template.plan.variety.distanceOf
import io.github.clacy44.creative.pipeline.template.plan.variety.signatureOf
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.serverLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What a design looks like to the likeness check: the signature of a plan as it would be
 * saved in the sizes of its job, the designs of the request that passed before it, and the designs already made for the
 * campaign. A failure of the measure is logged by its kind and compares nothing: a design that passed is never lost to
 * it.
 */
internal class DesignVariety(
    private val design: LayoutDesign,
    private val saved: SavedDesigns
) {

    /** The signature of [accepted] in the job [plan]; null when it could not be made. A cancelled job passes on as it is. */
    suspend fun signatureFor(plan: DesignPlan, accepted: AcceptedPlan): PlanSignature? = try {
        val proofOf = plan.context.proof

        signatureOf(accepted, design.formatsOf(plan), plan.context.marketContent, proofOf.tokens, proofOf.fonts)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Only the kind of failure is logged: the message of an unexpected exception may hold what a provider echoed.
        serverLog.error("The look of a layout could not be compared: an unexpected ${e.javaClass.name}.")
        null
    }

    /**
     * How [mine], the signature of the answer of candidate [index] for [concept], looks like the others: the
     * sentences for every candidate of the request that has passed and that it is too near to (its floor apart,
     * [siblingFloor], or, for two plans that carry art directions, [written] and the sibling's, two axes of their cells
     * apart, read with [lightRoles]), and for the nearest design made earlier for the campaign that it repeats (nearer
     * than [MIN_SHOWN_DISTANCE], or, for two plans that carry art directions, fewer than two axes of their cells apart).
     */
    suspend fun closenessOf(
        plan: DesignPlan,
        index: Int,
        concept: PlanConcept,
        mine: PlanSignature,
        written: ArtDirection? = null,
        lightRoles: Set<Role> = LIGHT_ROLES
    ): Closeness = closenessOf(plan.passedSignatures, shownSignatures(plan), index, concept, mine, written, lightRoles)

    /**
     * True when [mine], the signature of a mended answer of candidate [index], is nearer than its floor to any other
     * candidate of the request that has passed (the candidate itself is not compared with itself), or, unless the design
     * it was mended from was already [alreadyAlike] to one, nearer than [MIN_SHOWN_DISTANCE] to a design already made for
     * the campaign: a mend may not newly make a design alike.
     */
    suspend fun closeToEarlier(plan: DesignPlan, index: Int, concept: PlanConcept, mine: PlanSignature, alreadyAlike: Boolean): Boolean {
        val sibling = plan.passedSignatures.entries.any { (other, passed) ->
            other != index && distanceOf(mine, passed.signature) < siblingFloor(concept, passed)
        }

        return sibling || (!alreadyAlike && shownSignatures(plan).any { distanceOf(mine, it.signature) < MIN_SHOWN_DISTANCE })
    }

    /**
     * What the designs already made for this campaign look like, signed once for the job: the up to twelve most recent
     * designs by the model of the campaign that [SavedDesigns] reads (newest first, except the layout a revision starts
     * from), each with its signature and the art direction its saved plan carries. Empty when the store cannot be read, or
     * when the signatures cannot be made (logged by its kind).
     */
    suspend fun shownSignatures(plan: DesignPlan): List<ShownDesign> = plan.shownPlans.get {
        val earlier = saved.of(plan)

        try {
            withContext(Dispatchers.Default) { signed(plan, earlier) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            serverLog.error("The designs already made for a campaign could not be compared: an unexpected ${e.javaClass.name}.")
            emptyList()
        }
    }

    private suspend fun signed(plan: DesignPlan, earlier: List<LayoutLookup.Found>): List<ShownDesign> {
        val proofOf = plan.context.proof
        val formats = design.formatsOf(plan)

        return earlier.map { found ->
            val signature = signatureOf(found.accepted, formats, plan.context.marketContent, proofOf.tokens, proofOf.fonts)

            ShownDesign(signature, found.accepted.plan.direction)
        }
    }
}
