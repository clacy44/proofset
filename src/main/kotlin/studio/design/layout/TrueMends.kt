package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.truth.deviceReadings
import io.github.clacy44.creative.pipeline.template.plan.truth.trueDeviceSentences
import io.github.clacy44.creative.studio.serverLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The most creatives a size is drawn in, products times languages, that the device sentences are read from. */
internal const val MOST_CREATIVES_READ = 6

/**
 * [mends] with each sentence that makes a claim about a device held against the plan [accepted] as it is built for every creative the campaign
 * draws, at the campaign's own sizes ([trueDeviceSentences]): the last step before the sentences are told, after the last step that can change a
 * drawing. Nothing is built when no sentence of [mends] makes a claim about a device, or when there is no plan to build. A campaign that draws
 * more than [MOST_CREATIVES_READ] creatives at a size is not built: its sentences take the forms that name nothing. A failure of the reading is
 * logged by its kind and tells the sentences as they were: a design is never lost to it. A cancelled job passes on as it is.
 */
internal suspend fun trueMends(design: LayoutDesign, plan: DesignPlan, accepted: AcceptedPlan?, mends: List<Mend>): List<Mend> {
    val shapes = mends.filter { it.claim?.device != null }.mapNotNull { it.shape }.toSet()
    val context = plan.context
    val contents = context.drawnContents.values

    if (accepted == null || shapes.isEmpty() || contents.isEmpty())
        return mends

    return try {
        withContext(Dispatchers.Default) {
            if (contents.size > MOST_CREATIVES_READ)
                return@withContext trueDeviceSentences(mends, null)

            val formats = design.formatsOf(plan).filter { it.id in context.campaign.formatIds }

            trueDeviceSentences(mends, deviceReadings(accepted, formats, contents, context.proof.tokens, context.proof.fonts, shapes))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Only the kind of failure is logged: the message of an unexpected exception may hold what a provider or a transport echoed.
        serverLog.error("The device sentences of a layout could not be read from its builds: an unexpected ${e.javaClass.name}.")
        mends
    }
}
