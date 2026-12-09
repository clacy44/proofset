package io.github.clacy44.creative.studio.design

import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.store.CampaignViews
import io.github.clacy44.creative.studio.design.library.MAX_SHOWN_IDEA
import io.github.clacy44.creative.studio.design.library.MAX_SHOWN_WORD
import io.github.clacy44.creative.studio.design.model.CampaignDesignView
import io.github.clacy44.creative.studio.design.model.DesignInfo
import io.github.clacy44.creative.studio.design.model.DesignSource
import io.github.clacy44.creative.studio.design.model.FallbackReason
import io.github.clacy44.creative.studio.design.model.LastProductionDesign
import io.github.clacy44.creative.studio.design.model.LayoutSource
import io.github.clacy44.creative.studio.design.model.NextDesign
import io.github.clacy44.creative.studio.design.model.ProductionDesign
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.design.store.LayoutStore
import io.github.clacy44.creative.studio.design.store.MAX_MADE_LAYOUTS
import io.github.clacy44.creative.studio.design.store.isMadeLayoutId
import io.github.clacy44.creative.studio.design.store.shortText
import io.github.clacy44.creative.studio.job.JobRunner
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.keys.ProviderService
import io.github.clacy44.creative.studio.studioJson
import kotlinx.serialization.SerializationException

internal fun DesignInfo.phrase() =
    if (source == DesignSource.STANDARD) "the standard design $name" else "the design $name"

private fun sentenceEnding(sentence: String): String = sentence.trimEnd().let {
    if (it.isNotEmpty() && it.last() in ".!?") it else "$it."
}

internal fun fallbackMessage(
    reason: FallbackReason,
    providerSentence: String?,
    phrase: String
): String = when (reason) {
    FallbackReason.UNAVAILABLE ->
        "The model did not design these creatives because Gemini is not set up for designs. " +
            "The creatives use $phrase."
    FallbackReason.LEGAL_REQUIRED ->
        "The model cannot design creatives while the legal line is marked required. The creatives use $phrase."
    FallbackReason.LIMIT ->
        "No design was made because $MAX_MADE_LAYOUTS made designs are stored, and none can be removed to make room: " +
            "every one of them is used by a campaign, belongs to a job that is still running, " +
            "or cannot be read. The creatives use $phrase."
    FallbackReason.KEY_IN_BRIEF ->
        "Nothing was sent to the model because the brief holds the provider key. Remove it from the brief. " +
            "The creatives use $phrase."
    FallbackReason.NONE_PASSED -> "None of the model's designs passed the checks. The creatives use $phrase."
    FallbackReason.CALLS_FAILED ->
        "The model could not be asked: ${sentenceEnding(providerSentence ?: "No answer came back.")} " +
            "The creatives use $phrase."
    FallbackReason.TIME_LIMIT ->
        "${sentenceEnding(providerSentence ?: "No design by the model passed the checks in time.")} " +
            "The creatives use $phrase."
    FallbackReason.CHANGED ->
        "The campaign's design or its new designs changed while the model was designing, so none was used. " +
            "The creatives use $phrase."
}

private fun LayoutSource.asDesignSource() = if (this == LayoutSource.MODEL) DesignSource.MODEL else DesignSource.FILE

/** Describes the designs for the API: one design, the design of a campaign, and what its last production used. */
internal class DesignDescriptions(
    private val layouts: LayoutStore,
    private val jobRunner: JobRunner,
    private val designSteps: DesignSteps,
    private val campaignViews: CampaignViews,
    private val providerService: ProviderService
) {
    /** The design [id] as a person sees it for a campaign of [brandId], or a stand-in that says it is not there. */
    fun labelOf(brandId: String, id: String): DesignInfo = describeDesign(brandId, id) ?: DesignInfo(
        templateId = id,
        source = DesignSource.MISSING,
        name = "A design",
        idea = "",
        problem = "There is no such design."
    )

    /**
     * The design [id] as the API describes it for a campaign of [brandId]: a standard design, or a made one of that
     * brand (one that cannot be read is described with its problem). Null for an id that names no design, and for a
     * made design that is not there or is another brand's: no answer says that it exists elsewhere.
     */
    fun describeDesign(brandId: String, id: String): DesignInfo? {
        builtInTemplate(id)?.let {
            return DesignInfo(templateId = id, source = DesignSource.STANDARD, name = it.name, idea = it.description)
        }
        if (!isMadeLayoutId(id)) return null

        return when (val found = layouts.lookup(id)) {
            LayoutLookup.Missing -> null
            is LayoutLookup.Unreadable -> {
                val layout = found.layout
                if (layout != null && layout.provenance.brandId != brandId) return null

                // Nothing is repeated whole from a file that cannot be used: its words are cut short.
                DesignInfo(
                    templateId = id,
                    source = layout?.source?.asDesignSource() ?: DesignSource.FILE,
                    name = found.name ?: "A design",
                    idea = layout?.let { shortText(it.idea, MAX_SHOWN_IDEA) }.orEmpty(),
                    status = layout?.status,
                    provider = layout?.provenance?.provider?.let { shortText(it, MAX_SHOWN_WORD) },
                    model = layout?.provenance?.model?.let { shortText(it, MAX_SHOWN_WORD) },
                    createdAt = layout?.provenance?.createdAt?.let { shortText(it, MAX_SHOWN_WORD) },
                    problem = found.problem
                )
            }
            is LayoutLookup.Found -> {
                val layout = found.layout
                if (layout.provenance.brandId != brandId) return null

                val family = found.accepted.plan.type.name.lowercase()
                DesignInfo(
                    templateId = id,
                    source = layout.source.asDesignSource(),
                    name = found.accepted.plan.name,
                    idea = found.accepted.plan.idea,
                    status = layout.status,
                    provider = layout.provenance.provider,
                    model = layout.provenance.model,
                    createdAt = layout.provenance.createdAt,
                    jobId = layout.provenance.jobId,
                    direction = layout.provenance.direction,
                    family = family,
                    familyName = builtInTemplate(family)?.name
                )
            }
        }
    }

    /**
     * GET .../design: who designs [campaign], whether the model could be asked now, what the next production would do
     * and what the last one did.
     */
    fun campaignDesign(campaign: Campaign): CampaignDesignView {
        val model = providerService.layoutModelId()
        val step = designSteps.designStepFor(campaign, DesignChoice.AUTO)
        val next = when (step) {
            DesignStep.Standard -> NextDesign.STANDARD
            DesignStep.Keep -> NextDesign.KEEP
            is DesignStep.Fallback -> NextDesign.FALLBACK
            is DesignStep.Ask -> NextDesign.DESIGN
        }

        return CampaignDesignView(
            campaignId = campaign.id,
            mode = campaign.designMode,
            direction = campaign.designDirection,
            writerAvailable = model != null,
            writerModel = model,
            unavailableNote = if (model == null) providerService.layoutUnavailableNote() else null,
            legalRequired = campaignViews.marksLegalRequired(campaign),
            next = next,
            nextReason = (step as? DesignStep.Fallback)?.reason,
            current = labelOf(campaign.brandId, campaign.templateId),
            lastProduction = lastProductionDesign(campaign.id)
        )
    }

    /** The newest production of [campaignId] that succeeded and whose result has a design block. */
    private fun lastProductionDesign(campaignId: String): LastProductionDesign? = jobRunner
        .forCampaign(campaignId)
        .filter { it.kind == JobKind.PRODUCE && it.status == JobStatus.SUCCEEDED }
        .firstNotNullOfOrNull { job ->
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
}
