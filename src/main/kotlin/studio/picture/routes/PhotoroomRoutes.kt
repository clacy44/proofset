package io.github.clacy44.creative.studio.picture.routes

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.assetId
import io.github.clacy44.creative.studio.api.slug
import io.github.clacy44.creative.studio.picture.cutout.libraryCutoutDraft
import io.github.clacy44.creative.studio.picture.model.JobStarted
import io.github.clacy44.creative.studio.picture.model.PhotoroomCutoutAnswer
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * The routes that send a photograph to Photoroom, each only when a person asks: cutting one library picture out (POST
 * /api/assets/{assetId}/cutout/photoroom, which makes a new asset and never changes the source file, and is 409 while a send
 * of the same picture is under way) and separating a product's flat photograph in one job (POST
 * /api/campaigns/{campaignId}/products/{productId}/separate/photoroom, which answers 202 with the job to watch).
 */
fun Route.photoroomRoutes(app: StudioApp) {
    post("/assets/{assetId}/cutout/photoroom") {
        val source = app.assets.require(call.assetId())
        val answer = app.photoroomCutout.sendingOnce(source) {
            val cut = app.photoroomCutout.cutOut(source)

            // A cut-out that was paid for is saved even when the page that asked has gone.
            val asset = withContext(NonCancellable + Dispatchers.IO) {
                app.photoroomCutout.save(source, cut, libraryCutoutDraft(source, cut.made.facts))
            }

            PhotoroomCutoutAnswer(asset, cut.warning)
        }

        call.respond(HttpStatusCode.Created, answer)
    }

    post("/campaigns/{campaignId}/products/{productId}/separate/photoroom") {
        val job = app.photoroomSeparation.start(call.slug("campaignId"), call.slug("productId"))

        call.respond(HttpStatusCode.Accepted, JobStarted(job.id))
    }
}
