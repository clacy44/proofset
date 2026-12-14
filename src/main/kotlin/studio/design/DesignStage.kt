package io.github.clacy44.creative.studio.design

import io.github.clacy44.creative.pipeline.generate.DesignLooker
import io.github.clacy44.creative.pipeline.generate.LayoutWriter
import io.github.clacy44.creative.pipeline.generate.SubjectLocator
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.builtInTemplates
import io.github.clacy44.creative.studio.StudioHooks
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.DesignMode
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.campaign.store.CampaignViews
import io.github.clacy44.creative.studio.design.layout.LayoutContext
import io.github.clacy44.creative.studio.design.layout.LayoutContexts
import io.github.clacy44.creative.studio.design.layout.LayoutDesign
import io.github.clacy44.creative.studio.design.layout.LookMode
import io.github.clacy44.creative.studio.design.layout.MAX_LAYOUT_COUNT
import io.github.clacy44.creative.studio.design.library.AdoptResult
import io.github.clacy44.creative.studio.design.library.LayoutChoice
import io.github.clacy44.creative.studio.design.library.LayoutLibrary
import io.github.clacy44.creative.studio.design.model.DesignOutcome
import io.github.clacy44.creative.studio.design.model.DesignSource
import io.github.clacy44.creative.studio.design.model.FallbackReason
import io.github.clacy44.creative.studio.design.model.ProductionDesign
import io.github.clacy44.creative.studio.design.store.isMadeLayoutId
import io.github.clacy44.creative.studio.design.store.shortText
import io.github.clacy44.creative.studio.job.JobContext
import io.github.clacy44.creative.studio.job.JobFailure
import io.github.clacy44.creative.studio.keys.SecretSource
import io.github.clacy44.creative.studio.keys.redactSecrets
import io.github.clacy44.creative.studio.serverLog
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.workspace.CampaignLocks
import io.github.clacy44.creative.studio.workspace.nowIso
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The standard design that stands in when a brand kit's own template is not one of the standard designs. */
internal const val DEFAULT_STANDARD_DESIGN = "diagonal"

/**
 * What a production is told when the design stage stopped for a reason of its own: no word of the exception, which
 * could name a file or quote a request.
 */
private const val STAGE_FAILED_SENTENCE =
    "The design stage stopped because of a problem on the server. The details are in the server log."

/** How many frames of an unexpected exception's stack the server log keeps. */
private const val LOGGED_FRAMES = 30

/** How many designs the stage asks the model for. */
private const val DESIGNS_ASKED = MAX_LAYOUT_COUNT

/**
 * What the design stage leaves for the rest of the production: the campaign and template to build with, and the block
 * for the result (null for a standard campaign).
 */
internal class DesignRun(
    val campaign: Campaign,
    val template: Template,
    val design: ProductionDesign?
)

private fun started(jobContext: JobContext, writer: LayoutWriter?) = jobContext.emit(
    type = "stageStarted",
    message = "Designing the creatives from the brief and the brand kit.",
    stage = "design",
    data = buildJsonObject {
        put("count", DESIGNS_ASKED)
        writer?.let {
            put("provider", it.id)
            put("model", it.model)
        }
    }
)

private fun unusable(jobContext: JobContext, campaign: Campaign, sentence: String) = jobContext.emit(
    type = "warning",
    message = sentence,
    stage = "design",
    data = buildJsonObject {
        put("reason", "unusable")
        put("templateId", campaign.templateId)
    }
)

/**
 * What a fallback says of the proof of the standard designs: nothing when the campaign's own design [own] passed; which
 * design is used, and why the ones before it were not,
 * when [used] is another; and that none passed when [used] is null.
 */
private fun provedSentence(own: String, used: String?, failed: List<Pair<String, String>>): String? {
    if (used == own)
        return null

    fun named(id: String) = builtInTemplate(id)?.name ?: id
    val reasons = failed.joinToString("; ") { (id, problem) ->
        "${named(id)}: ${shortText(problem, MAX_PROVED_PROBLEM)}"
    }

    return if (used == null)
        "No standard design passes the checks at every size for this campaign, so the studio kept the campaign's own ($reasons)."
    else
        "The standard designs were proved on this campaign in turn; those that failed are $reasons. The studio uses the first that passes at every size, ${named(used)}, and the campaign's design is now it."
}

/** The most characters of one design's first problem in the sentence that says why it was not used. */
private const val MAX_PROVED_PROBLEM = 120

/** The wire name of [reason], which the serializer holds. */
private fun reasonName(reason: FallbackReason): String = studioJson
    .encodeToJsonElement(FallbackReason.serializer(), reason)
    .let { (it as JsonPrimitive).content }

/** Runs the design stage of a production: what the model is asked, what is adopted, and what stands in when none is. */
internal class DesignStage(
    private val layoutDesign: LayoutDesign,
    private val layoutLibrary: LayoutLibrary,
    private val hooks: StudioHooks,
    private val campaigns: CampaignStore,
    private val locks: CampaignLocks,
    private val secretSource: SecretSource,
    private val designDescriptions: DesignDescriptions,
    private val designSteps: DesignSteps,
    private val layoutContexts: LayoutContexts,
    private val layoutChoice: LayoutChoice,
    private val campaignViews: CampaignViews
) {

    /**
     * The design stage of a production of [campaign], which runs before the pipeline's creatives in the production's
     * own job [jobContext] (for [DesignStep.Ask], after its pictures: [photographs] are the ones it generated or found,
     * by product id). [template] is the one the production was checked with: the campaign's own for
     * [DesignStep.Standard] and [DesignStep.Keep], the fallback's for the others. A standard campaign and a kept design
     * emit nothing (a kept one adds its block to the result). [writer] is set for [DesignStep.Ask] only, and so are
     * [photographs], [locator], [looker] and [lookMode] (what is done with a look: the production's, as it was accepted).
     * A fallback never fails the job.
     */
    suspend fun runDesignStage(
        jobContext: JobContext,
        campaign: Campaign,
        step: DesignStep,
        template: Template,
        writer: LayoutWriter?,
        photographs: Map<String, String> = emptyMap(),
        locator: SubjectLocator? = null,
        looker: DesignLooker? = null,
        lookMode: LookMode = LookMode.OFF
    ): DesignRun = when (step) {
        DesignStep.Standard -> DesignRun(campaign = campaign, template = template, design = null)
        DesignStep.Keep -> {
            val info = withContext(Dispatchers.IO) { designDescriptions.labelOf(campaign.brandId, campaign.templateId) }
            val design = ProductionDesign(
                outcome = DesignOutcome.KEPT,
                templateId = campaign.templateId,
                name = info.name,
                source = info.source
            )

            DesignRun(campaign, template, design)
        }
        is DesignStep.Fallback -> {
            started(jobContext = jobContext, writer = null)
            step.unusable?.let { unusable(jobContext, campaign, it) }

            fallBack(
                jobContext = jobContext,
                campaign = campaign,
                usedId = step.fallbackId,
                template = template,
                reason = step.reason,
                providerSentence = null,
                note = step.note,
                candidates = emptyList()
            )
        }
        is DesignStep.Ask -> {
            try {
                started(jobContext, writer)
                step.unusable?.let { unusable(jobContext, campaign, it) }

                ask(
                    jobContext = jobContext,
                    campaign = campaign,
                    step = step,
                    template = template,
                    writer = checkNotNull(writer) { "a design is asked for with no writer" },
                    photographs = photographs,
                    locator = locator,
                    looker = looker,
                    lookMode = lookMode
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: JobFailure) {
                throw e
            } catch (e: Exception) {
                // The standard design was available all along: an exception the stage does not know is no reason to
                // build nothing. Only its class and its stack are logged, never its message, which may hold what a
                // request or a file said.
                serverLog.error(
                    "The design stage stopped with an unexpected {}; the creatives use the standard design.\n  at {}",
                    e.javaClass.name,
                    e.stackTrace.take(LOGGED_FRAMES).joinToString("\n  at ")
                )

                fallBack(
                    jobContext = jobContext,
                    campaign = campaign,
                    usedId = step.fallbackId,
                    template = template,
                    reason = FallbackReason.CALLS_FAILED,
                    providerSentence = STAGE_FAILED_SENTENCE,
                    note = null,
                    candidates = emptyList()
                )
            }
        }
    }

    private suspend fun ask(
        jobContext: JobContext,
        campaign: Campaign,
        step: DesignStep.Ask,
        template: Template,
        writer: LayoutWriter,
        photographs: Map<String, String>,
        locator: SubjectLocator?,
        looker: DesignLooker?,
        lookMode: LookMode
    ): DesignRun {
        val context = layoutContexts.layoutContext(campaign.id, photographs)

        // Told once for the job, before the key check: the check builds the requests of this round, and the candidates
        // are made in it.
        val round = layoutDesign.designRound(campaign.id, jobContext.jobId)

        if (designSteps.briefHoldsKey(context, step.direction, round))
            return fallBack(
                jobContext = jobContext,
                campaign = campaign,
                usedId = step.fallbackId,
                template = template,
                reason = FallbackReason.KEY_IN_BRIEF,
                providerSentence = null,
                note = null,
                candidates = emptyList()
            )

        val asked = layoutDesign.askForProduction(
            jobContext = jobContext,
            context = context,
            writer = writer,
            locator = locator,
            looker = looker,
            lookMode = lookMode,
            direction = step.direction,
            round = round,
            base = builtInTemplate(step.fallbackId)
        )
        jobContext.ensureActive()

        val candidates = asked.saved.sortedBy { it.index }.map { it.layoutId }

        for ((position, design) in chooseDesign(asked.saved).withIndex()) {
            when (val adopted = layoutLibrary.adoptForCampaign(campaign.id, design.layoutId, campaign.templateId)) {
                is AdoptResult.Adopted -> {
                    // Outside the locks: the campaign's creatives follow its design (Propagation).
                    hooks.campaignSaved(adopted.before, adopted.after)

                    return made(
                        jobContext = jobContext,
                        campaign = campaign,
                        after = adopted.after,
                        design = design,
                        saved = asked.saved,
                        first = position == 0,
                        stopped = asked.stopped,
                        candidates = candidates,
                        writer = writer
                    )
                }
                is AdoptResult.CampaignChanged -> {
                    val current = adopted.current

                    // The legal line was marked required while the model was designing: the design is the same, and the
                    // reason is the line's.
                    val legal =
                        current.templateId == campaign.templateId &&
                        current.designMode == DesignMode.AI &&
                        campaignViews.marksLegalRequired(current)

                    val reason = if (legal) FallbackReason.LEGAL_REQUIRED else FallbackReason.CHANGED

                    return changed(
                        jobContext = jobContext,
                        campaign = campaign,
                        current = current,
                        fallbackId = step.fallbackId,
                        template = template,
                        reason = reason,
                        candidates = candidates
                    )
                }
                AdoptResult.LayoutGone -> {}
            }
        }

        if (asked.saved.isNotEmpty()) {
            val current = campaigns.require(campaign.id)

            // Every design that passed is gone, and the campaign is as it was asked: its own design may be the one that
            // cannot be used, and the fallback replaces it.
            if (current.templateId == campaign.templateId)
                return fallBack(
                    jobContext = jobContext,
                    campaign = campaign,
                    usedId = step.fallbackId,
                    template = template,
                    reason = FallbackReason.CHANGED,
                    providerSentence = null,
                    note = null,
                    candidates = candidates
                )

            return changed(
                jobContext = jobContext,
                campaign = campaign,
                current = current,
                fallbackId = step.fallbackId,
                template = template,
                reason = FallbackReason.CHANGED,
                candidates = candidates
            )
        }

        return provenFallBack(
            jobContext = jobContext,
            campaign = campaign,
            step = step,
            template = template,
            context = context,
            reason = checkNotNull(asked.reason) { "no design was saved and no reason was given" },
            providerSentence = asked.sentence,
            candidates = candidates
        )
    }

    /**
     * No design by the model passed, so the creatives use a standard design, and one that has been proved on this
     * campaign: the campaign's own ([DesignStep.Ask.fallbackId]) when it passes the proof at every size, else the first
     * of the others, in catalog order, that does, and the message says which and why. When none passes, or when the
     * design to fall back to is a made one (it was proved when it was adopted), the creatives use the campaign's own
     * design as they always did. A creative follows the campaign's stored design, so another standard design that is
     * used becomes the campaign's design, as a standard design that replaces one that cannot be used does.
     */
    private suspend fun provenFallBack(
        jobContext: JobContext,
        campaign: Campaign,
        step: DesignStep.Ask,
        template: Template,
        context: LayoutContext,
        reason: FallbackReason,
        providerSentence: String?,
        candidates: List<String>
    ): DesignRun {
        val own = step.fallbackId

        if (builtInTemplate(own) == null)
            return fallBack(
                jobContext = jobContext,
                campaign = campaign,
                usedId = own,
                template = template,
                reason = reason,
                providerSentence = providerSentence,
                note = null,
                candidates = candidates
            )

        val failed = mutableListOf<Pair<String, String>>()
        val others = builtInTemplates()
            .map { it.id }
            .filter { it != own }

        for (standard in listOf(own) + others) {
            jobContext.ensureActive()
            val tried = checkNotNull(builtInTemplate(standard)) { "a standard design of the catalog" }

            val proof = try {
                layoutDesign.standardProver(tried, context.proof)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Only the kind of failure is logged: the message of an unexpected exception may hold what a file or a
                // request said.
                serverLog.error("The proof of the standard design {} stopped with an unexpected {}.", standard, e.javaClass.name)
                null
            }

            if (proof?.passed == true)
                return fallBack(
                    jobContext = jobContext,
                    campaign = campaign,
                    usedId = standard,
                    template = tried,
                    reason = reason,
                    providerSentence = providerSentence,
                    note = null,
                    candidates = candidates,
                    proved = provedSentence(own, standard, failed)
                )

            val problem = proof?.problems?.firstOrNull() ?: "the proof could not be run"
            failed += standard to redactSecrets(problem, secretSource.secretValues())
        }

        return fallBack(
            jobContext = jobContext,
            campaign = campaign,
            usedId = own,
            template = template,
            reason = reason,
            providerSentence = providerSentence,
            note = null,
            candidates = candidates,
            proved = provedSentence(own = own, used = null, failed = failed)
        )
    }

    private suspend fun made(
        jobContext: JobContext,
        campaign: Campaign,
        after: Campaign,
        design: SavedDesign,
        saved: List<SavedDesign>,
        first: Boolean,
        stopped: Int,
        candidates: List<String>,
        writer: LayoutWriter
    ): DesignRun {
        val provider = writer.id.replaceFirstChar { it.uppercase() }

        jobContext.emit(
            type = "stageFinished",
            message = choiceSentenceOf(design, provider, saved, first, stopped),
            stage = "design",
            data = buildJsonObject {
                put("outcome", "made")
                put("templateId", design.layoutId)
                put("name", design.name)
                put("index", design.index)
                put("candidates", JsonArray(candidates.map { JsonPrimitive(it) }))
                put("provider", writer.id)
                put("model", writer.model)
                put("dropped", design.dropped)
                put("squeezed", design.squeezed)
                put("richness", design.richness)
                put("gain", design.gain)
            }
        )

        return DesignRun(
            campaign = campaign.copy(templateId = design.layoutId),
            template = withContext(Dispatchers.IO) { layoutChoice.templateChosenFor(after, design.layoutId) },
            design = ProductionDesign(
                outcome = DesignOutcome.MADE,
                templateId = design.layoutId,
                name = design.name,
                source = DesignSource.MODEL,
                candidates = candidates,
                index = design.index
            )
        )
    }

    /**
     * The campaign was changed while the model was designing: nothing is adopted, and the creatives use the design it
     * has now, or [fallbackId] (built with [template]) when the design it has now cannot be used. A fallback never
     * fails the job.
     */
    private suspend fun changed(
        jobContext: JobContext,
        campaign: Campaign,
        current: Campaign,
        fallbackId: String,
        template: Template,
        reason: FallbackReason,
        candidates: List<String>
    ): DesignRun {
        val own = try {
            withContext(Dispatchers.IO) { layoutChoice.templateChosenFor(current, current.templateId) }
        } catch (_: ApiException) {
            null
        }

        return if (own != null) {
            fallBack(
                jobContext = jobContext,
                campaign = campaign,
                usedId = current.templateId,
                template = own,
                reason = reason,
                providerSentence = null,
                note = null,
                candidates = candidates
            )
        } else {
            fallBack(
                jobContext = jobContext,
                campaign = campaign,
                usedId = fallbackId,
                template = template,
                reason = reason,
                providerSentence = null,
                note = null,
                candidates = candidates
            )
        }
    }

    /**
     * The creatives use [usedId] and the result says why no design was made. A made design of the campaign that can no
     * longer be used ([usedId] is not its template) is replaced by [usedId] in the campaign itself, so that what is
     * stored is what is built; so is a standard design that was chosen because the campaign's own failed the proof
     * ([proved] says why, and is added to the message).
     */
    private suspend fun fallBack(
        jobContext: JobContext,
        campaign: Campaign,
        usedId: String,
        template: Template,
        reason: FallbackReason,
        providerSentence: String?,
        note: String?,
        candidates: List<String>,
        proved: String? = null
    ): DesignRun {
        val info = withContext(Dispatchers.IO) { designDescriptions.labelOf(campaign.brandId, usedId) }
        val message = fallbackMessage(reason, providerSentence, info.phrase(), layoutDesign.writerLabel()) + (proved?.let { " $it" } ?: "")

        jobContext.emit(
            type = "warning",
            message = message,
            stage = "design",
            data = buildJsonObject {
                put("reason", reasonName(reason))
                put("templateId", usedId)
                note?.let { put("note", it) }
            }
        )

        val usedChanged = usedId != campaign.templateId

        if (usedChanged && (isMadeLayoutId(campaign.templateId) || proved != null))
            replaceDesign(campaign, usedId)

        jobContext.emit(
            type = "stageFinished",
            message = "The creatives use ${info.phrase()}.",
            stage = "design",
            data = buildJsonObject {
                put("outcome", "fallback")
                put("reason", reasonName(reason))
                put("templateId", usedId)
                put("name", info.name)
                put("candidates", JsonArray(candidates.map { JsonPrimitive(it) }))
            }
        )

        return DesignRun(
            campaign = campaign.copy(templateId = usedId),
            template = template,
            design = ProductionDesign(
                outcome = DesignOutcome.FALLBACK,
                templateId = usedId,
                name = info.name,
                source = info.source,
                candidates = candidates,
                index = null,
                reason = reason,
                message = message
            )
        )
    }

    /**
     * Writes [standardId] as the design of [campaign] when its made design is still the one that cannot be used, under
     * the campaign's lock, and tells the hook outside it.
     */
    private suspend fun replaceDesign(campaign: Campaign, standardId: String) {
        val changed = locks.withCampaignLock(campaign.id) {
            val current = campaigns.require(campaign.id)

            if (current.templateId != campaign.templateId)
                return@withCampaignLock null

            val next = current.copy(templateId = standardId, revision = current.revision + 1, updatedAt = nowIso())
            campaigns.write(next)

            current to next
        }

        changed?.let { (before, after) -> hooks.campaignSaved(before, after) }
    }
}
