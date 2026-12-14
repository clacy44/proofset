package io.github.clacy44.creative.studio.picture.routes

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.assetId
import io.github.clacy44.creative.studio.api.slug
import io.github.clacy44.creative.studio.keys.routes.KeyRouteGuard
import io.github.clacy44.creative.studio.picture.model.JobStarted
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.ktor.server.routing.route

/** The sentence a request to send a photograph to Photoroom is refused with when it does not come from the studio's own page. */
private const val PHOTOROOM_REFUSAL = "A photograph can be sent to Photoroom only from the studio's own pages."

/**
 * The routes that send a photograph to Photoroom, each only when a person asks: cutting one library picture out (POST
 * /api/assets/{assetId}/cutout/photoroom, which makes a new asset and never changes the source file, and is 409 while a send
 * of the same picture is under way), separating a product's flat photograph in one job (POST
 * /api/campaigns/{campaignId}/products/{productId}/separate/photoroom, which answers 202 with the job to watch) and cutting out
 * again a product the studio already separated (POST
 * /api/campaigns/{campaignId}/products/{productId}/separate/photoroom/again, which skips the studio's own attempt, replaces both
 * layers in one save and answers 202 with the job to watch). Each sends a photograph to an outside service and may use a paid
 * image, so all three sit behind the guard of the key routes ([KeyRouteGuard]): every answer is "Cache-Control: no-store", no
 * request has a query string, and a request must come from the studio's own page.
 */
fun Route.photoroomRoutes(app: StudioApp) {
    route("/assets/{assetId}/cutout/photoroom") {
        install(KeyRouteGuard) { refusal = PHOTOROOM_REFUSAL }

        post {
            val source = app.assets.require(call.assetId())
            val answer = app.photoroomCutout.sendingOnce(source) { app.photoroomCutout.cutOutAndSave(source) }

            call.respond(HttpStatusCode.Created, answer)
        }
    }

    route("/campaigns/{campaignId}/products/{productId}/separate/photoroom") {
        install(KeyRouteGuard) { refusal = PHOTOROOM_REFUSAL }

        post {
            val job = app.photoroomSeparation.start(call.slug("campaignId"), call.slug("productId"))

            call.respond(HttpStatusCode.Accepted, JobStarted(job.id))
        }
    }

    route("/campaigns/{campaignId}/products/{productId}/separate/photoroom/again") {
        install(KeyRouteGuard) { refusal = PHOTOROOM_REFUSAL }

        post {
            val job = app.photoroomSeparation.start(call.slug("campaignId"), call.slug("productId"), again = true)

            call.respond(HttpStatusCode.Accepted, JobStarted(job.id))
        }
    }
}
