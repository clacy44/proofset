package io.github.clacy44.creative.studio.delivery.routes

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.api.receiveLimitedText
import io.github.clacy44.creative.studio.api.requireExportId
import io.github.clacy44.creative.studio.api.slug
import io.github.clacy44.creative.studio.delivery.DELIVERY_OFF_SENTENCE
import io.github.clacy44.creative.studio.delivery.model.DeliveryConfirmation
import io.github.clacy44.creative.studio.delivery.model.DeliveryStarted
import io.github.clacy44.creative.studio.delivery.model.SaveWebhookRequest
import io.github.clacy44.creative.studio.delivery.testExportFinished
import io.github.clacy44.creative.studio.delivery.webhookTestView
import io.github.clacy44.creative.studio.delivery.webhookProblem
import io.github.clacy44.creative.studio.keys.routes.KeyRouteGuard
import io.github.clacy44.creative.studio.keys.routes.refuseWhenLocked
import io.github.clacy44.creative.studio.studioJson
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.contentType
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route

/** The 403 the settings routes of the webhook answer a request from another page with. */
private const val WEBHOOK_REFUSAL = "The delivery webhook can be changed only from the studio's own pages."

/**
 * The webhook the request body holds. The body is read here and decoded with a fixed sentence for every failure: neither
 * it nor any message of the decoder is passed on, so a refusal never quotes the typed address or key.
 */
private suspend fun ApplicationCall.typedWebhook(): SaveWebhookRequest {
    val contentType = request.contentType().withoutParameters()

    if (contentType != ContentType.Application.Json)
        throw ApiException(HttpStatusCode.UnsupportedMediaType, "unsupported_media", "The webhook must be sent as JSON.")

    val text = receiveLimitedText()

    val body = try {
        studioJson.decodeFromString(SaveWebhookRequest.serializer(), text)
    } catch (_: IllegalArgumentException) {
        throw badRequest("The request body must be {\"address\": \"…\", \"key\": \"…\"} with both as text.")
    }

    webhookProblem(body.address, body.key)?.let { throw badRequest(it) }

    return body
}

/**
 * Whether the request says that a person chose to send again what may already have been filed: the body {"confirmed": true},
 * or none at all (not confirmed). Any other body is refused with a fixed sentence that quotes nothing of it.
 */
private suspend fun ApplicationCall.confirmation(): Boolean {
    val text = receiveLimitedText()

    if (text.isBlank())
        return false

    if (request.contentType().withoutParameters() != ContentType.Application.Json)
        throw ApiException(HttpStatusCode.UnsupportedMediaType, "unsupported_media", "The confirmation must be sent as JSON.")

    return try {
        studioJson.decodeFromString(DeliveryConfirmation.serializer(), text).confirmed
    } catch (_: IllegalArgumentException) {
        throw badRequest("The request body must be {\"confirmed\": true}, or there must be none.")
    }
}

/**
 * The delivery routes. GET and POST of the delivery of an export, under /api/campaigns/{campaignId}/exports/{exportId}/delivery, sits
 * behind the request guard alone, as the export routes do. The settings routes, under /api/settings/delivery: the state of
 * the webhook (its host, never the address's path or the key), save, remove, and Send a test (one post of the summary for
 * a test campaign, answered as the outcome and a sentence). They sit behind the same guard as the key routes
 * ([KeyRouteGuard]): every answer is "Cache-Control: no-store", no request has a query string, and a request that changes
 * something must come from the studio's own page. No sentence, error or log line holds the address, the key or a part of either.
 */
fun Route.deliveryRoutes(app: StudioApp) {
    route("/campaigns/{campaignId}/exports/{exportId}/delivery") {
        get {
            val campaignId = call.slug("campaignId")
            val exportId = requireExportId(call.parameters["exportId"])

            call.respond(app.delivery.view(campaignId, exportId))
        }

        post {
            val campaignId = call.slug("campaignId")
            val exportId = requireExportId(call.parameters["exportId"])

            val confirmed = call.confirmation()

            call.respond(HttpStatusCode.Accepted, DeliveryStarted(app.delivery.start(campaignId, exportId, confirmed).id))
        }
    }

    route("/settings/delivery") {
        install(KeyRouteGuard) { refusal = WEBHOOK_REFUSAL }

        get {
            val lock = app.providerService.keyLockOf(app.workspace.root, app.config)
            call.respond(app.webhookSettings.view(lock?.sentence))
        }

        put {
            val body = call.typedWebhook()
            refuseWhenLocked(app.providerService.keyLockOf(app.workspace.root, app.config))

            call.respond(app.webhookSettings.save(body.address, body.key))
        }

        delete {
            refuseWhenLocked(app.providerService.keyLockOf(app.workspace.root, app.config))

            call.respond(app.webhookSettings.remove())
        }

        post("test") {
            val hook = app.webhookSettings.current() ?: throw conflict("delivery_off", DELIVERY_OFF_SENTENCE)

            call.respond(webhookTestView(app.webhookCall.test(hook, testExportFinished().toJson(), "ok", "test")))
        }

        route("{...}") {
            handle { throw notFound("There is no such delivery route.") }
        }
    }
}
