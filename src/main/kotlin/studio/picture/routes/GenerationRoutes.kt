package io.github.clacy44.creative.studio.picture.routes

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.receiveBody
import io.github.clacy44.creative.studio.api.receiveBodyOr
import io.github.clacy44.creative.studio.api.requireSlug
import io.github.clacy44.creative.studio.api.slug
import io.github.clacy44.creative.studio.picture.model.GenerateHeroRequest
import io.github.clacy44.creative.studio.picture.model.JobStarted
import io.github.clacy44.creative.studio.picture.model.ProduceRequest
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route

/**
 * G.2 generation and production: the prompt a provider would be sent, a hero generation job (H.1) and a production run
 * (E.2). Both posts answer 202 with the id of the job to watch at GET /api/jobs/{jobId}/events; every mistake a request
 * can contain is answered before the job is queued, so a job that starts is a job that can run.
 */
fun Route.generationRoutes(app: StudioApp) {
    route("/campaigns/{campaignId}") {
        get("/prompt") {
            val query = call.request.queryParameters
            val productId = requireSlug("productId", query["productId"])
            val shape = query["shape"] ?: throw badRequest("The \"shape\" parameter is missing; use 1:1, 9:16 or 16:9.")

            val withReference = when (val raw = query["withReference"]) {
                null, "false" -> false
                "true" -> true
                else -> throw badRequest(
                    "The \"withReference\" parameter must be true or false, but is \"${raw.take(20)}\"."
                )
            }

            val suggestion = app.heroGeneration.prompt(
                campaignId = call.slug("campaignId"),
                productId = productId,
                shape = shape,
                withReference = withReference,
                purpose = query["purpose"],
                provider = query["provider"]
            )

            call.respond(suggestion)
        }

        post("/generations") {
            val campaignId = call.slug("campaignId")
            val request = call.receiveBody<GenerateHeroRequest>()

            call.respond(HttpStatusCode.Accepted, JobStarted(app.heroGeneration.start(campaignId, request).id))
        }

        post("/produce") {
            val campaignId = call.slug("campaignId")
            val request = call.receiveBodyOr { ProduceRequest() }
            // the kit is loaded without a thread waiting for the decode gate; a missing or bad kit is reported by start
            app.computeGate.warmKit(campaignId)

            call.respond(HttpStatusCode.Accepted, JobStarted(app.pipelineRunner.start(campaignId, request).id))
        }
    }
}
