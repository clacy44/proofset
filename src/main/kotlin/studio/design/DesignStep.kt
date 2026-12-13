package io.github.clacy44.creative.studio.design

import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.plan.concept.SystemSpec
import io.github.clacy44.creative.pipeline.template.plan.concept.conceptsFor
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.prompt.planUserPrompt
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.brand.store.BrandStore
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.DesignMode
import io.github.clacy44.creative.studio.campaign.store.CampaignViews
import io.github.clacy44.creative.studio.design.layout.DirectionFault
import io.github.clacy44.creative.studio.design.layout.LayoutContext
import io.github.clacy44.creative.studio.design.layout.MAX_DIRECTION_LENGTH
import io.github.clacy44.creative.studio.design.layout.MAX_LAYOUT_COUNT
import io.github.clacy44.creative.studio.design.layout.directionFault
import io.github.clacy44.creative.studio.design.library.LayoutChoice
import io.github.clacy44.creative.studio.design.library.LayoutLibrary
import io.github.clacy44.creative.studio.design.model.FallbackReason
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.design.store.LayoutStore
import io.github.clacy44.creative.studio.design.store.isMadeLayoutId
import io.github.clacy44.creative.studio.keys.ProviderService
import io.github.clacy44.creative.studio.keys.redactConfigured
import kotlin.math.roundToLong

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

/**
 * The design the model made and the proof's own counts of what it left out and squeezed, as the stage saved it, with
 * the same counts for the campaign's own words alone ([campaignDropped], [campaignSqueezed]: what the person will see)
 * and the richness of the design: [richness], the [standard] of its plan type and the [gain] over it, which is what
 * [chooseDesign] reads. [measured] is false when the richness could not be measured (or was not to be, in a job that
 * was cancelled): the numbers are then nothing, and [chooseDesign] puts the design after the measured ones. [alikeEarlier]
 * is true for a design that looks like one already made for the campaign although it was asked once not to: [chooseDesign] puts it after the designs that do not.
 * [arrangementNote] is the one true sentence for the design's card when the stage found its arrangement the same as another
 * design's at many sizes and did what it may about it (see [arrangementNoteOf]), and null when it found no such likeness.
 */
internal class SavedDesign(
    val layoutId: String,
    val index: Int,
    val name: String,
    val dropped: Int,
    val squeezed: Int,
    val campaignDropped: Int,
    val campaignSqueezed: Int,
    val richness: Double,
    val standard: Double,
    val gain: Double,
    val measured: Boolean,
    val alikeEarlier: Boolean,
    val arrangementNote: String? = null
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

/** How many items of the campaign's own words a design may leave out beyond the design that leaves out the fewest. */
internal const val MAX_DROPPED_SLACK = 2

/** The difference of two gains that is more than the noise of the richness measure. */
internal const val RICHNESS_STEP = 0.05

private const val MILLIS = 1000.0

/**
 * The order the saved designs are tried in. The designs that leave out at most [MAX_DROPPED_SLACK] items of the
 * campaign's own words more than the one that leaves out the fewest come first, the designs that do not look like one
 * made earlier for the campaign ([SavedDesign.alikeEarlier]) before the ones that do, the measured ones before the ones
 * whose richness was not measured, richest first by the gain over the standard design of their plan type (gains in the
 * same step of [RICHNESS_STEP], counted in thousandths, are a tie), then the fewest left out, then the fewest squeezed,
 * then the lowest candidate number. A design that leaves out more is never preferred for being richer: the others
 * follow, the fewest left out first, then the fewest squeezed, then the richest, then the lowest number. With a
 * density [band] (a range of gains) the closest gain to the band comes first among the first group, and a gain inside
 * the band is closest.
 */
internal fun chooseDesign(
    saved: List<SavedDesign>,
    band: ClosedFloatingPointRange<Double>? = null
): List<SavedDesign> {
    val least = saved.minOfOrNull { it.campaignDropped } ?: return emptyList()
    val (close, rest) = saved.partition { it.campaignDropped <= least + MAX_DROPPED_SLACK }
    val byGain = compareBy<SavedDesign>(
        { it.alikeEarlier },
        { !it.measured },
        { gainRank(it.gain, band) },
        { it.campaignDropped },
        { it.campaignSqueezed },
        { it.index }
    )
    val byCompleteness = compareBy<SavedDesign>({ it.campaignDropped }, { it.campaignSqueezed })
        .thenByDescending { it.gain }
        .thenBy { it.index }

    return buildList {
        addAll(close.sortedWith(byGain))
        addAll(rest.sortedWith(byCompleteness))
    }
}

/** True when [difference] between two gains is more than one [RICHNESS_STEP], counted in thousandths like [stepsOf]. */
internal fun exceedsStep(difference: Double): Boolean = (difference * MILLIS).roundToLong() > (RICHNESS_STEP * MILLIS).roundToLong()

/** How far down the order a design with [gain] stands: richer is lower, or nearer the [band] is lower. */
private fun gainRank(gain: Double, band: ClosedFloatingPointRange<Double>?): Long = when (band) {
    null -> -stepsOf(gain)
    else -> stepsOf(distanceToBand(gain, band))
}

/** The distance of [value] from [band]: nothing inside it, else the distance to the nearer end. */
internal fun distanceToBand(value: Double, band: ClosedFloatingPointRange<Double>): Double = when {
    value < band.start -> band.start - value
    value > band.endInclusive -> value - band.endInclusive
    else -> 0.0
}

/** How many whole [RICHNESS_STEP]s [value] holds, counted in thousandths so that a gain on a step is on it. */
private fun stepsOf(value: Double): Long = (value * MILLIS).roundToLong().floorDiv((RICHNESS_STEP * MILLIS).roundToLong())

/**
 * The design the production is checked and built with before the stage has run: the fallback's for a stage that is
 * wanted, else the campaign's own.
 */
internal fun DesignStep.templateIdFor(campaign: Campaign): String = when (this) {
    is DesignStep.Fallback -> fallbackId
    is DesignStep.Ask -> fallbackId
    DesignStep.Standard, DesignStep.Keep -> campaign.templateId
}

/** The sentence for a brief that holds a configured key, which is never sent. */
internal const val BRIEF_HOLDS_KEY_SENTENCE =
    "The brief holds the provider key, so nothing can be sent to the model. Remove it from the brief."

/**
 * Decides what a production does about the design of its campaign, and the checks that come with it: the direction
 * that may be sent, the brief that may be sent, and the design that can be used.
 */
internal class DesignSteps(
    private val brands: BrandStore,
    private val layouts: LayoutStore,
    private val layoutLibrary: LayoutLibrary,
    private val layoutChoice: LayoutChoice,
    private val campaignViews: CampaignViews,
    private val providerService: ProviderService,
    private val systemSpecs: () -> List<SystemSpec>
) {

    /**
     * The 400 for a design direction of a campaign that now fails the rule it was stored under (a key configured later,
     * say): the stage would send it to the model.
     */
    fun requireUsableDirection(direction: String) {
        when (directionFault(direction, providerService.secretValues())) {
            DirectionFault.TOO_LONG -> throw badRequest("The design direction of this campaign is longer than $MAX_DIRECTION_LENGTH characters. Change it in the brief.")
            DirectionFault.NOT_ONE_LINE -> throw badRequest("The design direction of this campaign is not one line of plain text. Change it in the brief.")
            DirectionFault.HOLDS_KEY -> throw badRequest("The design direction of this campaign holds something that looks like a secret key. Change it in the brief.")
            null -> {}
        }
    }

    /**
     * True when what the model would be told of [context] and [direction] holds one of the configured keys (or a piece
     * of one): then nothing is sent. The request without a concept is checked, and so is the request of each candidate
     * in the job's [round] (designRound), with its concept and worked example, for every kind of photograph the
     * concepts depend on: those are the studio's own words, but they are sent, so a key that only one candidate's
     * request holds stops the job as well. The candidates are those of a request for the most designs and those of one
     * for [count], because the round and the number asked for together pick a concept.
     */
    fun briefHoldsKey(
        context: LayoutContext,
        direction: String?,
        round: Int,
        count: Int = MAX_LAYOUT_COUNT
    ): Boolean {
        val secrets = providerService.secretValues()
        fun holds(prompt: String) = redactConfigured(prompt, secrets) != prompt

        if (holds(planUserPrompt(context.brief(concept = null, direction = direction))))
            return true

        return (PictureKind.entries + null).any { kind ->
            setOf(MAX_LAYOUT_COUNT, count).any { asked ->
                val concepts = conceptsFor(
                    count = asked,
                    kind = kind,
                    tokens = context.proof.tokens,
                    round = round,
                    systems = systemSpecs()
                )

                concepts.withIndex().any { (i, concept) ->
                    val brief = context.brief(
                        concept = concept,
                        direction = direction,
                        revises = null,
                        others = concepts.filter { it !== concept },
                        number = i + 1,
                        of = asked
                    )

                    holds(planUserPrompt(brief))
                }
            }
        }
    }

    /**
     * What a production of [campaign] with [choice] does about its design. Pure: no writer is built and nothing is
     * written. A campaign that uses a standard design is [DesignStep.Standard] (and 409 standard_design for
     * [DesignChoice.NEW]); the picture provider of the request is never read here.
     */
    fun designStepFor(campaign: Campaign, choice: DesignChoice): DesignStep {
        if (campaign.designMode == DesignMode.STANDARD) {
            if (choice == DesignChoice.NEW)
                throw conflict("standard_design", "This campaign uses a standard design, so the model does not design it. Switch it to the model's design first.")

            return DesignStep.Standard
        }

        if (choice == DesignChoice.KEEP)
            return DesignStep.Keep

        val made = isMadeLayoutId(campaign.templateId)
        val unusable = if (made) unusableDesign(campaign) else null

        if (choice == DesignChoice.AUTO && made && unusable == null)
            return DesignStep.Keep

        val fallbackId = if (made && unusable != null) brandStandardId(campaign) else campaign.templateId

        return when {
            providerService.layoutModelId() == null -> DesignStep.Fallback(
                reason = FallbackReason.UNAVAILABLE,
                fallbackId = fallbackId,
                unusable = unusable,
                note = providerService.layoutUnavailableNote()
            )
            campaignViews.marksLegalRequired(campaign) -> DesignStep.Fallback(FallbackReason.LEGAL_REQUIRED, fallbackId, unusable)
            !layoutLibrary.hasRoom() -> DesignStep.Fallback(FallbackReason.LIMIT, fallbackId, unusable)
            else -> DesignStep.Ask(campaign.designDirection, fallbackId, unusable)
        }
    }

    /**
     * The standard design a brand's campaigns fall back to: the kit's own template when it is one of the standard
     * designs, else the first.
     */
    private fun brandStandardId(campaign: Campaign): String =
        brands.readBrand(campaign.brandId)?.template?.takeIf { builtInTemplate(it) != null } ?: DEFAULT_STANDARD_DESIGN

    /**
     * Why the made design of [campaign] cannot be used now, in a sentence, or null when it can be; nothing is written.
     */
    private fun unusableDesign(campaign: Campaign): String? {
        try {
            layoutChoice.templateChosenFor(campaign, campaign.templateId)
            return null
        } catch (_: ApiException) {
            return when (val found = layouts.lookup(campaign.templateId)) {
                LayoutLookup.Missing -> "The campaign's design is no longer there."
                is LayoutLookup.Unreadable -> {
                    val shown = found.name?.let { " \"$it\"" } ?: ""
                    "The campaign's design$shown cannot be read: ${found.problem}."
                }
                is LayoutLookup.Found -> "The campaign's design \"${found.accepted.plan.name}\" cannot be used."
            }
        }
    }
}
