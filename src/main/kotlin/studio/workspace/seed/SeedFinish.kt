package io.github.clacy44.creative.studio.workspace.seed

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.job.model.JobKind
import io.github.clacy44.creative.studio.picture.model.ProduceRequest
import io.github.clacy44.creative.studio.production.splitPictures
import io.github.clacy44.creative.studio.serverLog
import java.nio.file.Files
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val finishScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

/** The code of the conflict a start answers when a production run of the campaign is already going. */
private const val JOB_EXISTS_CODE = "conflict"
private const val NO_IMAGES_NOTE = "Seed production: no images generated."
private const val PLACEHOLDER_NOTE =
    "Seed production with the placeholder generator: stand-in pictures are drawn for products without a hero image."

/** Runs [finishExamples] in the background, so that the studio does not wait for it; a failure is logged and goes no further. */
fun finishExamplesInBackground(app: StudioApp): Job = finishScope.launch {
    try {
        finishExamples(app)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        serverLog.warn("The example campaigns could not be finished: {}", e.javaClass.name)
    }
}

/**
 * The step after the first start that finishes the example campaigns the seed left on their standard design with no creatives
 * (seed-examples.json lists them), one campaign after the other: (1) the design a model made for the campaign is checked and
 * proved again on this machine and saved as an accepted design, (2) the campaign is given that design with the model's design
 * mode on, and (3) an ordinary creatives job is started for it with that design kept, with the placeholder provider and no
 * model called, as for the campaigns the seed produces itself. A design that cannot be proved or stored, for any reason, leaves
 * the campaign on its standard design and is logged; (3) is done all the same. The design is tried once: the record says so
 * before (3) is tried, and a later start that finds the job still to start does not try the design again.
 *
 * A campaign is finished once: when (3) has started its job, the record says so, and no later start does it again. A
 * start that finds a campaign still pending finishes it, so an interruption before the job was started is made good; a job
 * that was started and then lost with the process is not started again, and the person presses Create creatives. A job
 * that the studio refuses to start leaves the campaign designed but not started, so that the next start tries the job again.
 *
 * A campaign a person has changed gets neither a design nor a job: (2) is done only when the campaign is still as the seed
 * made it, and (3) is decided under the campaign's lock, only when its revision is the one this step left and the campaign
 * has no production job yet. A workspace with no record (one seeded by an earlier version), a campaign whose brand folder
 * has no layout.json in this process's examples, and a campaign that is gone, are left alone.
 */
internal suspend fun finishExamples(app: StudioApp) {
    val ws = app.workspace
    val progress = withContext(Dispatchers.IO) { readExampleProgress(ws) } ?: return

    for ((campaignId, state) in progress.campaigns) {
        if (state == ExampleState.STARTED)
            continue

        val finished = try {
            finishExample(app, campaignId, state)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            serverLog.warn("The example campaign {} could not be finished: {}", campaignId, e.javaClass.name)
            false
        }

        if (finished)
            withContext(Dispatchers.IO) { markExampleStarted(ws, campaignId) }
    }
}

/**
 * Finishes the campaign [campaignId], which the record has in [state]; true when the step is done with it. The campaign's
 * made design is tried once: the record says so ([ExampleState.DESIGNED]) before the job is started, so that a job that is
 * refused is tried again without the design.
 */
private suspend fun finishExample(app: StudioApp, campaignId: String, state: ExampleState): Boolean {
    val campaign = withContext(Dispatchers.IO) { app.campaigns.read(campaignId) } ?: return true
    val file = exampleLayoutFile(app.config.examples.resolve(campaign.brandId))

    if (!Files.isRegularFile(file))
        return false

    val layout = withContext(Dispatchers.IO) { readExampleLayout(file) }

    val revision = when {
        campaign.templateId == layout.id -> campaign.revision.takeIf { isPointedAtExample(campaign, layout) }
        isUntouched(campaign) && state == ExampleState.DESIGNED -> campaign.revision
        isUntouched(campaign) -> designOnce(app, campaign, layout)
        else -> null
    } ?: return true

    return startCreatives(app, campaignId, revision)
}

/** Tries the made design of [campaign] and records that it was tried; the revision [designExample] gives, null for a changed campaign. */
private suspend fun designOnce(app: StudioApp, campaign: Campaign, layout: ExampleLayout): Long? {
    val revision = designExample(app, campaign, layout) ?: return null

    withContext(Dispatchers.IO) { markExampleDesigned(app.workspace, campaign.id) }

    return revision
}

/**
 * Starts the ordinary creatives job of the campaign [campaignId], with its design kept and no image generated, under the
 * campaign's lock and only when its revision is still [revision] and it has no production job; true when the step is done
 * with the campaign. The job is queued under the lock, so that no save of a person comes between the check and the start;
 * what the job does with the campaign it does after the lock is let go. A start that is refused, other than for a job that
 * is already running, is not done: false.
 */
internal suspend fun startCreatives(app: StudioApp, campaignId: String, revision: Long): Boolean =
    app.workspace.withCampaignLock(campaignId) {
        val campaign = withContext(Dispatchers.IO) {
            app.campaigns.read(campaignId)?.takeIf { it.revision == revision && !hasProduction(app, campaignId) }
        } ?: return@withCampaignLock true
        val pictured = withContext(Dispatchers.IO) { campaign.brief.products.all { app.assets.splitPictures(campaign, it.id) != null } }

        try {
            app.pipelineRunner.start(
                campaignId = campaignId,
                request = ProduceRequest(provider = "placeholder", design = "keep"),
                note = if (pictured) NO_IMAGES_NOTE else PLACEHOLDER_NOTE
            )
            true
        } catch (e: ApiException) {
            serverLog.warn("The creatives of the example campaign {} were not started: {}", campaign.name, e.message)
            e.code == JOB_EXISTS_CODE
        }
    }

private fun hasProduction(app: StudioApp, campaignId: String): Boolean = app.jobs.forCampaign(campaignId).any { it.kind == JobKind.PRODUCE }
