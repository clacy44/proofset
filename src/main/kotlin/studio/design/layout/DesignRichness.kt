package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.concept.planTypeWord
import io.github.clacy44.creative.pipeline.template.plan.richness.PlanRichness
import io.github.clacy44.creative.pipeline.template.plan.richness.richnessOf
import io.github.clacy44.creative.pipeline.template.plan.richness.standardRichnessOf
import io.github.clacy44.creative.studio.serverLog
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException

/**
 * What a plan scores when its richness could not be measured, or was not to be (a job that is cancelled keeps what had
 * passed without scoring it): a score that is not [PlanScore.measured]. Its numbers are zero and mean nothing: the
 * guard on a mended layout does not read them, the order of the designs puts the design after the measured ones that
 * leave out as many words, and no sentence tells them.
 */
internal val NOT_SCORED = PlanScore(
    richness = PlanRichness(
        richness = 0.0,
        standard = 0.0,
        gain = 0.0,
        classes = emptyMap(),
        terms = emptyMap()
    ),
    millis = 0,
    measured = false
)

/**
 * Scores how rich a plan that passed the checks is, with the sizes, words, tokens and fonts of the job it is made in
 * ([richnessOf] on every size of [design]), against the standard design of its plan type, which the job scores once
 * for each type ([DesignPlan.standards]).
 */
internal class DesignRichness(
    private val design: LayoutDesign
) {

    /**
     * The richness of [accepted] in the job [plan], and the milliseconds the scoring took (the scoring of the standard
     * design included when this call was the first of its plan type). A failure of the measure is logged by its kind
     * and scores [NOT_SCORED]: a design that passed is never lost to it. A cancelled job passes on as it is.
     */
    suspend fun of(plan: DesignPlan, accepted: AcceptedPlan): PlanScore = try {
        val started = TimeSource.Monotonic.markNow()
        val formats = design.formatsOf(plan)
        val content = plan.context.marketContent
        val proofOf = plan.context.proof
        val planType = planTypeWord(accepted.plan.type)
        val standard = plan.standards.of(planType) {
            standardRichnessOf(planType, formats, content, proofOf.tokens, proofOf.fonts)
        }
        val richness = richnessOf(accepted, formats, content, proofOf.tokens, proofOf.fonts, standard)

        PlanScore(richness, started.elapsedNow().inWholeMilliseconds, measured = true)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Only the kind of failure is logged: the message of an unexpected exception may hold what a provider echoed.
        serverLog.error("The richness of a layout could not be measured: an unexpected ${e.javaClass.name}.")
        NOT_SCORED
    }
}
