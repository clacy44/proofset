package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.generate.LayoutCutOff
import io.github.clacy44.creative.pipeline.generate.LayoutDeclined
import io.github.clacy44.creative.pipeline.generate.LayoutNone
import io.github.clacy44.creative.pipeline.generate.LayoutReply
import io.github.clacy44.creative.pipeline.generate.LayoutText
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.concept.conceptProblems
import io.github.clacy44.creative.pipeline.template.plan.concept.systemProblems
import io.github.clacy44.creative.pipeline.template.plan.fill.campaignMeter
import io.github.clacy44.creative.pipeline.template.plan.mend.CorrectedPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.PlanProof
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureProblems
import io.github.clacy44.creative.pipeline.template.plan.rules.directionProblems
import io.github.clacy44.creative.pipeline.template.plan.variety.mendVariety
import io.github.clacy44.creative.pipeline.template.plan.variety.varietyProblems
import io.github.clacy44.creative.studio.design.library.LayoutLibrary
import io.github.clacy44.creative.studio.design.look.Fault
import io.github.clacy44.creative.studio.design.look.faultsOf
import io.github.clacy44.creative.studio.design.look.keepShapes
import io.github.clacy44.creative.studio.design.look.keptShapes
import io.github.clacy44.creative.studio.design.look.rulesFaults
import io.github.clacy44.creative.studio.design.look.spreadFaults
import io.github.clacy44.creative.studio.design.picture.DesignLook
import io.github.clacy44.creative.studio.job.JobContext
import io.github.clacy44.creative.studio.keys.SecretSource
import io.github.clacy44.creative.studio.keys.redactSecrets
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The most sentences the answer that is no plan (or repeats a key) tells. */
internal const val STAGE_REASONS = 10

/** What a plan is refused with when the plan the studio built, corrected or merged holds a configured secret. */
internal const val KEY_SENTENCE = "The text holds something that looks like a secret key, so it was not read."

/**
 * What the studio does with an answer of the model before it is a candidate: correcting it, gating it, proving it and
 * judging its pictures, down to a refusal or an accepted plan.
 */
class LayoutJudge(
    private val secretSource: SecretSource,
    private val layoutLibrary: LayoutLibrary,
    private val design: LayoutDesign
) {

    private val directedJudge = DirectedJudge(secretSource, this, design)

    /** [problems] with every configured secret removed, at most [limit] of them. */
    private fun cleaned(problems: List<String>, limit: Int = STAGE_REASONS): List<String> {
        val secrets = secretSource.secretValues()
        return problems.map { redactSecrets(it, secrets) }.take(limit)
    }

    /**
     * What comes of one answer. An answer that is no plan (not JSON, cut off, declined) or that repeats a key is
     * refused at once. A plan is corrected by the studio ([Corrections]) and then judged by every stage, whatever the
     * stages before it found: the written rules shape by shape, the concept and the direction, the picture rules and
     * the proof ([judgePlan]). The shapes that every stage judged and found nothing in are kept: [previous] holds the
     * ones the last answer had pass, and this answer's version of them is ignored, as are its family, its type set and
     * its headline accent, so that what passed is judged again unchanged. [shownAsked] is whether the one repair for the
     * likeness to a design made earlier was already asked; null is no likeness check, as for the mended answer of a look.
     * An answer to a candidate that was asked for an art direction ([directed]) is judged by [DirectedJudge] once it is
     * known to be a reply with a text, as the other replies are judged here.
     */
    internal suspend fun judge(
        jobContext: JobContext,
        plan: DesignPlan,
        index: Int,
        id: String,
        reply: LayoutReply,
        concept: PlanConcept? = null,
        look: DesignLook? = null,
        previous: Kept? = null,
        shownAsked: Boolean? = null,
        directed: DirectedAsk? = null
    ): Judged {
        val secrets = secretSource.secretValues()

        val text = when (reply) {
            is LayoutDeclined -> return Judged(
                stage = "declined",
                outcome = "declined",
                problems = cleaned(listOf(reply.sentence)),
                canRepair = false
            )
            is LayoutNone -> return Judged(
                stage = "declined",
                outcome = "declined",
                problems = listOf("${providerLabelOf(plan.writer.id)} returned no layout."),
                canRepair = false
            )
            is LayoutCutOff -> return Judged(
                stage = "answer",
                outcome = "cutOff",
                problems = listOf("The answer was cut off."),
                canRepair = true
            )
            is LayoutText -> reply.text
        }

        if (directed != null)
            return directedJudge.judge(jobContext, plan, index, id, text, directed, concept, look, shownAsked)

        val gated = gateLayout(text, id, secrets)
        val answer = (decodePlan(text) as? PlanResult.Ok)?.value

        if (answer == null || (gated is PlanResult.Refused && answerRepeatsKey(text, secrets))) {
            // An answer that repeats a key is not sent back to the provider in a repair.
            val refused = (gated as? PlanResult.Refused)?.problems.orEmpty()
            val problems = cleaned(refused.ifEmpty { listOf("The answer is not a plan.") })
            val read = answer != null

            return Judged(
                stage = if (read) "rules" else "answer",
                outcome = if (read) "refusedByRules" else "refusedAsAnswer",
                problems = problems,
                canRepair = !answerRepeatsKey(text, secrets),
                faults = faultsOf(problems)
            )
        }

        val own = concept?.let { it.copy(stance = design.corrections.stance(it)) }
        val merged = previous?.let { keepShapes(it.plan, answer, it.shapes) } ?: answer
        val (corrected, mends) = mended(merged, own)
        val judged = judgePlan(
            jobContext = jobContext,
            plan = plan,
            index = index,
            id = id,
            corrected = corrected,
            mends = mends,
            concept = own,
            look = look,
            mendPicturesAllowed = true
        )

        return if (own?.stance != null && shownAsked != null) varied(judged, plan, index, own, shownAsked) else judged
    }

    /**
     * [plan] with the studio's corrections of the written rules, and what they were; the plan as it is when a
     * correction stops, which is no reason to refuse it. A candidate that has a stance has its plan mended to it after
     * these ([mendVariety]).
     */
    private fun mended(plan: LayoutPlan, concept: PlanConcept?): CorrectedPlan {
        val corrected = try {
            design.corrections.plan(plan)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            CorrectedPlan(plan = plan, mends = emptyList())
        }

        if (concept == null)
            return corrected

        val varied = mendVariety(corrected.plan, concept)

        return CorrectedPlan(plan = varied.plan, mends = corrected.mends + varied.mends)
    }

    /**
     * [judged], an answer of candidate [index] for [concept] that passed every other stage, after the likeness check
     * on the plan that would be saved: it is refused, at the concept stage,
     * when it is nearer than 0.45 to a candidate of the request that has passed (the sentences are the faults); when it is
     * nearer than 0.30 to a design already made for the campaign and was not yet asked about it ([shownAsked]), it is
     * returned as passed and carries the sentences that ask it to differ ([Judged.shownFaults]), for the caller to use when
     * a call may follow, and says so ([Judged.alikeEarlier]), so that it is saved as it is where none may.
     * The first candidate to pass has no sibling to be like, so it is never refused for the likeness to one. An answer
     * that was refused at an earlier stage, or whose likeness could not be measured, is returned as it is.
     */
    private suspend fun varied(judged: Judged, plan: DesignPlan, index: Int, concept: PlanConcept, shownAsked: Boolean): Judged {
        val accepted = judged.accepted ?: return judged
        val signature = design.variety.signatureFor(plan, accepted) ?: return judged
        val closeness = design.variety.closenessOf(plan, index, concept, signature)
        val faults = faultsOf(closeness.siblings)

        if (faults.isEmpty())
            return judged.copy(
                signature = signature,
                alikeEarlier = closeness.shown.isNotEmpty(),
                shownFaults = if (shownAsked) emptyList() else faultsOf(closeness.shown)
            )

        return Judged(
            stage = "concept",
            outcome = "refusedByConcept",
            problems = spreadFaults(faults, MAX_REASONS, MAX_REASONS).map { it.sentence },
            canRepair = true,
            fitted = judged.fitted,
            mends = judged.mends,
            corrected = judged.corrected,
            faults = faults,
            kept = keptShapes(faults, compiled = true),
            drawable = accepted
        )
    }

    /**
     * What every stage says of [corrected], the plan as the studio corrected it. The stages all run on a plan that
     * compiles, whatever the ones before them found, so that one answer tells every fault at once, each under its
     * shape: the written rules ([rulesFaults]) and the compiler, the concept and the direction, the picture rules on
     * the plan as the studio fitted its windows, and the proof of every size. A plan with no fault is accepted. A plan
     * whose only faults are pictures the studio can correct ([Corrections.pictures]) is judged again from the written
     * rules on, once, with the corrected windows ([mendPicturesAllowed] is false for that second judging): the
     * corrected plan stands only when it adds no fault the plan as written did not have, and the corrections are told.
     */
    internal suspend fun judgePlan(
        jobContext: JobContext,
        plan: DesignPlan,
        index: Int,
        id: String,
        corrected: LayoutPlan,
        mends: List<Mend>,
        concept: PlanConcept?,
        look: DesignLook?,
        mendPicturesAllowed: Boolean
    ): Judged {
        if (answerRepeatsKey(encodePlan(corrected), secretSource.secretValues()))
            return Judged(
                stage = "rules",
                outcome = "refusedByRules",
                problems = listOf(KEY_SENTENCE),
                canRepair = false,
                faults = listOf(Fault(shape = null, sentence = KEY_SENTENCE))
            )

        val rules = rulesFaults(corrected)

        val compiled = try {
            compilePlan(corrected, id)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

        val accepted = (compiled as? PlanResult.Ok)?.let { AcceptedPlan(corrected, it.value) }
        val ruleFaults = buildList {
            addAll(rules)

            val refused = (compiled as? PlanResult.Refused)?.problems.orEmpty()
            faultsOf(refused).filterTo(this) { fault -> rules.none { it.sentence == fault.sentence } }

            val unmade = Fault(shape = null, sentence = "The plan could not be turned into a template.")
            addAll(listOfNotNull(unmade.takeIf { compiled == null }))
        }

        if (accepted != null && ruleFaults.isEmpty())
            sameAsKnown(plan, concept, accepted)?.let { return it.copy(mends = mends, corrected = corrected) }

        // The concept is the candidate's own family, the color its words sit on, its motif and its ground: an answer
        // that leaves it makes three candidates one design.
        val conceptFaults = concept?.let {
            faultsOf(
                conceptProblems(corrected, it) + directionProblems(corrected, it) + systemProblems(corrected, it) +
                    varietyProblems(corrected, it)
            )
        }.orEmpty()

        // The picture rules need the photograph, which a stored layout does not know, so only the designer runs them
        // (never the gate or the proof). Zoom and focus of a pack shot's window are arithmetic, so the studio sets them
        // first (fitPlan): the plan that is proved and stored is the fitted one.
        var proving = accepted
        var fitted = emptyList<String>()
        var pictureFaults = emptyList<Fault>()
        var picturesRan = true
        var filledMends = emptyList<Mend>()

        if (accepted != null && look != null) {
            val clean = ruleFaults.isEmpty() && conceptFaults.isEmpty()

            // The fill (PlanFill.kt) mends the size of what the plan has, once the written rules and the concept have
            // nothing to say; it stands only when it adds no fault.
            val filled = if (clean) {
                filledJudgment(design, plan, accepted, look, concept, conceptFaults, mendPicturesAllowed) { reason ->
                    fillRefusedEvent(jobContext, index, corrected.name, reason)
                }
            } else {
                null
            }

            val judged = filled?.judgment ?: if (clean) {
                judgePictures(design, plan, accepted, look)
            } else {
                judgedPictures(design, plan, accepted, look)
            }
            filledMends = filled?.mends.orEmpty() + judged?.mends.orEmpty()
            picturesRan = judged != null
            judged?.let {
                proving = it.accepted
                fitted = it.fitted
                pictureFaults = faultsOf(it.problems)
            }

            // Only the designer asks what a plan leaves empty (never checkPlan, so a stored plan still passes): the
            // engine has mended the size, the model is asked about composition.
            if (clean)
                proving?.let { pictureFaults = pictureFaults + faultsOf(design.corrections.airy(it.plan)) }

            // The same for what the plan's division of the frame costs the headline: the fill cannot widen a column
            // that the picture beside it bounds, so the model is told, by measurement.
            if (clean)
                proving?.let {
                    val proofOf = plan.context.proof
                    val meter = campaignMeter(
                        formats = design.formatsOf(plan),
                        copy = proofOf.copy,
                        tokens = proofOf.tokens,
                        fonts = proofOf.fonts
                    )

                    pictureFaults = pictureFaults + faultsOf(design.corrections.smallHeadline(it, meter))
                }
        }

        val allMends = (mends + filledMends).distinct()
        val proof = proving?.let {
            proveAnswer(
                jobContext = jobContext,
                plan = plan,
                index = index,
                accepted = it
            )
        }
        val secrets = secretSource.secretValues()
        val faults = buildList {
            addAll(ruleFaults)
            addAll(conceptFaults)
            addAll(pictureFaults)
            proof?.faults.orEmpty().mapTo(this) { Fault(it.shape, it.sentence) }
        }.map { Fault(it.shape, redactSecrets(it.sentence, secrets)) }

        val mendable = mendPicturesAllowed && pictureFaults.isNotEmpty() && ruleFaults.isEmpty()

        if (mendable && proving != null && look != null)
            mendedPictures(design, plan, proving, look)?.let { mendedPlan ->
                val again = judgePlan(
                    jobContext = jobContext,
                    plan = plan,
                    index = index,
                    id = id,
                    corrected = mendedPlan.accepted.plan,
                    mends = allMends + mendedPlan.mends,
                    concept = concept,
                    look = look,
                    mendPicturesAllowed = false
                )
                val known = faults.map { it.sentence }.toSet()

                if (again.faults.all { it.sentence in known })
                    return again
            }

        if (faults.isEmpty() && proving != null && picturesRan)
            return Judged(
                stage = "proof",
                outcome = "accepted",
                problems = emptyList(),
                canRepair = false,
                accepted = proving,
                proof = proof,
                fitted = fitted,
                mends = allMends,
                corrected = corrected
            )

        val (stage, outcome) = when {
            ruleFaults.isNotEmpty() -> "rules" to "refusedByRules"
            conceptFaults.isNotEmpty() -> "concept" to "refusedByConcept"
            pictureFaults.isNotEmpty() -> "picture" to "refusedByPicture"
            else -> "proof" to "refusedByProof"
        }

        return Judged(
            stage = stage,
            outcome = outcome,
            problems = spreadFaults(faults, MAX_REASONS, MAX_REASONS).map { it.sentence },
            canRepair = true,
            fitted = fitted,
            pictureProblems = pictureFaults.map { redactSecrets(it.sentence, secrets) },
            mends = allMends,
            corrected = corrected,
            faults = faults,
            kept = keptShapes(faults, compiled = proving != null && picturesRan),
            drawable = proving
        )
    }

    /** One event of the type "layoutFillRefused" for the design [name] of layout [index]: the guard turned its fill away for [reason] and the layout stays as first written. */
    private fun fillRefusedEvent(jobContext: JobContext, index: Int, name: String, reason: String) {
        val sentence = redactSecrets(fillRefusedSentence(name, reason), secretSource.secretValues())

        jobContext.emit(
            type = "layoutFillRefused",
            message = sentence,
            stage = "ask",
            data = buildJsonObject { put("index", index) }
        )
    }

    /** The proof of [accepted] on every size of the job, told with a stageStarted event of the stage "prove". */
    private suspend fun proveAnswer(
        jobContext: JobContext,
        plan: DesignPlan,
        index: Int,
        accepted: AcceptedPlan
    ): PlanProof {
        val sizes = design.formatsOf(plan).size
        jobContext.emit(
            type = "stageStarted",
            message = "Checking layout $index on $sizes sizes.",
            stage = "prove",
            data = buildJsonObject {
                put("index", index)
                put("sizes", sizes)
            }
        )

        return layoutLibrary.prove(accepted, plan.context)
    }
}
