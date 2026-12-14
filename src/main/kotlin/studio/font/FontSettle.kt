package io.github.clacy44.creative.studio.font

import io.github.clacy44.creative.studio.StudioHooks
import io.github.clacy44.creative.studio.api.withBrandLock
import io.github.clacy44.creative.studio.brand.store.BrandStore
import io.github.clacy44.creative.studio.font.model.FontImpact
import io.github.clacy44.creative.studio.workspace.CampaignLocks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What an added font that changes how a kit's creatives are drawn does to that kit: its seal moves on, exactly as for a
 * save that changes its look, so that every review and approval made before counts no more, and the production code is
 * told what a save of a look tells it. The seal moves to one more than the seal the kit had when the change was worked
 * out, and only while it has not moved past that, so that settling a font again moves no seal twice. It never holds the
 * font library's mutex.
 */
class FontSettle(
    private val brands: BrandStore,
    private val locks: CampaignLocks,
    private val hooks: StudioHooks
) {

    /**
     * Settles each of [impacts], [seals] holding the seal each kit had when its impact was worked out: the seal of the kit
     * moves under the kit's save lock (and not at all when it has moved past the one recorded), then, with the lock
     * released, the kit-saved hook runs for a kit whose seal this call moved. The look-changed hook runs for every kit
     * that has a recorded seal and still exists, whether or not this call moved its seal, because the seal may have been
     * moved by an earlier try that stopped before the hooks, or by a save of the kit, and neither of those rebuilt the
     * creatives for the new face (the rebuild leaves a document that comes out the same as it was, so running it again
     * changes nothing). A kit with no recorded seal is gone and is left alone. A step that fails does not stop the others;
     * the first failure is thrown after all of them were tried.
     */
    suspend fun settle(impacts: List<FontImpact>, seals: Map<String, Long>) {
        if (impacts.isEmpty())
            return

        hooks.fontAddPublished()

        var failure: Exception? = null

        for (impact in impacts) {
            val recorded = seals[impact.brandId] ?: continue

            failure = attempt(failure) {
                val moved = locks.withBrandLock(impact.brandId) { withContext(Dispatchers.IO) { brands.moveSeal(impact.brandId, recorded) } }

                if (moved != null)
                    hooks.brandSaved(moved.first, moved.second)
            }

            failure = attempt(failure) {
                if (withContext(Dispatchers.IO) { brands.exists(impact.brandId) })
                    hooks.brandLookChanged(impact.brandId)
            }
        }

        failure?.let { throw it }
    }

    /** Runs [step]; a failure of it is the [failure] when none came before, or else is added to it. A cancellation is thrown. */
    private suspend fun attempt(failure: Exception?, step: suspend () -> Unit): Exception? {
        try {
            step()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure?.addSuppressed(e)

            return failure ?: e
        }

        return failure
    }
}
