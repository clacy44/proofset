package io.github.clacy44.creative.studio.design.library

import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.store.CampaignViews
import io.github.clacy44.creative.studio.design.model.LayoutStatus
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.design.store.LayoutStore
import io.github.clacy44.creative.studio.design.store.MAX_MADE_LAYOUTS
import io.github.clacy44.creative.studio.design.store.isMadeLayoutId
import io.github.clacy44.creative.studio.workspace.CampaignLocks
import io.ktor.http.HttpStatusCode

/**
 * The sentence for the folder that holds the most layouts it may when none of them can be removed to make room
 * (LayoutRoom.kt): the new design is refused only then, and these are the reasons a design is kept.
 */
internal const val LAYOUT_LIMIT_SENTENCE =
    "$MAX_MADE_LAYOUTS made layouts are stored, " +
        "and none can be removed to make room: " +
        "every one of them is used by a campaign, " +
        "belongs to a job that is still running, or cannot be read. " +
        "Choose other layouts for those campaigns, " +
        "or wait for those jobs to finish."

/**
 * The sentence for taking a design when the one design that could be removed to make room is the design being taken.
 */
internal const val ONLY_SOURCE_COULD_GO_SENTENCE =
    "The only made design that could be removed to make room is the one being taken."

private fun noTemplate(id: String) = badRequest("There is no template \"$id\".")

/**
 * What a person is told when a made layout is named for a campaign whose legal line is marked required (a made layout
 * is not proved for that).
 */
const val LAYOUT_LEGAL_REQUIRED_SENTENCE =
    "This layout cannot be used while the legal line is marked required. " +
        "Choose one of the standard designs that come with the studio, " +
        "or mark the legal line as not required."

/** 422 legal_required with [LAYOUT_LEGAL_REQUIRED_SENTENCE]. */
private fun legalRequiredLayout() = ApiException(
    HttpStatusCode.UnprocessableEntity,
    "legal_required",
    LAYOUT_LEGAL_REQUIRED_SENTENCE
)

/**
 * Runs [block] holding [LAYOUTS_LOCK] when [templateId] is a made layout's, and as it is otherwise. The caller already
 * holds the campaign's lock: the order is the campaign's lock, then this one (a reject or a delete takes this one
 * only), so that a layout cannot be rejected or deleted between the check that it is accepted and the write of a
 * campaign or a creative that names it.
 */
suspend fun <T> CampaignLocks.withLayoutChoice(templateId: String?, block: suspend () -> T): T =
    if (templateId != null && isMadeLayoutId(templateId)) withCampaignLock(LAYOUTS_LOCK) { block() } else block()

/** The template for a layout id: a standard design or a made layout, with the refusals a person is owed. */
class LayoutChoice(
    private val layouts: LayoutStore,
    private val campaignViews: CampaignViews
) {

    /**
     * The template for [id] for a campaign of [brandId]: one of the standard designs that ship, or a made layout of
     * that brand. A made layout of another brand is no template at all, the same 400 as an id that names nothing, so
     * that nothing says it exists elsewhere. A made layout is looked up afresh (its plan decoded, checked and compiled
     * again, and kept while its file is unchanged), so a file edited by hand is judged by the same rules as an answer.
     * 400 for an id that names nothing or a rejected layout; 409 not_accepted for a candidate unless [allowCandidate]
     * (a preview may show one); 422 for a file that can no longer be read.
     */
    fun templateFor(id: String, brandId: String, allowCandidate: Boolean = false): Template {
        builtInTemplate(id)?.let { return it }

        return when (val found = layouts.lookup(id)) {
            LayoutLookup.Missing -> throw noTemplate(id)
            is LayoutLookup.Unreadable -> {
                val otherBrand = found.layout != null && found.layout.provenance.brandId != brandId
                throw if (otherBrand) noTemplate(id) else unreadable(found)
            }
            is LayoutLookup.Found -> if (found.layout.provenance.brandId != brandId) {
                throw noTemplate(id)
            } else {
                when (found.layout.status) {
                    LayoutStatus.ACCEPTED -> found.accepted.template
                    LayoutStatus.CANDIDATE -> if (allowCandidate) {
                        found.accepted.template
                    } else {
                        throw conflict("not_accepted", "Use this layout first.")
                    }
                    LayoutStatus.REJECTED -> throw noTemplate(id)
                }
            }
        }
    }

    /**
     * [templateFor] for a layout that a person names for [campaign] (a rebuild, a preview, a production): the same
     * refusals first, so that a made layout of another brand is none, and then 422 legal_required for a made layout
     * when [campaign] marks the legal line required. Nothing is built before this answers.
     */
    fun templateChosenFor(campaign: Campaign, id: String, allowCandidate: Boolean = false): Template {
        val template = templateFor(id, campaign.brandId, allowCandidate)

        if (isMadeLayoutId(id) && campaignViews.marksLegalRequired(campaign))
            throw legalRequiredLayout()

        return template
    }
}
