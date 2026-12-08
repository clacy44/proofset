package io.github.clacy44.creative.studio.run

import io.github.clacy44.creative.pipeline.generate.DesignLooker
import io.github.clacy44.creative.pipeline.generate.LayoutWriter
import io.github.clacy44.creative.pipeline.generate.SubjectLocator
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.builtInTemplates
import io.github.clacy44.creative.pipeline.template.plan.conceptsFor
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.planUserPrompt
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.DesignMode
import io.github.clacy44.creative.studio.design.layout.LayoutContext
import io.github.clacy44.creative.studio.design.layout.layoutContext
import io.github.clacy44.creative.studio.design.layout.layoutModelId
import io.github.clacy44.creative.studio.design.layout.layoutUnavailableNote
import io.github.clacy44.creative.studio.design.model.CampaignDesignView
import io.github.clacy44.creative.studio.design.model.DesignInfo
import io.github.clacy44.creative.studio.design.model.DesignOutcome
import io.github.clacy44.creative.studio.design.model.DesignSource
import io.github.clacy44.creative.studio.design.model.FallbackReason
import io.github.clacy44.creative.studio.design.model.LastProductionDesign
import io.github.clacy44.creative.studio.design.model.LayoutSource
import io.github.clacy44.creative.studio.design.model.NextDesign
import io.github.clacy44.creative.studio.design.model.ProductionDesign
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.design.store.MAX_MADE_LAYOUTS
import io.github.clacy44.creative.studio.design.store.isMadeLayoutId
import io.github.clacy44.creative.studio.design.store.shortText
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.keys.redactConfigured
import io.github.clacy44.creative.studio.keys.redactSecrets
import io.github.clacy44.creative.studio.serverLog
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.workspace.nowIso
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The standard design that stands in when a brand kit's own template is not one of the standard designs. */
private const val DEFAULT_STANDARD_DESIGN = "diagonal"

/**
 * What a production is told when the design stage stopped for a reason of its own: no word of the exception, which
 * could name a file or quote a request.
 */
private const val STAGE_FAILED_SENTENCE = "The design stage stopped because of a problem on the server. The details are in the server log."

/** How many frames of an unexpected exception's stack the server log keeps. */
private const val LOGGED_FRAMES = 30

/** How many designs the stage asks the model for. */
private const val DESIGNS_ASKED = MAX_LAYOUT_COUNT

/**
 * What a production's "design" field asks for: [AUTO] designs when the campaign has no made design, [NEW] designs
 * another, [KEEP] never asks the model.
 */
internal enum class DesignChoice { AUTO, NEW, KEEP }

/** The choice a request names: absent or "auto", "new" or "keep"; anything else is a 400. */
internal fun designChoiceOf(design: String?): DesignChoice = when (design) {
    null, "auto" -> DesignChoice.AUTO
    "new" -> DesignChoice.NEW
    "keep" -> DesignChoice.KEEP
    else -> throw badRequest("The \"design\" must be auto, new or keep, but is \"${design.take(20)}\".")
}

/**
 * What a production does about the design of its campaign, decided before the job is queued. [Standard] is a campaign
 * that uses a standard design: nothing is added to the production. [Keep] builds with the design the campaign has.
 * [Fallback] wanted a design and cannot ask for one now, so it builds with [Fallback.fallbackId] and says why. [Ask]
 * asks the model for designs, and builds with [Ask.fallbackId] if none can be used. [unusable] is the sentence for a
 * made design of the campaign that can no longer be used, which `fallbackId` then replaces.
 */
internal sealed interface DesignStep {
    data object Standard : DesignStep
    data object Keep : DesignStep
    class Fallback(
        val reason: FallbackReason,
        val fallbackId: String,
        val unusable: String?,
        val note: String? = null
    ) : DesignStep
    class Ask(
        val direction: String?,
        val fallbackId: String,
        val unusable: String?
    ) : DesignStep
}

/** The design the model made and the proof's own counts of what it left out and squeezed, as the stage saved it. */
internal class SavedDesign(
    val layoutId: String,
    val index: Int,
    val name: String,
    val dropped: Int,
    val squeezed: Int
)

/**
 * What asking the model for a production's designs came to: the ones saved, or when none was, why and the sentence (the
 * provider's for CALLS_FAILED, the studio's for TIME_LIMIT). [stopped] counts the candidates the studio stopped asking.
 */
internal class DesignAsk(
    val saved: List<SavedDesign>,
    val reason: FallbackReason?,
    val sentence: String?,
    val stopped: Int = 0
)

/**
 * The order the saved designs are tried in: the fewest left out, then the fewest squeezed, then the lowest candidate
 * number.
 */
internal fun chooseDesign(saved: List<SavedDesign>): List<SavedDesign> = saved.sortedWith(
    compareBy({ it.dropped }, { it.squeezed }, { it.index })
)

/**
 * The 400 for a design direction of a campaign that now fails the rule it was stored under (a key configured later,
 * say): the stage would send it to the model.
 */
internal fun StudioApp.requireUsableDirection(direction: String) {
    when (directionFault(direction, secretValues())) {
        DirectionFault.TOO_LONG -> throw badRequest("The design direction of this campaign is longer than $MAX_DIRECTION_LENGTH characters. Change it in the brief.")
        DirectionFault.NOT_ONE_LINE -> throw badRequest("The design direction of this campaign is not one line of plain text. Change it in the brief.")
        DirectionFault.HOLDS_KEY -> throw badRequest("The design direction of this campaign holds something that looks like a secret key. Change it in the brief.")
        null -> {}
    }
}

/**
 * The design the production is checked and built with before the stage has run: the fallback's for a stage that is
 * wanted, else the campaign's own.
 */
internal fun DesignStep.templateIdFor(c: Campaign): String = when (this) {
    is DesignStep.Fallback -> fallbackId
    is DesignStep.Ask -> fallbackId
    DesignStep.Standard, DesignStep.Keep -> c.templateId
}

/** The sentence for a brief that holds a configured key, which is never sent. */
internal const val BRIEF_HOLDS_KEY_SENTENCE = "The brief holds the provider key, so nothing can be sent to the model. Remove it from the brief."

/**
 * True when what the model would be told of [context] and [direction] holds one of the configured keys (or a piece of
 * one): then nothing is sent. The request without a concept is checked, and so is the request of each candidate in the
 * job's [round] (designRound), with its concept and worked example, for every kind of photograph the concepts depend
 * on: those are the studio's own words, but they are sent, so a key that only one candidate's request holds stops the
 * job as well. The candidates are those of a request for the most designs and those of one for [count], because the
 * round and the number asked for together pick a concept.
 */
internal fun StudioApp.briefHoldsKey(
    context: LayoutContext,
    direction: String?,
    round: Int,
    count: Int = MAX_LAYOUT_COUNT
): Boolean {
    val secrets = secretValues()
    fun holds(prompt: String) = redactConfigured(prompt, secrets) != prompt
    if (holds(planUserPrompt(context.brief(null, direction)))) return true
    return (PictureKind.entries + null).any { kind ->
        setOf(MAX_LAYOUT_COUNT, count).any { asked ->
            val concepts = conceptsFor(asked, kind, context.proof.tokens, round, systems = designSystemSpecs())
            concepts.withIndex().any { (i, concept) ->
                holds(
                    planUserPrompt(
                        context.brief(concept, direction, null, concepts.filter { it !== concept }, i + 1, asked)
                    )
                )
            }
        }
    }
}

/**
 * The standard design a brand's campaigns fall back to: the kit's own template when it is one of the standard designs,
 * else the first.
 */
private fun StudioApp.brandStandardId(c: Campaign): String =
    brands.readBrand(c.brandId)?.template?.takeIf { builtInTemplate(it) != null } ?: DEFAULT_STANDARD_DESIGN

/** Why the made design of [c] cannot be used now, in a sentence, or null when it can be; nothing is written. */
private fun StudioApp.unusableDesign(c: Campaign): String? {
    try {
        templateChosenFor(c, c.templateId)
        return null
    } catch (_: ApiException) {
        return when (val found = layouts.lookup(c.templateId)) {
            LayoutLookup.Missing -> "The campaign's design is no longer there."
            is LayoutLookup.Unreadable -> "The campaign's design" + (found.name?.let { " \"$it\"" } ?: "") + " cannot be read: ${found.problem}."
            is LayoutLookup.Found -> "The campaign's design \"${found.accepted.plan.name}\" cannot be used."
        }
    }
}

/**
 * What a production of [c] with [choice] does about its design. Pure: no writer is built and nothing is written. A
 * campaign that uses a standard design is [DesignStep.Standard] (and 409 standard_design for [DesignChoice.NEW]); the
 * picture provider of the request is never read here.
 */
internal fun StudioApp.designStepFor(c: Campaign, choice: DesignChoice): DesignStep {
    if (c.designMode == DesignMode.STANDARD) {
        if (choice == DesignChoice.NEW) throw conflict("standard_design", "This campaign uses a standard design, so the model does not design it. Switch it to the model's design first.")
        return DesignStep.Standard
    }
    if (choice == DesignChoice.KEEP) return DesignStep.Keep
    val made = isMadeLayoutId(c.templateId)
    val unusable = if (made) unusableDesign(c) else null
    if (choice == DesignChoice.AUTO && made && unusable == null) return DesignStep.Keep
    val fallbackId = if (made && unusable != null) brandStandardId(c) else c.templateId
    return when {
        layoutModelId(this) == null -> DesignStep.Fallback(FallbackReason.UNAVAILABLE, fallbackId, unusable, layoutUnavailableNote(this))
        marksLegalRequired(c) -> DesignStep.Fallback(FallbackReason.LEGAL_REQUIRED, fallbackId, unusable)
        !layoutLibrary.hasRoom() -> DesignStep.Fallback(FallbackReason.LIMIT, fallbackId, unusable)
        else -> DesignStep.Ask(c.designDirection, fallbackId, unusable)
    }
}

/**
 * What the design stage leaves for the rest of the production: the campaign and template to build with, and the block
 * for the result (null for a standard campaign).
 */
internal class DesignRun(
    val campaign: Campaign,
    val template: Template,
    val design: ProductionDesign?
)

private fun DesignInfo.phrase() = if (source == DesignSource.STANDARD) "the standard design $name" else "the design $name"

private fun sentenceEnding(sentence: String): String = sentence.trimEnd().let { if (it.isNotEmpty() && it.last() in ".!?") it else "$it." }

private fun fallbackMessage(reason: FallbackReason, providerSentence: String?, phrase: String): String = when (reason) {
    FallbackReason.UNAVAILABLE -> "The model did not design these creatives because Gemini is not set up for designs. The creatives use $phrase."
    FallbackReason.LEGAL_REQUIRED -> "The model cannot design creatives while the legal line is marked required. The creatives use $phrase."
    FallbackReason.LIMIT ->
        "No design was made because $MAX_MADE_LAYOUTS made designs are stored, and none can be removed to make room: every one of them is used by a campaign, belongs to a job that is still running, " +
            "or cannot be read. The creatives use $phrase."
    FallbackReason.KEY_IN_BRIEF -> "Nothing was sent to the model because the brief holds the provider key. Remove it from the brief. The creatives use $phrase."
    FallbackReason.NONE_PASSED -> "None of the model's designs passed the checks. The creatives use $phrase."
    FallbackReason.CALLS_FAILED -> "The model could not be asked: ${sentenceEnding(providerSentence ?: "No answer came back.")} The creatives use $phrase."
    FallbackReason.TIME_LIMIT -> "${sentenceEnding(providerSentence ?: "No design by the model passed the checks in time.")} The creatives use $phrase."
    FallbackReason.CHANGED -> "The campaign's design or its new designs changed while the model was designing, so none was used. The creatives use $phrase."
}

/** The design [id] as a person sees it for a campaign of [brandId], or a stand-in that says it is not there. */
private fun StudioApp.labelOf(brandId: String, id: String): DesignInfo =
    describeDesign(brandId, id) ?: DesignInfo(id, DesignSource.MISSING, "A design", "", problem = "There is no such design.")

private fun LayoutSource.asDesignSource() = if (this == LayoutSource.MODEL) DesignSource.MODEL else DesignSource.FILE

/**
 * The design [id] as the API describes it for a campaign of [brandId]: a standard design, or a made one of that brand
 * (one that cannot be read is described with its problem). Null for an id that names no design, and for a made design
 * that is not there or is another brand's: no answer says that it exists elsewhere.
 */
fun StudioApp.describeDesign(brandId: String, id: String): DesignInfo? {
    builtInTemplate(id)?.let { return DesignInfo(id, DesignSource.STANDARD, it.name, it.description) }
    if (!isMadeLayoutId(id)) return null
    return when (val found = layouts.lookup(id)) {
        LayoutLookup.Missing -> null
        is LayoutLookup.Unreadable -> {
            val layout = found.layout
            if (layout != null && layout.provenance.brandId != brandId) return null
            // Nothing is repeated whole from a file that cannot be used: its words are cut short.
            DesignInfo(
                id,
                layout?.source?.asDesignSource() ?: DesignSource.FILE,
                found.name ?: "A design",
                layout?.let { shortText(it.idea, MAX_SHOWN_IDEA) }.orEmpty(),
                layout?.status,
                layout?.provenance?.provider?.let { shortText(it, MAX_SHOWN_WORD) },
                layout?.provenance?.model?.let { shortText(it, MAX_SHOWN_WORD) },
                layout?.provenance?.createdAt?.let { shortText(it, MAX_SHOWN_WORD) },
                problem = found.problem
            )
        }
        is LayoutLookup.Found -> {
            val layout = found.layout
            if (layout.provenance.brandId != brandId) return null
            val family = found.accepted.plan.type.name.lowercase()
            DesignInfo(
                id,
                layout.source.asDesignSource(),
                found.accepted.plan.name,
                found.accepted.plan.idea,
                layout.status,
                layout.provenance.provider,
                layout.provenance.model,
                layout.provenance.createdAt,
                layout.provenance.jobId,
                layout.provenance.direction,
                family,
                builtInTemplate(family)?.name
            )
        }
    }
}

/**
 * GET .../design: who designs [c], whether the model could be asked now, what the next production would do and what the
 * last one did.
 */
internal fun StudioApp.campaignDesign(c: Campaign): CampaignDesignView {
    val model = layoutModelId(this)
    val step = designStepFor(c, DesignChoice.AUTO)
    val next = when (step) {
        DesignStep.Standard -> NextDesign.STANDARD
        DesignStep.Keep -> NextDesign.KEEP
        is DesignStep.Fallback -> NextDesign.FALLBACK
        is DesignStep.Ask -> NextDesign.DESIGN
    }
    return CampaignDesignView(
        c.id, c.designMode, c.designDirection, writerAvailable = model != null, writerModel = model,
        unavailableNote = if (model == null) layoutUnavailableNote(this) else null, legalRequired = marksLegalRequired(c),
        next = next, nextReason = (step as? DesignStep.Fallback)?.reason, current = labelOf(c.brandId, c.templateId), lastProduction = lastProductionDesign(c.id)
    )
}

/** The newest production of [campaignId] that succeeded and whose result has a design block. */
private fun StudioApp.lastProductionDesign(campaignId: String): LastProductionDesign? =
    jobRunner.forCampaign(campaignId).filter { it.kind == JobKind.PRODUCE && it.status == JobStatus.SUCCEEDED }.firstNotNullOfOrNull { job ->
        val block = job.result?.get("design") ?: return@firstNotNullOfOrNull null
        try {
            LastProductionDesign(
                job.id,
                job.finishedAt,
                studioJson.decodeFromJsonElement(ProductionDesign.serializer(), block)
            )
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

/**
 * The design stage of a production of [c], which runs before the pipeline's creatives in the production's own job [ctx]
 * (for [DesignStep.Ask], after its pictures: [photographs] are the ones it generated or found, by product id).
 * [template] is the one the production was checked with: the campaign's own for [DesignStep.Standard] and
 * [DesignStep.Keep], the fallback's for the others. A standard campaign and a kept design emit nothing (a kept one adds
 * its block to the result). [writer] is set for [DesignStep.Ask] only. A fallback never fails the job.
 */
internal suspend fun StudioApp.runDesignStage(
    ctx: JobContext,
    c: Campaign,
    step: DesignStep,
    template: Template,
    writer: LayoutWriter?,
    photographs: Map<String, String> = emptyMap(),
    locator: SubjectLocator? = null,
    looker: DesignLooker? = null
): DesignRun = when (step) {
    DesignStep.Standard -> DesignRun(c, template, null)
    DesignStep.Keep -> {
        val info = withContext(Dispatchers.IO) { labelOf(c.brandId, c.templateId) }
        DesignRun(c, template, ProductionDesign(DesignOutcome.KEPT, c.templateId, info.name, info.source))
    }
    is DesignStep.Fallback -> {
        started(ctx, null)
        step.unusable?.let { unusable(ctx, c, it) }
        fallBack(ctx, c, step.fallbackId, template, step.reason, null, step.note, emptyList())
    }
    is DesignStep.Ask -> {
        try {
            started(ctx, writer)
            step.unusable?.let { unusable(ctx, c, it) }
            ask(
                ctx,
                c,
                step,
                template,
                checkNotNull(writer) { "a design is asked for with no writer" },
                photographs,
                locator,
                looker
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: JobFailure) {
            throw e
        } catch (e: Exception) {
            // The standard design was available all along: an exception the stage does not know is no reason to build
            // nothing. Only its class and its stack are logged, never its message, which may hold what a request or a
            // file said.
            serverLog.error(
                "The design stage stopped with an unexpected {}; the creatives use the standard design.\n  at {}",
                e.javaClass.name,
                e.stackTrace.take(LOGGED_FRAMES).joinToString("\n  at ")
            )
            fallBack(
                ctx,
                c,
                step.fallbackId,
                template,
                FallbackReason.CALLS_FAILED,
                STAGE_FAILED_SENTENCE,
                null,
                emptyList()
            )
        }
    }
}

private fun started(ctx: JobContext, writer: LayoutWriter?) = ctx.emit(
    "stageStarted", "Designing the creatives from the brief and the brand kit.", "design",
    buildJsonObject {
        put("count", DESIGNS_ASKED)
        writer?.let { put("provider", it.id); put("model", it.model) }
    }
)

private fun unusable(ctx: JobContext, c: Campaign, sentence: String) =
    ctx.emit(
        "warning",
        sentence,
        "design",
        buildJsonObject { put("reason", "unusable"); put("templateId", c.templateId) }
    )

private suspend fun StudioApp.ask(
    ctx: JobContext,
    c: Campaign,
    step: DesignStep.Ask,
    template: Template,
    writer: LayoutWriter,
    photographs: Map<String, String>,
    locator: SubjectLocator?,
    looker: DesignLooker?
): DesignRun {
    val context = layoutContext(c.id, photographs)
    // Told once for the job, before the key check: the check builds the requests of this round, and the candidates are
    // made in it.
    val round = designRound(c.id, ctx.jobId)
    if (briefHoldsKey(context, step.direction, round)) return fallBack(
        ctx,
        c,
        step.fallbackId,
        template,
        FallbackReason.KEY_IN_BRIEF,
        null,
        null,
        emptyList()
    )
    val asked = layoutDesign.askForProduction(
        ctx,
        context,
        writer,
        locator,
        looker,
        step.direction,
        round,
        builtInTemplate(step.fallbackId)
    )
    ctx.ensureActive()
    val candidates = asked.saved.sortedBy { it.index }.map { it.layoutId }
    for (design in chooseDesign(asked.saved)) {
        when (val adopted = layoutLibrary.adoptForCampaign(c.id, design.layoutId, c.templateId)) {
            is AdoptResult.Adopted -> {
                // Outside the locks: the campaign's creatives follow its design (Propagation).
                hooks.campaignSaved(adopted.before, adopted.after)
                return made(ctx, c, adopted.after, design, asked.saved.size, asked.stopped, candidates, writer)
            }
            is AdoptResult.CampaignChanged -> {
                val current = adopted.current
                // The legal line was marked required while the model was designing: the design is the same, and the
                // reason is the line's.
                val legal = current.templateId == c.templateId && current.designMode == DesignMode.AI && marksLegalRequired(current)
                return changed(ctx, c, current, step.fallbackId, template, if (legal) FallbackReason.LEGAL_REQUIRED else FallbackReason.CHANGED, candidates)
            }
            AdoptResult.LayoutGone -> {}
        }
    }
    if (asked.saved.isNotEmpty()) {
        val current = campaigns.require(c.id)
        // Every design that passed is gone, and the campaign is as it was asked: its own design may be the one that
        // cannot be used, and the fallback replaces it.
        if (current.templateId == c.templateId) return fallBack(
            ctx,
            c,
            step.fallbackId,
            template,
            FallbackReason.CHANGED,
            null,
            null,
            candidates
        )
        return changed(ctx, c, current, step.fallbackId, template, FallbackReason.CHANGED, candidates)
    }
    return provenFallBack(
        ctx,
        c,
        step,
        template,
        context,
        checkNotNull(asked.reason) { "no design was saved and no reason was given" },
        asked.sentence,
        candidates
    )
}

/**
 * No design by the model passed, so the creatives use a standard design, and one that has been proved on this campaign:
 * the campaign's own ([DesignStep.Ask.fallbackId]) when it passes the proof at every size, else the first of the
 * others, in catalog order, that does, and the message says which and why. When none passes, or when the design to
 * fall back to is a made one (it was proved when it was adopted), the creatives use the campaign's own design as they
 * always did. A creative follows the campaign's stored design, so another standard design that is used becomes the
 * campaign's design, as a standard design that replaces one that cannot be used does.
 */
private suspend fun StudioApp.provenFallBack(
    ctx: JobContext,
    c: Campaign,
    step: DesignStep.Ask,
    template: Template,
    context: LayoutContext,
    reason: FallbackReason,
    providerSentence: String?,
    candidates: List<String>
): DesignRun {
    val own = step.fallbackId
    if (builtInTemplate(own) == null) return fallBack(ctx, c, own, template, reason, providerSentence, null, candidates)
    val failed = mutableListOf<Pair<String, String>>()
    for (standard in listOf(own) + builtInTemplates().map { it.id }.filter { it != own }) {
        ctx.ensureActive()
        val tried = checkNotNull(builtInTemplate(standard)) { "a standard design of the catalog" }
        val proof = try {
            layoutDesign.standardProver(tried, context.proof)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Only the kind of failure is logged: the message of an unexpected exception may hold what a file or a
            // request said.
            serverLog.error(
                "The proof of the standard design {} stopped with an unexpected {}.",
                standard,
                e.javaClass.name
            )
            null
        }
        if (proof?.passed == true) return fallBack(ctx, c, standard, tried, reason, providerSentence, null, candidates, provedSentence(own, standard, failed))
        failed += standard to redactSecrets(proof?.problems?.firstOrNull() ?: "the proof could not be run", secretValues())
    }
    return fallBack(
        ctx,
        c,
        own,
        template,
        reason,
        providerSentence,
        null,
        candidates,
        provedSentence(own, null, failed)
    )
}

/**
 * What a fallback says of the proof of the standard designs: nothing when the campaign's own design [own] passed; which
 * design is used, and why the ones before it were not,
 * when [used] is another; and that none passed when [used] is null.
 */
private fun provedSentence(own: String, used: String?, failed: List<Pair<String, String>>): String? {
    if (used == own) return null
    fun named(id: String) = builtInTemplate(id)?.name ?: id
    val reasons = failed.joinToString("; ") { (id, problem) -> "${named(id)}: ${shortText(problem, MAX_PROVED_PROBLEM)}" }
    return if (used == null) "No standard design passes the checks at every size for this campaign, so the studio kept the campaign's own ($reasons)."
    else "The standard designs were proved on this campaign in turn; those that failed are $reasons. The studio uses the first that passes at every size, ${named(used)}, and the campaign's design is now it."
}

/** The most characters of one design's first problem in the sentence that says why it was not used. */
private const val MAX_PROVED_PROBLEM = 120

private suspend fun StudioApp.made(
    ctx: JobContext,
    c: Campaign,
    after: Campaign,
    design: SavedDesign,
    passed: Int,
    stopped: Int,
    candidates: List<String>,
    writer: LayoutWriter
): DesignRun {
    val provider = writer.id.replaceFirstChar { it.uppercase() }
    val message = if (passed > 1) {
        "The creatives use ${design.name}, the design by $provider that leaves out and squeezes the least of the $passed that passed."
    } else if (stopped > 0) {
        "The creatives use ${design.name}, the first design by $provider that passed the checks."
    } else {
        "The creatives use ${design.name}, the one design by $provider that passed the checks."
    }
    ctx.emit(
        "stageFinished", message, "design",
        buildJsonObject {
            put("outcome", "made"); put("templateId", design.layoutId); put("name", design.name); put(
                "index",
                design.index
            )
            put("candidates", JsonArray(candidates.map { JsonPrimitive(it) })); put("provider", writer.id); put(
                "model",
                writer.model
            )
            put("dropped", design.dropped); put("squeezed", design.squeezed)
        }
    )
    return DesignRun(
        c.copy(templateId = design.layoutId), withContext(Dispatchers.IO) { templateChosenFor(after, design.layoutId) },
        ProductionDesign(DesignOutcome.MADE, design.layoutId, design.name, DesignSource.MODEL, candidates, design.index)
    )
}

/**
 * The campaign was changed while the model was designing: nothing is adopted, and the creatives use the design it has
 * now, or [fallbackId] (built with [template]) when the design it has now cannot be used. A fallback never fails the
 * job.
 */
private suspend fun StudioApp.changed(
    ctx: JobContext,
    c: Campaign,
    current: Campaign,
    fallbackId: String,
    template: Template,
    reason: FallbackReason,
    candidates: List<String>
): DesignRun {
    val own = try {
        withContext(Dispatchers.IO) { templateChosenFor(current, current.templateId) }
    } catch (_: ApiException) {
        null
    }
    return if (own != null) fallBack(ctx, c, current.templateId, own, reason, null, null, candidates) else fallBack(ctx, c, fallbackId, template, reason, null, null, candidates)
}

/**
 * The creatives use [usedId] and the result says why no design was made. A made design of the campaign that can no
 * longer be used ([usedId] is not its template) is replaced by [usedId] in the campaign itself, so that what is stored
 * is what is built; so is a standard design that was chosen because the campaign's own failed the proof ([proved] says
 * why, and is added to the message).
 */
private suspend fun StudioApp.fallBack(
    ctx: JobContext,
    c: Campaign,
    usedId: String,
    template: Template,
    reason: FallbackReason,
    providerSentence: String?,
    note: String?,
    candidates: List<String>,
    proved: String? = null
): DesignRun {
    val info = withContext(Dispatchers.IO) { labelOf(c.brandId, usedId) }
    val message = fallbackMessage(reason, providerSentence, info.phrase()) + (proved?.let { " $it" } ?: "")
    ctx.emit(
        "warning", message, "design",
        buildJsonObject { put("reason", reasonName(reason)); put("templateId", usedId); note?.let { put("note", it) } }
    )
    if (usedId != c.templateId && (isMadeLayoutId(c.templateId) || proved != null)) replaceDesign(c, usedId)
    ctx.emit(
        "stageFinished", "The creatives use ${info.phrase()}.", "design",
        buildJsonObject {
            put("outcome", "fallback"); put("reason", reasonName(reason)); put("templateId", usedId); put(
                "name",
                info.name
            )
            put("candidates", JsonArray(candidates.map { JsonPrimitive(it) }))
        }
    )
    return DesignRun(
        c.copy(templateId = usedId),
        template,
        ProductionDesign(DesignOutcome.FALLBACK, usedId, info.name, info.source, candidates, null, reason, message)
    )
}

/** The wire name of [reason], which the serializer holds. */
private fun reasonName(reason: FallbackReason): String = studioJson
    .encodeToJsonElement(FallbackReason.serializer(), reason)
    .let { (it as JsonPrimitive).content }

/**
 * Writes [standardId] as the design of [c] when its made design is still the one that cannot be used, under the
 * campaign's lock, and tells the hook outside it.
 */
private suspend fun StudioApp.replaceDesign(c: Campaign, standardId: String) {
    val changed = workspace.withCampaignLock(c.id) {
        val current = campaigns.require(c.id)
        if (current.templateId != c.templateId) return@withCampaignLock null
        val next = current.copy(templateId = standardId, revision = current.revision + 1, updatedAt = nowIso())
        campaigns.write(next)
        current to next
    }
    changed?.let { (before, after) -> hooks.campaignSaved(before, after) }
}
