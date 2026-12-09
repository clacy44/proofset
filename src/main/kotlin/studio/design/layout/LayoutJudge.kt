package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.generate.LayoutCutOff
import io.github.clacy44.creative.pipeline.generate.LayoutDeclined
import io.github.clacy44.creative.pipeline.generate.LayoutNone
import io.github.clacy44.creative.pipeline.generate.LayoutReply
import io.github.clacy44.creative.pipeline.generate.LayoutText
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.concept.conceptProblems
import io.github.clacy44.creative.pipeline.template.plan.concept.systemProblems
import io.github.clacy44.creative.pipeline.template.plan.concept.workedPlanFor
import io.github.clacy44.creative.pipeline.template.plan.fill.campaignMeter
import io.github.clacy44.creative.pipeline.template.plan.fit.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.CorrectedPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendedPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.PlanProof
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureFindings
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureProblems
import io.github.clacy44.creative.pipeline.template.plan.rules.directionProblems
import io.github.clacy44.creative.pipeline.template.plan.rules.word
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
private const val STAGE_REASONS = 10

/** What a plan is refused with when the plan the studio built, corrected or merged holds a configured secret. */
private const val KEY_SENTENCE = "The text holds something that looks like a secret key, so it was not read."

/** The sentence of a reply that holds the plan it was asked to change. */
private const val SAME_LAYOUT_SENTENCE = "The model returned the same layout."

/** The sentence of a reply that holds the studio's own design that it was shown as the worked example. */
private const val SAME_AS_EXAMPLE_SENTENCE = "The model returned the studio's own design."

/**
 * What the studio does with an answer of the model before it is a candidate: correcting it, gating it, proving it and
 * judging its pictures, down to a refusal or an accepted plan.
 */
class LayoutJudge(
    private val secretSource: SecretSource,
    private val layoutLibrary: LayoutLibrary,
    private val design: LayoutDesign
) {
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
     * its headline accent, so that what passed is judged again unchanged.
     */
    internal suspend fun judge(
        jobContext: JobContext,
        plan: DesignPlan,
        index: Int,
        id: String,
        reply: LayoutReply,
        concept: PlanConcept? = null,
        look: DesignLook? = null,
        previous: Kept? = null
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
                problems = listOf("Gemini returned no layout."),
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

        val merged = previous?.let { keepShapes(it.plan, answer, it.shapes) } ?: answer
        val (corrected, mends) = mended(merged)

        return judgePlan(
            jobContext = jobContext,
            plan = plan,
            index = index,
            id = id,
            corrected = corrected,
            mends = mends,
            concept = concept,
            look = look,
            mendPicturesAllowed = true
        )
    }

    /**
     * [plan] with the studio's corrections of the written rules, and what they were; the plan as it is when a
     * correction stops, which is no reason to refuse it.
     */
    private fun mended(plan: LayoutPlan): CorrectedPlan = try {
        design.corrections.plan(plan)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        CorrectedPlan(plan = plan, mends = emptyList())
    }

    /**
     * The refusal of [accepted] when it is no new composition: it is the source of a revision, or the studio's worked
     * example of the family. Null when it is neither. The plan with its windows corrected ([mendedPictures]) is asked
     * the same, so that a window made larger cannot turn a plan into a copy that is saved.
     */
    private fun sameAsKnown(plan: DesignPlan, concept: PlanConcept?, accepted: AcceptedPlan): Judged? {
        // A revision that changes nothing is no answer to the direction; the reason can be mended, so it is asked again
        // once with it.
        if (plan.sourceDigest != null && planDigest(accepted.plan) == plan.sourceDigest) {
            return sameLayout(SAME_LAYOUT_SENTENCE)
        }

        // The worked example is the studio's design of the family, the one the request showed: an answer that is it is
        // not a new composition.
        if (concept != null && workedPlanFor(concept)?.let { planDigest(it) } == planDigest(accepted.plan)) {
            return sameLayout(SAME_AS_EXAMPLE_SENTENCE)
        }

        return null
    }

    private fun sameLayout(sentence: String) = Judged(
        stage = "rules",
        outcome = "refusedAsSame",
        problems = listOf(sentence),
        canRepair = true,
        faults = listOf(Fault(shape = null, sentence = sentence))
    )

    /**
     * What every stage says of [corrected], the plan as the studio corrected it. The stages all run on a plan that
     * compiles, whatever the ones before them found, so that one answer tells every fault at once, each under its
     * shape: the written rules ([rulesFaults]) and the compiler, the concept and the direction, the picture rules on
     * the plan as the studio fitted its windows, and the proof of every size. A plan with no fault is accepted. A plan
     * whose only faults are pictures the studio can correct ([Corrections.pictures]) is judged again from the written
     * rules on, once, with the corrected windows ([mendPicturesAllowed] is false for that second judging): the
     * corrected plan stands only when it adds no fault the plan as written did not have, and the corrections are told.
     */
    private suspend fun judgePlan(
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
        if (answerRepeatsKey(encodePlan(corrected), secretSource.secretValues())) {
            return Judged(
                stage = "rules",
                outcome = "refusedByRules",
                problems = listOf(KEY_SENTENCE),
                canRepair = false,
                faults = listOf(Fault(shape = null, sentence = KEY_SENTENCE))
            )
        }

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
        if (accepted != null && ruleFaults.isEmpty()) {
            sameAsKnown(plan, concept, accepted)?.let { return it.copy(mends = mends, corrected = corrected) }
        }

        // The concept is the candidate's own family, the color its words sit on, its motif and its ground: an answer
        // that leaves it makes three candidates one design.
        val conceptFaults = concept?.let {
            faultsOf(
                conceptProblems(corrected, it) + directionProblems(corrected, it) + systemProblems(corrected, it)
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
            val filled = if (clean) filledJudgment(plan, accepted, look, concept, conceptFaults) else null
            val judged = filled?.judgment ?: if (clean) {
                judgePictures(plan, accepted, look)
            } else {
                judgedPictures(plan, accepted, look)
            }
            filledMends = filled?.mends.orEmpty()
            picturesRan = judged != null
            judged?.let {
                proving = it.accepted
                fitted = it.fitted
                pictureFaults = faultsOf(it.problems)
            }

            // Only the designer asks what a plan leaves empty (never checkPlan, so a stored plan still passes): the
            // engine has mended the size, the model is asked about composition.
            if (clean) proving?.let { pictureFaults = pictureFaults + faultsOf(design.corrections.airy(it.plan)) }

            // The same for what the plan's division of the frame costs the headline: the fill cannot widen a column
            // that the picture beside it bounds, so the model is told, by measurement.
            if (clean) {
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
        }

        val allMends = mends + filledMends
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
        if (mendable && proving != null && look != null) {
            mendedPictures(plan, proving, look)?.let { mendedPlan ->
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
                if (again.faults.all { it.sentence in known }) return again
            }
        }

        if (faults.isEmpty() && proving != null && picturesRan) {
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
        }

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
            kept = keptShapes(faults, compiled = proving != null && picturesRan)
        )
    }

    /** The picture judgment of a plan after the fill, and the shapes the fill changed, told as [mends]. */
    private data class FilledJudgment(
        val judgment: PictureJudgment,
        val mends: List<Mend>
    )

    /**
     * [accepted] filled (PlanFill.kt) and judged by the picture rules again, with the shapes the fill changed told as
     * mends; null when the fill changes nothing, when the concept, the direction or the system finds a fault in the
     * filled plan that it did not find in [accepted], when the picture rules find a kind of fault in a shape that they
     * did not find in [accepted], or when the work stops. The plan then stays as the model wrote it.
     */
    private fun filledJudgment(
        plan: DesignPlan,
        accepted: AcceptedPlan,
        look: DesignLook,
        concept: PlanConcept?,
        conceptFaults: List<Fault>
    ): FilledJudgment? = try {
        val proofOf = plan.context.proof
        val filled = design.corrections.fill(
            accepted,
            campaignMeter(
                formats = design.formatsOf(plan),
                copy = proofOf.copy,
                tokens = proofOf.tokens,
                fonts = proofOf.fonts,
                pictures = look.labeled
            )
        )
        val kept = conceptFaults.map { it.sentence }.toSet()
        val filledPlan = filled.accepted.plan
        val conceptAgain = buildList {
            addAll(
                concept?.let {
                    val problems = conceptProblems(filledPlan, it) + directionProblems(filledPlan, it)

                    faultsOf(problems + systemProblems(filledPlan, it))
                }.orEmpty()
            )
        }
        if (filled.mends.isEmpty() || conceptAgain.any { it.sentence !in kept }) {
            null
        } else {
            val judged = judgePictures(plan, filled.accepted, look)
            val formats = design.formatsOf(plan)
            val content = plan.context.marketContent
            val before = judgePictures(plan, accepted, look)
            val faultsBefore = pictureFindings(
                template = before.accepted.template,
                formats = formats,
                content = content,
                tokens = proofOf.tokens,
                fonts = proofOf.fonts,
                pictures = look.labeled
            ).map { it.shape to it.kind }.toSet()
            val faultsAfter = pictureFindings(
                template = judged.accepted.template,
                formats = formats,
                content = content,
                tokens = proofOf.tokens,
                fonts = proofOf.fonts,
                pictures = look.labeled
            ).map { it.shape to it.kind }.toSet()

            // A size that has to leave out a line, or squeeze one, that it kept before the fill is a worse plan,
            // whatever the picture rules say.
            val leftOut = leftOutOf(accepted.template, formats, plan)
            val noWorse = faultsBefore.containsAll(faultsAfter) &&
                leftOut.containsAll(leftOutOf(judged.accepted.template, formats, plan))

            if (noWorse) FilledJudgment(judged, filled.mends) else null
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /**
     * The lines [template] leaves out or squeezes in each of [formats] with the campaign's own copy, each as the size
     * and the slot; a size that does not build is told as well.
     */
    private fun leftOutOf(template: Template, formats: List<Format>, plan: DesignPlan): Set<String> {
        val proofOf = plan.context.proof

        return formats.flatMap { format ->
            val built = buildDocument(
                template = template,
                format = format,
                content = plan.context.marketContent,
                tokens = proofOf.tokens,
                fonts = proofOf.fonts
            )

            when (built) {
                is BuildResult.Built -> built.document.origin?.let { origin ->
                    val dropped = origin.dropped.map { "${format.id} left out ${it.slot}" }

                    dropped + origin.squeezed.map { "${format.id} squeezed ${it.slot}" }
                }.orEmpty()
                else -> listOf("${format.id} does not build")
            }
        }.toSet()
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

    /**
     * [Corrections.pictures] for [accepted], with the sizes and copy of the job: null when nothing is corrected or the
     * work stops.
     */
    private fun mendedPictures(plan: DesignPlan, accepted: AcceptedPlan, look: DesignLook): MendedPlan? = try {
        val proofOf = plan.context.proof
        design.corrections.pictures(
            accepted,
            design.formatsOf(plan),
            plan.context.marketContent,
            proofOf.tokens,
            proofOf.fonts,
            look.labeled
        )
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /**
     * What the picture stage comes to for [accepted]: zoom and focus of a pack shot's window are arithmetic, so the
     * studio sets them first (fitPlan), and the picture rules judge the plan as fitted. The picture rules need the
     * photograph, which a stored layout does not know, so only the designer runs them (never the gate or the proof).
     */
    private fun judgePictures(plan: DesignPlan, accepted: AcceptedPlan, look: DesignLook): PictureJudgment {
        val formats = design.formatsOf(plan)
        val proofOf = plan.context.proof
        val fit = fitPlan(
            accepted = accepted,
            formats = formats,
            content = plan.context.marketContent,
            tokens = proofOf.tokens,
            fonts = proofOf.fonts,
            pictures = look.labeled
        )
        val problems = pictureProblems(
            template = fit.accepted.template,
            formats = formats,
            content = plan.context.marketContent,
            tokens = proofOf.tokens,
            fonts = proofOf.fonts,
            pictures = look.labeled
        )

        return PictureJudgment(fit.accepted, fit.shapes.map { it.word }, problems)
    }

    /**
     * [judgePictures] for a plan that is refused at an earlier stage, which it must not turn into a failure: null when
     * the extra judging stops.
     */
    private fun judgedPictures(plan: DesignPlan, accepted: AcceptedPlan, look: DesignLook): PictureJudgment? = try {
        judgePictures(plan, accepted, look)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
