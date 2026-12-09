package io.github.clacy44.creative.studio.design.library

import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.brand.store.BrandStore
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.design.layout.createdInstant
import io.github.clacy44.creative.studio.design.model.LayoutStatus
import io.github.clacy44.creative.studio.design.model.MadeLayoutView
import io.github.clacy44.creative.studio.design.model.ReusableLayoutView
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.design.store.LayoutStore
import io.github.clacy44.creative.studio.design.store.isMadeLayoutId

/** The sentence for a design that already belongs to the brand of the campaign it is being taken into. */
internal const val ALREADY_AVAILABLE_SENTENCE = "This design is already available to this brand."

/**
 * A made design that passed is offered again to campaigns of the brand it was made for
 * ([LayoutLibrary.acceptedTemplates]). This is the way into another brand: the accepted designs of the other brands are
 * listed ([list]), and a person may take one into a campaign ([take]), which puts its plan through the path an imported
 * plan takes for that campaign ([LayoutLibrary.importPlan]: the key check, the written rules, and the proof against the
 * campaign's own words, fonts, languages and sizes) and stores the result as a new accepted design of the campaign's
 * brand. Nothing here asks a provider, and nothing here runs unless a person asks.
 */
class LayoutReuse(
    private val campaigns: CampaignStore,
    private val layouts: LayoutStore,
    private val brands: BrandStore,
    private val library: LayoutLibrary
) {

    /**
     * GET .../layouts/reusable: the accepted made designs of the brands other than [campaignId]'s, newest first, with
     * what the page needs to pick one (nothing of the plan beyond its name and its idea). A design that cannot be read
     * now is not listed. 404 for a campaign that does not exist.
     */
    fun list(campaignId: String): List<ReusableLayoutView> {
        val brandId = campaigns.require(campaignId).brandId
        val brandNames = HashMap<String, String>()

        return layouts.ids()
            .mapNotNull { id ->
                (layouts.lookup(id) as? LayoutLookup.Found)
                    ?.takeIf { it.layout.status == LayoutStatus.ACCEPTED && it.layout.provenance.brandId != brandId }
            }
            .sortedWith(
                compareByDescending<LayoutLookup.Found> { createdInstant(it.layout.provenance.createdAt) }
                    .thenBy { it.layout.id }
            )
            .map { found ->
                val madeFor = found.layout.provenance.brandId

                ReusableLayoutView(
                    id = found.layout.id,
                    name = found.accepted.plan.name,
                    idea = found.accepted.plan.idea,
                    brandName = brandNames.getOrPut(madeFor) { brands.readBrand(madeFor)?.name ?: madeFor },
                    createdAt = found.layout.provenance.createdAt,
                    provider = found.layout.provenance.provider,
                    model = found.layout.provenance.model
                )
            }
    }

    /**
     * POST .../layouts/from/{layoutId}: the accepted design [layoutId] of another brand, taken into [campaignId] as a
     * new accepted design of its brand. 404 for a campaign that does not exist and for an id that is not an accepted
     * made design that can be read; 409 conflict when the design is made for the campaign's own brand; 422
     * layout_refused with the proof's sentences when the plan does not fit this campaign; 409 layout_limit when no
     * stored design can be removed to make room.
     */
    suspend fun take(campaignId: String, layoutId: String): MadeLayoutView {
        val brandId = campaigns.require(campaignId).brandId
        val looked = if (isMadeLayoutId(layoutId)) layouts.lookup(layoutId) as? LayoutLookup.Found else null
        val found = looked
            ?.takeIf { it.layout.status == LayoutStatus.ACCEPTED }
            ?: throw notFound("There is no such design.")

        if (found.layout.provenance.brandId == brandId)
            throw conflict("conflict", ALREADY_AVAILABLE_SENTENCE)

        return library.importPlan(campaignId, found.layout.plan, found.layout)
    }
}
