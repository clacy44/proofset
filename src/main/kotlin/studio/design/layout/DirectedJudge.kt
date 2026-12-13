package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.direct.codec.decodeDirected
import io.github.clacy44.creative.pipeline.template.plan.direct.codec.encodeDirected
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.Expansion
import io.github.clacy44.creative.pipeline.template.plan.direct.law.fallBackToFamilyBanners
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.answerProblems
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.cellProblems
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.densityProblems
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.styleProblems
import io.github.clacy44.creative.pipeline.template.plan.mend.CorrectedPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.located
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofFault
import io.github.clacy44.creative.studio.design.look.Fault
import io.github.clacy44.creative.studio.design.look.faultsOf
import io.github.clacy44.creative.studio.design.look.spreadFaults
import io.github.clacy44.creative.studio.design.picture.DesignLook
import io.github.clacy44.creative.studio.job.JobContext
import io.github.clacy44.creative.studio.keys.SecretSource
import io.github.clacy44.creative.studio.keys.holdsKey
import io.github.clacy44.creative.studio.keys.redactSecrets
import io.github.clacy44.creative.studio.serverLog
import kotlinx.coroutines.CancellationException

/** What a direction is refused with when the laws could not expand it into a plan. */
private const val NOT_EXPANDED_SENTENCE = "The direction could not be expanded into a layout."

/**
 * What the studio does with the answer of a candidate that was asked for an art direction: the key check, the strict
 * reading, the rules of the direction, the stamp of its style and density, the expansion by the laws into a plan for
 * every size and the judging of that plan by the judge that plain plans pass through ([LayoutJudge.judgePlan]).
 */
internal class DirectedJudge(
    private val secretSource: SecretSource,
    private val judge: LayoutJudge,
    private val design: LayoutDesign
) {

    /** [problems] with every configured secret removed, at most [STAGE_REASONS] of them. */
    private fun cleaned(problems: List<String>): List<String> {
        val secrets = secretSource.secretValues()

        return problems.map { redactSecrets(it, secrets) }.take(STAGE_REASONS)
    }

    /**
     * What comes of the answer [text] of candidate [index], asked for as an art direction ([ask]). An answer that repeats a
     * key is refused at once and is never sent back. An answer that is no direction, or that breaks the rules of one, is
     * refused with no expansion, because the laws assume a direction those rules accept. A direction is stamped with the
     * candidate's style and density and no system (the model's own values for the three are discarded: the studio writes
     * them), expanded by the laws, corrected, and judged as a plan is, with no concept: the faults of its style, its density
     * and its cell are told with the faults of the plan, so that one answer tells every fault.
     */
    internal suspend fun judge(
        jobContext: JobContext,
        plan: DesignPlan,
        index: Int,
        id: String,
        text: String,
        ask: DirectedAsk,
        concept: PlanConcept?,
        look: DesignLook?,
        shownAsked: Boolean?
    ): Judged {
        val secrets = secretSource.secretValues()

        if (answerRepeatsKey(text, secrets))
            return notRead(listOf(KEY_SENTENCE), repeatsKey = true)

        val answer = when (val decoded = decodeDirected(text)) {
            is PlanResult.Ok -> decoded.value
            is PlanResult.Refused -> return notRead(decoded.problems)
        }

        // A key that the text hid in an escape is in the direction as it reads.
        if (holdsKey(encodeDirected(answer), secrets))
            return notRead(listOf(KEY_SENTENCE), repeatsKey = true)

        val broken = cleaned(answerProblems(answer, plan.typeSets))

        if (broken.isNotEmpty())
            return refused(stage = "rules", outcome = "refusedByRules", problems = broken, answer = answer)

        val stamped = answer.direction.copy(style = ask.style, density = ask.density, system = null)
        val own = faultsOf(cleaned(choiceProblems(stamped, ask)))
        val expansion = expanded(stamped, answer, ask, look)
            ?: return refused(
                stage = "rules",
                outcome = "refusedByRules",
                problems = listOf(NOT_EXPANDED_SENTENCE),
                answer = answer
            )
        val lawMends = expansion.notes.map { Mend(shape = it.shape, kind = MendKind.LAW_NOTE, sentence = it.sentence, claim = it.claim) }
        val corrected = corrected(expansion.plan)
        val judged = judgedWithFallback(jobContext, plan, index, id, corrected.plan, lawMends + corrected.mends, look)
        val joined = joined(judged, own)
        val varied = if (concept != null && shownAsked != null) varied(joined, plan, index, concept, ask, shownAsked) else joined

        return finished(varied, answer)
    }

    /**
     * What the judge says of [corrected], the expanded plan, with no concept (a direction is held to its cell, which the
     * rules of the cell check). When that is a refusal and a fault is filed under the wide or the strip (a fault of the proof at
     * a banner size or a finding of the picture rules there, "strip picture (...)"), the plan is given back to the family's banner
     * for that class (BannerFallback.kt) and judged once more with the corrections added: the second judgment stands, and the
     * fallback is never made twice.
     */
    private suspend fun judgedWithFallback(
        jobContext: JobContext,
        plan: DesignPlan,
        index: Int,
        id: String,
        corrected: LayoutPlan,
        mends: List<Mend>,
        look: DesignLook?
    ): Judged {
        suspend fun judged(of: LayoutPlan, made: List<Mend>) = judge.judgePlan(
            jobContext = jobContext,
            plan = plan,
            index = index,
            id = id,
            corrected = of,
            mends = made,
            concept = null,
            look = look,
            mendPicturesAllowed = true
        )

        val first = judged(corrected, mends)

        if (first.accepted != null)
            return first

        val given = fallBackToFamilyBanners(corrected, first.faults.map { ProofFault(it.shape, it.sentence) })

        return if (given.mends.isEmpty()) first else judged(given.plan, mends + given.mends)
    }

    /**
     * [judged], an answer of candidate [index] for [concept] that passed every other stage, after the likeness check
     * (the plain check of [LayoutJudge], with the sentence of a direction): it is refused, at the concept stage, when the
     * direction its plan carries differs from the one a candidate of the request that has passed carries in fewer than two
     * of the five visible axes, read with the light roles of [ask], or when it is nearer than the floor says to a plain
     * plan that has passed; when it is nearer to a design already made for the campaign and was not yet asked about it ([shownAsked]),
     * it is returned as passed and carries the sentence that asks it to differ ([Judged.shownFaults]), for the caller to
     * use when a call may follow. An answer that was refused at an earlier stage, or whose likeness could not be measured,
     * is returned as it is.
     */
    private suspend fun varied(
        judged: Judged,
        plan: DesignPlan,
        index: Int,
        concept: PlanConcept,
        ask: DirectedAsk,
        shownAsked: Boolean
    ): Judged {
        val accepted = judged.accepted ?: return judged
        val signature = design.variety.signatureFor(plan, accepted) ?: return judged
        val closeness = design.variety.closenessOf(plan, index, concept, signature, accepted.plan.direction, ask.lightRoles)

        if (closeness.siblings.isEmpty()) {
            val shown = listOf(Fault(shape = null, sentence = directedLikeness(sibling = false, cell = ask.cell)))

            return judged.copy(
                signature = signature,
                alikeEarlier = closeness.shown.isNotEmpty(),
                shownFaults = if (shownAsked || closeness.shown.isEmpty()) emptyList() else shown
            )
        }

        val faults = listOf(Fault(shape = null, sentence = directedLikeness(sibling = true, cell = ask.cell)))

        return judged.copy(
            stage = "concept",
            outcome = "refusedByConcept",
            problems = faults.map { it.sentence },
            canRepair = true,
            accepted = null,
            proof = null,
            faults = faults,
            drawable = accepted
        )
    }

    /** The sentences that say where [direction] leaves the style, the density or the cell of [ask]. */
    private fun choiceProblems(direction: ArtDirection, ask: DirectedAsk): List<String> = buildList {
        ask.style?.let { addAll(styleProblems(direction, it, ask.lightRoles)) }
        ask.density?.let { addAll(densityProblems(direction, it)) }
        addAll(cellProblems(direction, ask.cell, ask.lightRoles))
    }

    /**
     * The expansion of [stamped] by the laws, with the kind of the hero picture ([look]'s first picture, as the fit of the words reads
     * it); null when they stop, which is no reason to stop the job.
     */
    private fun expanded(stamped: ArtDirection, answer: DirectedAnswer, ask: DirectedAsk, look: DesignLook?): Expansion? = try {
        expandDirection(stamped, DirectionCampaign(answer.name, answer.idea, ask.family, look?.labeled?.firstOrNull()?.facts?.kind, ask.colors, look?.labeled?.firstOrNull()?.facts?.located == true))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Only the kind of failure is logged: the message of an unexpected exception may hold what a provider echoed.
        serverLog.error("The laws of a direction stopped with an unexpected ${e.javaClass.name}.")
        null
    }

    /** [plan] with the studio's corrections of the written rules; the plan as it is when a correction stops. */
    private fun corrected(plan: LayoutPlan): CorrectedPlan = try {
        design.corrections.plan(plan)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        CorrectedPlan(plan = plan, mends = emptyList())
    }

    /**
     * [judged], the judgment of the expanded plan, with the faults of the style, the density and the cell ([own]) told
     * with its own: an answer with such a fault is refused whatever the plan came to, at the concept stage unless the
     * written rules refused it first.
     */
    private fun joined(judged: Judged, own: List<Fault>): Judged {
        if (own.isEmpty())
            return judged

        val faults = own + judged.faults
        val byRules = judged.stage == "rules"

        return judged.copy(
            stage = if (byRules) "rules" else "concept",
            outcome = if (byRules) "refusedByRules" else "refusedByConcept",
            problems = spreadFaults(faults, MAX_REASONS, MAX_REASONS).map { it.sentence },
            canRepair = judged.canRepair || judged.accepted != null,
            accepted = null,
            proof = null,
            faults = faults,
            drawable = judged.accepted ?: judged.drawable,
            signature = null
        )
    }

    /** [judged] as the result of a direction: it keeps no shape, because a new direction is expanded whole. */
    private fun finished(judged: Judged, answer: DirectedAnswer): Judged =
        judged.copy(kept = emptySet(), directed = true, answered = answer)

    /** A refusal of a direction that was read, at [stage]. */
    private fun refused(stage: String, outcome: String, problems: List<String>, answer: DirectedAnswer): Judged = Judged(
        stage = stage,
        outcome = outcome,
        problems = problems,
        canRepair = true,
        faults = faultsOf(problems),
        directed = true,
        answered = answer
    )

    /** The refusal of an answer that is no direction, or that repeats a key (and is never sent back). */
    private fun notRead(reasons: List<String>, repeatsKey: Boolean = false): Judged {
        val problems = cleaned(reasons.ifEmpty { listOf("The answer is not an art direction.") })

        return Judged(
            stage = "answer",
            outcome = "refusedAsAnswer",
            problems = problems,
            canRepair = !repeatsKey,
            faults = if (repeatsKey) listOf(Fault(shape = null, sentence = KEY_SENTENCE)) else faultsOf(problems),
            directed = true
        )
    }
}
