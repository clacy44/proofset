package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.job.model.isActive
import io.github.clacy44.creative.studio.picture.model.ProduceRequest
import io.github.clacy44.creative.studio.workspace.seed.SeedException
import io.github.clacy44.creative.studio.workspace.seed.seedIfNeeded
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

/**
 * F.5 step 5, for [seedIfNeeded]: one PRODUCE job per seeded
 * campaign with the placeholder generator, then a review of every creative (the job does both). Every product of a
 * seeded campaign has a hero image, so no generator is called and the job's history says so ("Seed production: no
 * images generated."); the claim is only made when it is true. The jobs are real jobs, kept with the campaign like any
 * other. A job that does not succeed stops the first start with the reason, because a workspace with half a seed is
 * never repaired silently.
 */
suspend fun seedProduction(app: StudioApp, campaigns: List<Campaign>) {
    for (campaign in campaigns) {
        // A product shown as a product and a backdrop has its pictures, and the run asks the provider for none of them.
        val pictured = campaign.brief.products.map { product ->
            if (app.assets.splitPictures(campaign, product.id) != null) return@map true

            val hero = campaign.media[product.id]?.heroAssetId?.let(app.assets::get)
            hero != null && !hero.provenance.placeholder
        }
        val note = if (pictured.all { it }) {
            "Seed production: no images generated."
        } else {
            "Seed production with the placeholder generator: stand-in pictures are drawn for products without a hero " +
                "image."
        }

        val started = app.pipelineRunner.start(campaign.id, ProduceRequest(provider = "placeholder"), note)
        var job = app.jobRunner.find(started.id)
            ?: throw SeedException("The seed production job of the campaign ${campaign.name} was lost.")

        while (job.status.isActive) {
            delay(200.milliseconds)
            job = app.jobRunner.find(started.id)
                ?: throw SeedException("The seed production job of the campaign ${campaign.name} was lost.")
        }

        if (job.status != JobStatus.SUCCEEDED) {
            val reason = job.error ?: job.status.name.lowercase()

            val message =
                "Seed production of the campaign ${campaign.name} did not finish (the job is ${job.id}): $reason"

            throw SeedException(message)
        }
    }
}
