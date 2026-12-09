package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.generate.DesignLooker
import io.github.clacy44.creative.pipeline.generate.LayoutReply
import io.github.clacy44.creative.pipeline.generate.LookClean
import io.github.clacy44.creative.pipeline.generate.LookFailed
import io.github.clacy44.creative.pipeline.generate.LookFound
import io.github.clacy44.creative.pipeline.generate.LookRateLimited
import io.github.clacy44.creative.pipeline.generate.LookResult
import io.github.clacy44.creative.pipeline.generate.LookUnusable
import io.github.clacy44.creative.pipeline.generate.SchemaDroppedFailure
import io.github.clacy44.creative.pipeline.generate.gemini.LOOK_PROMPT_VERSION
import io.github.clacy44.creative.pipeline.generate.gemini.lookPrompt
import io.github.clacy44.creative.pipeline.template.plan.codec.MAX_PLAN_TEXT
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodeShape
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.fit.smallestWindowSentences
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.windowRangeSentences
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.studio.design.look.LOOK_CLEAN
import io.github.clacy44.creative.studio.design.look.LOOK_KEPT
import io.github.clacy44.creative.studio.design.look.LOOK_MENDED
import io.github.clacy44.creative.studio.design.look.LOOK_NOT_LOOKED
import io.github.clacy44.creative.studio.design.look.LOOK_RECORDED
import io.github.clacy44.creative.studio.design.look.LOOK_STOPPED
import io.github.clacy44.creative.studio.design.look.LookRender
import io.github.clacy44.creative.studio.design.look.LookSeen
import io.github.clacy44.creative.studio.design.look.RepairBrief
import io.github.clacy44.creative.studio.design.look.SentWords
import io.github.clacy44.creative.studio.design.look.answerRepairText
import io.github.clacy44.creative.studio.design.look.lookFormats
import io.github.clacy44.creative.studio.design.look.lookRepairSentence
import io.github.clacy44.creative.studio.design.look.lookRepairText
import io.github.clacy44.creative.studio.design.look.lookedMessage
import io.github.clacy44.creative.studio.design.look.shownFaults
import io.github.clacy44.creative.studio.design.look.wordsOf
import io.github.clacy44.creative.studio.design.model.LayoutAnswerFile
import io.github.clacy44.creative.studio.design.model.LayoutLookRecord
import io.github.clacy44.creative.studio.design.model.LookFaultRecord
import io.github.clacy44.creative.studio.design.picture.DesignLook
import io.github.clacy44.creative.studio.design.picture.DesignPictures
import io.github.clacy44.creative.studio.design.store.LayoutStore
import io.github.clacy44.creative.studio.job.JobContext
import io.github.clacy44.creative.studio.keys.SecretSource
import io.github.clacy44.creative.studio.keys.redactSecrets
import io.github.clacy44.creative.studio.serverLog
import java.util.Locale
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The repairs of a layout job: the request that follows a refusal, and the one look at a plan that passed, with the
 * repair that the look may ask for.
 */
class LayoutRepair(
    private val secretSource: SecretSource,
    private val designPictures: DesignPictures,
    private val layouts: LayoutStore,
    private val design: LayoutDesign,
    private val judge: LayoutJudge,
    private val calls: ProviderCalls
) {

    /**
     * The request that follows a refusal: for an answer that is a plan, the plan as the studio corrected it, the
     * corrections, the shapes that are kept and the faults of the others ([RepairBrief]); for one that is not, the
     * answer as it was and the reasons. A refusal at the picture stage repeats the smallest window of each shape it
     * names: what the model changes is the window, the studio fits the photograph.
     */
    internal fun repairRequest(
        plan: DesignPlan,
        first: String,
        reply: LayoutReply,
        result: Judged,
        look: DesignLook
    ): String {
        val corrected = result.corrected ?: return answerRepairText(first, calls.answerOf(reply), result.problems)

        val shown = shownFaults(result.faults).map { it.sentence }.toSet()
        val named = result.pictureProblems.filter { it in shown }

        val windows = if (named.isEmpty()) {
            emptyList()
        } else {
            smallestWindowSentences(look.labeled, named, design.formatsOf(plan))
        }

        val ranges = if (named.isEmpty()) {
            emptyList()
        } else {
            windowRangeSentences(look.labeled, named, design.formatsOf(plan))
        }

        val text = redactSecrets(encodePlan(corrected).take(MAX_PLAN_TEXT), secretSource.secretValues())

        return RepairBrief(
            first = first,
            plan = text,
            mends = result.mends.map { it.copy(sentence = redactSecrets(it.sentence, secretSource.secretValues())) },
            kept = result.kept,
            faults = result.faults,
            fitted = result.fitted,
            windows = windows,
            ranges = ranges
        ).text()
    }

    /**
     * The look at a design that passed every check, before it is saved (see [LayoutDesign]): a design that is a
     * revision, or whose photographs were not sent, or that has no looker, is returned as it passed, with no event and
     * no record. Otherwise one request shows the model three renders of it; a fault it names is asked for once more
     * with the studio's own sentences, in [LookMode.ON], and the mended plan replaces the one that passed only when it
     * passes every check and the three guards. In every other case the plan that passed is returned as it passed, with
     * what the look came to. Each of the two calls is a providerCall event with index 0 and the layout's number in
     * "layout"; a 429 stops the job's further requests; nothing here sends a third call.
     */
    internal suspend fun lookAndRepair(
        jobContext: JobContext,
        plan: DesignPlan,
        index: Int,
        id: String,
        passed: ToSave,
        first: String,
        fitted: List<String>,
        concept: PlanConcept?,
        look: DesignLook,
        thinking: String?,
        sent: SentWords
    ): ToSave {
        val looker = plan.looker ?: return passed

        if (plan.lookMode == LookMode.OFF || concept == null || look.prompt.isEmpty())
            return passed

        val hero = look.pictures.first()

        fun notLooked(reason: String, sentence: String? = null, model: String? = null): ToSave {
            looked(
                jobContext = jobContext,
                index = index,
                outcome = LOOK_NOT_LOOKED,
                reason = reason,
                sentence = sentence
            )

            return passed.withLook(LayoutLookRecord(LOOK_NOT_LOOKED, reason = reason, model = model))
        }

        if (plan.rateLimited != null)
            return notLooked("limited")

        jobContext.ensureActive()

        val renders = try {
            designPictures.lookRenders(
                context = plan.context,
                accepted = passed.accepted,
                hero = hero,
                sent = sent
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            serverLog.error("The renders of a look failed with an unexpected ${e.javaClass.name}.")

            return notLooked("render")
        }

        // Another candidate may have been answered 429 while the renders were drawn: nothing is sent after that.
        if (plan.rateLimited != null)
            return notLooked("limited")

        jobContext.ensureActive()

        val sizes = renders.map { it.size }
        val started = TimeSource.Monotonic.markNow()
        val answered = design.stoppable(plan.outOfTime) { looker.look(renders.map { it.picture }, sizes) }
        val result = answered ?: return passed.withLook(LayoutLookRecord(LOOK_STOPPED))
        lookCall(
            jobContext = jobContext,
            plan = plan,
            looker = looker,
            index = index,
            attempt = passed.attempts + 1,
            ms = started.elapsedNow().inWholeMilliseconds,
            renders = renders,
            result = result
        )

        val model = looker.model

        val found = when (result) {
            is LookRateLimited -> return notLooked("limited", model = model)
            is LookUnusable -> return notLooked("unusable", result.sentence, model)
            is LookFailed -> return notLooked("failed", result.sentence, model)
            is LookClean -> {
                looked(jobContext, index, LOOK_CLEAN)

                return passed.withLook(LayoutLookRecord(LOOK_CLEAN, model = model))
            }
            is LookFound -> result.findings.map { LookSeen(it.fault, renders[it.picture - 1]) }
        }

        val faults = found.map { LookFaultRecord(it.fault.word, it.render.shape.word) }

        fun kept(why: String): ToSave {
            looked(
                jobContext = jobContext,
                index = index,
                outcome = LOOK_KEPT,
                faults = found,
                reason = why
            )

            return passed.withLook(
                LayoutLookRecord(
                    outcome = LOOK_KEPT,
                    faults = faults,
                    reason = why,
                    model = model
                )
            )
        }

        if (plan.lookMode == LookMode.RECORD) {
            looked(
                jobContext = jobContext,
                index = index,
                outcome = LOOK_RECORDED,
                faults = found
            )

            return passed.withLook(LayoutLookRecord(LOOK_RECORDED, faults, model = model))
        }

        // Another candidate may have been answered 429 meanwhile, or the job stopped: the layout stays as it passed.
        if (plan.rateLimited != null)
            return kept("limited")

        jobContext.ensureActive()

        val sentences = found.map { lookRepairSentence(it.fault, it.render.shape, it.render.size) }
        val named = planShapes.filter { shape -> found.any { it.render.shape == shape } }
        val prompt = lookRepairText(
            first = first,
            answer = redactSecrets(encodePlan(passed.accepted.plan).take(MAX_PLAN_TEXT), secretSource.secretValues()),
            sentences = sentences,
            fitted = fitted,
            shapes = named.map { it.word }
        )
        val attempt = passed.attempts + 2

        val mended = try {
            val repaired = design.stoppable(plan.outOfTime) {
                calls.call(
                    jobContext = jobContext,
                    plan = plan,
                    index = 0,
                    attempt = attempt,
                    prompt = prompt,
                    pictures = look.prompt,
                    kind = "lookRepair",
                    thinking = thinking,
                    layout = index
                )
            }

            repaired ?: return passed.withLook(LayoutLookRecord(LOOK_STOPPED))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val sentence = calls.failureSentence(plan.writer, e)

            if (calls.isRateLimited(e))
                plan.rateLimited = plan.rateLimited ?: sentence

            calls.record(
                plan = plan,
                jobContext = jobContext,
                index = index,
                attempt = attempt,
                prompt = prompt,
                answer = "",
                outcome = "failed",
                problems = listOf(sentence),
                schemaDropped = e is SchemaDroppedFailure,
                schemaRefusal = (e as? SchemaDroppedFailure)?.schemaRefusal,
                kind = "lookRepair",
                pictures = look.prompt,
                thinking = thinking
            )

            return kept(if (calls.isRateLimited(e)) "limited" else "failed")
        }

        val judged = judge.judge(
            jobContext = jobContext,
            plan = plan,
            index = index,
            id = id,
            reply = mended,
            concept = concept,
            look = look
        )
        val guard = guardOf(passed, judged, named)
        calls.record(
            plan = plan,
            jobContext = jobContext,
            index = index,
            attempt = attempt,
            prompt = prompt,
            answer = calls.answerOf(mended),
            outcome = guard?.word ?: judged.outcome,
            problems = guard?.sentence?.let { listOf(it) } ?: judged.problems,
            schemaDropped = mended.schemaDropped,
            schemaRefusal = mended.facts.schemaRefusal,
            kind = "lookRepair",
            pictures = look.prompt,
            thinking = thinking,
            fitted = judged.fitted
        )

        val accepted = judged.accepted
        val proof = judged.proof

        if (accepted == null || proof == null)
            return kept("refused")

        if (guard != null)
            return kept(guard.word)

        looked(
            jobContext = jobContext,
            index = index,
            outcome = LOOK_MENDED,
            faults = found
        )

        return ToSave(
            accepted = accepted,
            proof = proof,
            attempts = attempt,
            look = LayoutLookRecord(LOOK_MENDED, faults, model = model),
            mends = judged.mends
        )
    }

    /** The reason a mended layout is not used: its [word], and the [sentence] the answer file keeps. */
    private data class MendGuard(
        val word: String,
        val sentence: String
    )

    /**
     * Why a mended layout that passed every check is still not used, as the word of the reason and the sentence the
     * answer file keeps, or null when it may replace the one that passed: it is the same layout, or it changes the
     * family or a shape that was not named, or it leaves out or squeezes more than the one that passed.
     */
    private fun guardOf(passed: ToSave, judged: Judged, named: List<AspectClass>): MendGuard? {
        val accepted = judged.accepted ?: return null
        val proof = judged.proof ?: return null

        if (planDigest(accepted.plan) == planDigest(passed.accepted.plan))
            return MendGuard(
                word = "same",
                sentence = "The mended layout was the same as the one that passed."
            )

        val unnamed = planShapes.filter { it !in named }
        val changedShapes = unnamed.filter { shape ->
            val written = accepted.plan.layouts[shape]?.let { encodeShape(it) }
            val before = passed.accepted.plan.layouts[shape]?.let { encodeShape(it) }

            written != before
        }
        val changedType = listOfNotNull("type".takeIf { accepted.plan.type != passed.accepted.plan.type })
        val changed = changedShapes.map { it.word } + changedType

        if (changed.isNotEmpty())
            return MendGuard(
                word = "changedOthers",
                sentence = "The mended layout changed shapes that were not named: ${wordsOf(changed)}."
            )

        if (proof.dropped > passed.proof.dropped || proof.squeezed > passed.proof.squeezed)
            return MendGuard(
                word = "worse",
                sentence = "The mended layout leaves out or squeezes more than the one that passed."
            )

        return null
    }

    /**
     * One look, reported with a providerCall event of the kind "look" (the writer's fields from the call's facts, and
     * the layout's number; nothing of the pictures) and kept in layouts/answers/ as the studio read it. A 429 stops the
     * job's requests, as the writer's does. The event has index 0: the call is the candidate's, made after its answer
     * was judged, so that the page, which counts a failed providerCall against the candidate it names, counts none.
     */
    private fun lookCall(
        jobContext: JobContext,
        plan: DesignPlan,
        looker: DesignLooker,
        index: Int,
        attempt: Int,
        ms: Long,
        renders: List<LookRender>,
        result: LookResult
    ) {
        val seconds = "%.1f".format(Locale.ROOT, ms / 1000.0)
        val provider = looker.id.replaceFirstChar { it.uppercase() }

        val failure = when (result) {
            is LookClean, is LookFound -> null
            is LookUnusable -> result.sentence
            is LookFailed -> result.sentence
            is LookRateLimited -> "$provider returned HTTP 429"
        }

        if (result is LookRateLimited)
            plan.rateLimited = plan.rateLimited ?: "$provider returned HTTP 429, so the studio sent no more requests."

        val message = if (failure == null) {
            "$provider looked at layout $index in $seconds s."
        } else {
            "$provider did not look at layout $index after $seconds s: $failure"
        }

        calls.emitProviderCall(
            jobContext = jobContext,
            message = message,
            provider = looker.id,
            model = looker.model,
            index = 0,
            attempt = attempt,
            ms = ms,
            schemaDropped = false,
            failure = failure,
            facts = result.facts,
            kind = "look",
            pictures = renders.size,
            thinking = looker.thinkingLevel
        ) { put("layout", index) }

        val seen = (result as? LookFound)?.findings.orEmpty()

        val answer = when (result) {
            is LookClean -> buildJsonObject { put("faults", JsonArray(emptyList())) }.toString()
            is LookFound -> buildJsonObject {
                val shown = result.findings.map {
                    buildJsonObject {
                        put("picture", it.picture)
                        put("fault", it.fault.word)
                    }
                }
                put("faults", JsonArray(shown))
            }.toString()
            else -> ""
        }

        val outcome = when (result) {
            is LookClean -> "clean"
            is LookFound -> "faults"
            is LookUnusable -> "unusable"
            is LookFailed -> "failed"
            is LookRateLimited -> "limited"
        }

        val problems = if (result is LookFound) {
            seen.map {
                val render = renders[it.picture - 1]

                lookRepairSentence(it.fault, render.shape, render.size)
            }
        } else {
            listOfNotNull(failure)
        }

        val secrets = secretSource.secretValues()
        val file = LayoutAnswerFile(
            promptVersion = LOOK_PROMPT_VERSION,
            provider = looker.id,
            model = looker.model,
            userPrompt = redactSecrets(lookPrompt(renders.map { it.size }), secrets),
            answer = redactSecrets(answer, secrets),
            outcome = outcome,
            problems = problems.map { redactSecrets(it, secrets) }.take(MAX_REASONS),
            schemaMode = "jsonOnly",
            schemaRefusal = null,
            kind = "look",
            pictures = renders.map { it.picture.label },
            thinkingLevel = looker.thinkingLevel
        )

        layouts.writeAnswer(
            jobId = jobContext.jobId,
            number = index,
            attempt = attempt,
            record = file
        )
    }

    /**
     * The layoutLooked event of layout [index]: what the look came to, in a sentence and in fields (the faults with
     * their shape and the id of the format they were seen in).
     */
    internal fun looked(
        jobContext: JobContext,
        index: Int,
        outcome: String,
        faults: List<LookSeen> = emptyList(),
        reason: String? = null,
        sentence: String? = null
    ) {
        val message = lookedMessage(
            index = index,
            outcome = outcome,
            faults = faults.map { it.fault to it.render.format.name },
            reason = reason,
            sentence = sentence,
            sizes = lookFormats().size
        )

        jobContext.emit(
            type = "layoutLooked",
            message = redactSecrets(message, secretSource.secretValues()),
            stage = "ask",
            data = buildJsonObject {
                put("index", index)
                put("outcome", outcome)
                put(
                    "faults",
                    JsonArray(
                        faults.map {
                            buildJsonObject {
                                put("fault", it.fault.word)
                                put("shape", it.render.shape.word)
                                put("size", it.render.format.id)
                            }
                        }
                    )
                )

                if (reason != null)
                    put("reason", reason)
            }
        )
    }
}
