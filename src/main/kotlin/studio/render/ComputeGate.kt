package io.github.clacy44.creative.studio.render

import io.github.clacy44.creative.studio.campaign.store.CampaignStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The gate in front of the shared compute pool: work for a campaign takes a compute thread only once the brand kit it
 * draws with is ready.
 */
class ComputeGate(
    private val renderContexts: StudioRenderContexts,
    private val campaigns: CampaignStore
) {

    /**
     * Runs [block] on the shared compute pool once the brand kit of [campaignId] is ready ([warmKit]): the kit is
     * loaded (and the decode gate waited for) before a compute thread is taken, so requests that wait for the gate hold
     * no thread, and a cached picture is answered at once.
     */
    suspend fun <T> computing(campaignId: String, block: suspend CoroutineScope.() -> T): T {
        warmKit(campaignId)
        return withContext(Dispatchers.Default, block)
    }

    /**
     * Makes the brand kit of a campaign ready to draw with, waiting for the decode gate as a suspended coroutine rather
     * than on a thread.
     */
    suspend fun warmKit(campaignId: String) {
        renderContexts.warm(withContext(Dispatchers.IO) { campaigns.read(campaignId)?.brandId })
    }
}
