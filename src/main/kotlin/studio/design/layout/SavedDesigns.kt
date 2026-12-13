package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.studio.design.model.LayoutSource
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.design.store.LayoutStore
import io.github.clacy44.creative.studio.serverLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The most designs already made for a campaign that a job reads: the ones the likeness check compares with and the cast is told of. */
private const val MAX_SAVED = 12

/** The designs of a campaign newest first, by the time they were made, and then by their id. */
private val newestFirst = compareByDescending<LayoutLookup.Found> { createdInstant(it.layout.provenance.createdAt) }.thenBy { it.layout.id }

/**
 * The designs already made for a campaign, read from the store once for a job and shared by everything of the job that
 * looks at them: the likeness check (DesignVariety), which builds a signature from each, and the cast (Casting), which
 * reads only the name and the cell of each. The store is asked once, and the cast does not wait
 * for the signatures it does not use. [ids] lists the ids of the stored layouts and [lookup] reads one of them.
 */
internal class SavedDesigns(
    private val ids: () -> List<String>,
    private val lookup: (String) -> LayoutLookup
) {

    constructor(layouts: LayoutStore) : this(layouts::ids, layouts::lookup)

    /**
     * The up to [MAX_SAVED] most recent designs by the model of the campaign of [plan], newest first, every readable one
     * whose provenance names the campaign, except the layout a revision starts from. Read once for the job by the first
     * that asks; empty when the store cannot be read. A cancelled job passes on as it is.
     */
    suspend fun of(plan: DesignPlan): List<LayoutLookup.Found> = plan.saved.get {
        try {
            withContext(Dispatchers.Default) { read(plan.context.campaign.id, plan.request.fromLayoutId) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Only the kind of failure is logged: the message of an unexpected exception may hold what a provider echoed.
            serverLog.error("The designs already made for a campaign could not be read: an unexpected ${e.javaClass.name}.")
            emptyList()
        }
    }

    private fun read(campaignId: String, except: String?): List<LayoutLookup.Found> = ids()
        .filter { it != except }
        .mapNotNull { id ->
            (lookup(id) as? LayoutLookup.Found)
                ?.takeIf { it.layout.source == LayoutSource.MODEL && it.layout.provenance.campaignId == campaignId }
        }
        .sortedWith(newestFirst)
        .take(MAX_SAVED)
}
