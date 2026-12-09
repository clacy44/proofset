package io.github.clacy44.creative.studio.document

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioHooks
import io.github.clacy44.creative.studio.brand.model.BrandKitMeta
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import io.github.clacy44.creative.studio.campaign.store.CampaignViews
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.document.store.DocumentStore
import io.github.clacy44.creative.studio.production.briefProblems
import io.github.clacy44.creative.studio.render.StudioRenderContexts
import io.github.clacy44.creative.studio.workspace.CampaignLocks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory

/**
 * B.4, case (a): what a saved change to a campaign or a brand kit does to the documents that already exist. Wired to
 * the four hooks of [StudioApp.hooks], which the core routes call after the save and with the campaign lock released,
 * so this takes the lock itself.
 *
 * - A change to the campaign's copy, its message or translations (the headlines), a product's hero, product or
 *   backdrop, or its template rebuilds every
 *   document that has an origin, with mergeRebuild: what the user changed by hand stays, the rest follows.
 * - Formats added to a campaign that already has documents are built.
 * - A changed brand logo rebuilds the documents of every campaign of that brand (the logo's shape sets its box); any
 *   save of a kit drops its render context. So does a changed brand default button text or legal line
 *   ([brandCopyChanged]), and so does a changed palette or typography ([brandLookChanged]): a creative keeps brand
 *   colors as references and draws them in the new ones at once, but the weight of each face, the width of a button and
 *   a color chosen to stand out are written into it when it is built.
 * - Nothing is built for a new campaign, or when a brief first becomes complete: the person presses "Create creatives".
 *
 * A failure here never fails the save that caused it: layout failures are recorded on their creatives (failures.json)
 * and anything else is logged, because the change itself is already stored.
 */
class Propagation(
    private val hooks: StudioHooks,
    private val campaigns: CampaignStore,
    private val campaignViews: CampaignViews,
    private val renderContexts: StudioRenderContexts,
    private val documents: DocumentStore,
    private val documentService: DocumentService,
    private val locks: CampaignLocks
) {

    private val log = LoggerFactory.getLogger(Propagation::class.java)

    /** Wires the two hooks of [StudioApp.hooks]. */
    fun install() {
        hooks.campaignSaved = ::campaignSaved
        hooks.brandSaved = ::brandSaved
        hooks.brandCopyChanged = ::brandCopyChanged
        hooks.brandLookChanged = ::brandLookChanged
    }

    suspend fun campaignSaved(before: Campaign?, after: Campaign) {
        if (before == null)
            return

        val content = contentChanged(before, after)
        val added = after.formatIds.filter { it !in before.formatIds }.toSet()

        if (!content && added.isEmpty())
            return

        guarded("campaign ${after.id}") {
            rebuildCampaign(after.id) { campaign, have ->
                val expected = campaignViews.expectedKeys(campaign)
                expected.filter { (content && it in have) || it.formatId in added }
            }
        }
    }

    suspend fun brandSaved(before: BrandKitMeta?, after: BrandKitMeta) {
        renderContexts.invalidate(after.id)

        if (before == null || before.logoAssets == after.logoAssets)
            return

        guarded("brand ${after.id}") {
            withContext(Dispatchers.IO) { campaigns.all() }
                .filter { it.brandId == after.id }
                .forEach { campaign ->
                    rebuildCampaign(campaign.id) { current, have ->
                        campaignViews.expectedKeys(current).filter { it in have }
                    }
                }
        }
    }

    /**
     * The brand's default button text or legal line changed: the documents of every campaign of the brand are built
     * again, so a creative that has no text of its own for the slot follows the brand (mergeRebuild keeps what was
     * changed by hand, and a document that comes out the same is not written again). Whether the change takes approvals
     * away is the seal's business (adCopy is sealed), not this rebuild's.
     */
    suspend fun brandCopyChanged(brandId: String) = rebuildBrand(brandId)

    /**
     * The brand's colors or typography changed: the documents of every campaign of the brand are built again, the same
     * merge as for a changed logo or button text, so what a person changed by hand stays and a document that comes out
     * the same is not written again.
     */
    suspend fun brandLookChanged(brandId: String) = rebuildBrand(brandId)

    private suspend fun rebuildBrand(brandId: String) {
        guarded("brand $brandId") {
            withContext(Dispatchers.IO) { campaigns.all() }
                .filter { it.brandId == brandId }
                .forEach { campaign ->
                    rebuildCampaign(campaign.id) { current, have ->
                        campaignViews.expectedKeys(current).filter { it in have }
                    }
                }
        }
    }

    /** True when the words, a hero or the template changed; the headline is the brief's message in each locale. */
    private fun contentChanged(a: Campaign, b: Campaign): Boolean =
        a.copy != b.copy || a.brief.message != b.brief.message || a.brief.translations != b.brief.translations ||
            a.templateId != b.templateId || pictures(a) != pictures(b)

    /**
     * What each product shows: its photograph, its product alone and its backdrop; a product with none of them is left
     * out.
     */
    private fun pictures(campaign: Campaign) = campaign.media
        .mapValues { Triple(it.value.heroAssetId, it.value.productAssetId, it.value.backdropAssetId) }
        .filterValues { it != Triple(null, null, null) }

    /**
     * Under the campaign's lock and on the latest saved campaign: builds the keys [pick] chooses among the creatives
     * that exist (new ones are built, existing ones rebuilt). A campaign with no documents, or an incomplete brief, is
     * left alone.
     */
    private suspend fun rebuildCampaign(campaignId: String, pick: (Campaign, Set<DocKey>) -> List<DocKey>) {
        withContext(Dispatchers.Default) {
            locks.withCampaignLock(campaignId) {
                val (campaign, have) = withContext(Dispatchers.IO) {
                    val latest = campaigns.read(campaignId) ?: return@withContext null

                    if (briefProblems(latest).isNotEmpty())
                        return@withContext null

                    latest to documents.keys(campaignId).toSet()
                } ?: return@withCampaignLock

                if (have.isEmpty())
                    return@withCampaignLock

                val keys = pick(campaign, have)

                if (keys.isNotEmpty())
                    documentService.rebuildKeys(campaign, keys)
            }
        }
    }

    private suspend fun guarded(what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.warn("Rebuilding the documents of {} after a change failed: {}", what, e.message, e)
        }
    }
}
