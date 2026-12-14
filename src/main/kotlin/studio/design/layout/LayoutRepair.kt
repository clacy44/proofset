package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.generate.LayoutReply
import io.github.clacy44.creative.pipeline.generate.LookClean
import io.github.clacy44.creative.pipeline.generate.LookFailed
import io.github.clacy44.creative.pipeline.generate.LookFound
import io.github.clacy44.creative.pipeline.generate.LookRateLimited
import io.github.clacy44.creative.pipeline.generate.LookUnusable
import io.github.clacy44.creative.pipeline.generate.SchemaDroppedFailure
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.MAX_PLAN_TEXT
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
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
import io.github.clacy44.creative.studio.design.model.LayoutLookRecord
import io.github.clacy44.creative.studio.design.model.LookFaultRecord
import io.github.clacy44.creative.studio.design.picture.DesignLook
import io.github.clacy44.creative.studio.design.picture.DesignPictures
import io.github.clacy44.creative.studio.design.picture.labeledAsRenders
import io.github.clacy44.creative.studio.design.picture.renderedLine
import io.github.clacy44.creative.studio.design.picture.repairRenders
import io.github.clacy44.creative.studio.design.store.LayoutStore
import io.github.clacy44.creative.studio.job.JobContext
import io.github.clacy44.creative.studio.keys.SecretSource
import io.github.clacy44.creative.studio.keys.redactSecrets
import io.github.clacy44.creative.studio.serverLog
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The repairs of a layout job: the request that follows a refusal, and the one look at a plan that passed, with the
 * repair that the look may ask for.
 */
internal class LayoutRepair(
    internal val secretSource: SecretSource,
    private val designPictures: DesignPictures,
    layouts: LayoutStore,
    private val design: LayoutDesign,
    private val judge: LayoutJudge,
    internal val calls: ProviderCalls,
    private val richness: DesignRichness
) {

    private val lookCall = LookCall(secretSource, layouts, calls)

    /**
     * The request that follows a refusal: for an answer that is a plan, the plan as the studio corrected it, the
     * corrections, the shapes that are kept and the faults of the others ([RepairBrief]); for one that is not, the
     * answer as it was and the reasons. A refusal at the picture stage repeats the smallest window of each shape it
     * names: what the model changes is the window, the studio fits the photograph. A plan that compiled is drawn in the
     * sizes of the shapes the faults name, and those drawings go before the campaign's photographs ([drawingsOf]). An
     * answer that was asked for as an art direction is asked again by [directionRequest].
     */
    internal suspend fun repairRequest(
        plan: DesignPlan,
        first: String,
        reply: LayoutReply,
        result: Judged,
        look: DesignLook,
        sent: SentWords
    ): RepairRequest {
        if (result.directed)
            return directionRequest(plan, first, reply, result, look, sent)

        val corrected = result.corrected
            ?: return RepairRequest(answerRepairText(first, calls.answerOf(reply), result.problems), look.prompt)

        val faultsShown = shownFaults(result.faults)
        val shown = faultsShown.map { it.sentence }.toSet()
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
        val started = TimeSource.Monotonic.markNow()
        val drawings = drawingsOf(plan, result.drawable, look, sent, faultsShown.mapNotNull { it.shape })
        val renderMs = started.elapsedNow().inWholeMilliseconds.takeIf { drawings.isNotEmpty() }

        val brief = RepairBrief(
            first = first,
            plan = text,
            mends = result.mends.map { it.copy(sentence = redactSecrets(it.sentence, secretSource.secretValues())) },
            kept = result.kept,
            faults = result.faults,
            fitted = result.fitted,
            windows = windows,
            ranges = ranges,
            rendered = drawings.map(::renderedLine)
        )

        return RepairRequest(brief.text(), drawings.map { it.picture } + look.prompt, renderMs)
    }

    /**
     * The drawings of [drawable], the plan the refused answer came to, in the sizes of the [shapes] the faults name
     * (picture/RepairRenders.kt). None when the photographs are not sent ([look] holds none), when the answer was no
     * plan that compiled ([drawable] is null), or when the job may send no more requests.
     */
    internal suspend fun drawingsOf(
        plan: DesignPlan,
        drawable: AcceptedPlan?,
        look: DesignLook,
        sent: SentWords,
        shapes: List<AspectClass>
    ): List<LookRender> {
        val hero = look.pictures.firstOrNull()

        if (drawable == null || hero == null || look.prompt.isEmpty() || plan.noNewCalls.isCompleted)
            return emptyList()

        return designPictures.repairRenders(plan.context, drawable, hero, sent, shapes)
    }

    /**
     * The look at a design that passed every check, before it is saved (see [LayoutDesign]): a design that is a
     * revision, or whose photographs were not sent, or that has no looker, is returned as it passed, with no event and
     * no record. Otherwise one request shows the model three renders of it; a fault it names is, for a plain plan, asked
     * for once more with the studio's own sentences, in [LookMode.ON] (a directed design's faults are only recorded, since
     * the repair's guards cannot keep shapes unchanged when a direction is written again), and the mended plan replaces the one that passed only when it
     * passes every check and the five guards. In every other case the plan that passed is returned as it passed, with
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
                writer = plan.writer.id,
                outcome = LOOK_NOT_LOOKED,
                reason = reason,
                sentence = sentence
            )

            return passed.withLook(LayoutLookRecord(LOOK_NOT_LOOKED, reason = reason, model = model))
        }

        if (plan.rateLimited != null)
            return notLooked("limited")

        jobContext.ensureActive()

        // No call of any kind is sent after the budget is over, so the renders for one are not drawn: the plan that
        // passed is saved as it passed.
        if (plan.noNewCalls.isCompleted)
            return passed.withLook(LayoutLookRecord(LOOK_STOPPED))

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

        // No call of any kind is sent after the budget is over: the plan that passed is saved as it passed.
        if (plan.noNewCalls.isCompleted)
            return passed.withLook(LayoutLookRecord(LOOK_STOPPED))

        val started = TimeSource.Monotonic.markNow()
        val answered = design.stoppable(plan.outOfTime) { looker.look(renders.map { it.picture }, sizes) }
        val result = answered ?: return passed.withLook(LayoutLookRecord(LOOK_STOPPED))
        lookCall.report(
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
                looked(jobContext, index, plan.writer.id, LOOK_CLEAN)

                return passed.withLook(LayoutLookRecord(LOOK_CLEAN, model = model))
            }
            is LookFound -> result.findings.map { LookSeen(it.fault, renders[it.picture - 1]) }
        }

        val faults = found.map { LookFaultRecord(it.fault.word, it.render.shape.word) }

        fun kept(why: String, plain: ToSave = passed): ToSave {
            looked(
                jobContext = jobContext,
                index = index,
                writer = plan.writer.id,
                outcome = LOOK_KEPT,
                faults = found,
                reason = why,
                density = plan.density
            )

            return plain.withLook(
                LayoutLookRecord(
                    outcome = LOOK_KEPT,
                    faults = faults,
                    reason = why,
                    model = model
                )
            )
        }

        // The look-repair's guards keep the shapes the look names unchanged, which a rewritten direction cannot promise, and
        // its sentences name windows and cells: the look of a directed design is recorded only.
        if (plan.lookMode == LookMode.RECORD || passed.accepted.plan.direction != null) {
            looked(
                jobContext = jobContext,
                index = index,
                writer = plan.writer.id,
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

        // The look's own drawings of the sizes it named, as it saw them, go before the campaign's photographs.
        val drawings = labeledAsRenders(renders.filter { render -> found.any { it.render == render } })
        val sentPictures = drawings.map { it.picture } + look.prompt
        val prompt = lookRepairText(
            first = first,
            answer = redactSecrets(encodePlan(passed.accepted.plan).take(MAX_PLAN_TEXT), secretSource.secretValues()),
            sentences = sentences,
            fitted = fitted,
            shapes = named.map { it.word },
            rendered = drawings.map(::renderedLine)
        )

        // The look can only subtract: no call is sent after the budget is over.
        if (plan.noNewCalls.isCompleted)
            return passed.withLook(LayoutLookRecord(LOOK_STOPPED))

        val attempt = passed.attempts + 2

        val mended = try {
            val repaired = design.stoppable(plan.outOfTime) {
                calls.call(
                    jobContext = jobContext,
                    plan = plan,
                    index = 0,
                    attempt = attempt,
                    prompt = prompt,
                    pictures = sentPictures,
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
                pictures = sentPictures,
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
        val unchanged = guardOf(passed, judged, named)
        val mendedPlan = judged.accepted
        val checked = unchanged == null && mendedPlan != null && judged.proof != null

        // The mended plan is compared with the other candidates of the request that have passed and with the designs made
        // earlier for the campaign, not with itself.
        val signature = if (checked) design.variety.signatureFor(plan, mendedPlan) else null
        val alike = alikeGuard(signature != null && design.variety.closeToEarlier(plan, index, concept, signature, passed.alikeEarlier))
        val before = if (checked && alike == null) richness.of(plan, passed.accepted) else null
        val after = if (before != null && mendedPlan != null) richness.of(plan, mendedPlan) else null
        val guard = unchanged ?: alike ?: poorerGuard(before, after, plan.density)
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
            pictures = sentPictures,
            thinking = thinking,
            fitted = judged.fitted
        )

        val accepted = judged.accepted
        val proof = judged.proof

        if (accepted == null || proof == null)
            return kept("refused")

        if (guard != null)
            return kept(guard.word, before?.let { passed.withScore(it) } ?: passed)

        looked(
            jobContext = jobContext,
            index = index,
            writer = plan.writer.id,
            outcome = LOOK_MENDED,
            faults = found
        )

        // The mended plan is the design this candidate is now: the candidates that pass later are compared with it.
        signature?.let { plan.passedSignatures[index] = PassedSignature(it, concept.system != null) }

        return ToSave(
            accepted = accepted,
            proof = proof,
            attempts = attempt,
            look = LayoutLookRecord(LOOK_MENDED, faults, model = model),
            mends = judged.mends,
            score = after,
            alikeEarlier = passed.alikeEarlier
        )
    }

    /**
     * The layoutLooked event of layout [index]: what the look came to, in a sentence and in fields (the faults with
     * their shape and the id of the format they were seen in). The sentence names the provider [writer] (the id of the
     * job's own writer, which is not always the one the settings name now).
     */
    internal fun looked(
        jobContext: JobContext,
        index: Int,
        writer: String,
        outcome: String,
        faults: List<LookSeen> = emptyList(),
        reason: String? = null,
        sentence: String? = null,
        density: Density? = null
    ) {
        val message = lookedMessage(
            index = index,
            outcome = outcome,
            faults = faults.map { it.fault to it.render.format.name },
            reason = reason,
            sentence = sentence,
            sizes = lookFormats().size,
            provider = providerLabelOf(writer),
            density = density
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
