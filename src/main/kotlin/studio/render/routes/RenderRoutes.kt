package io.github.clacy44.creative.studio.render.routes

import io.github.clacy44.creative.pipeline.document.documentJson
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.receiveBody
import io.github.clacy44.creative.studio.api.renderScales
import io.github.clacy44.creative.studio.api.requireLocale
import io.github.clacy44.creative.studio.api.requireScale
import io.github.clacy44.creative.studio.api.requireSlug
import io.github.clacy44.creative.studio.api.slug
import io.github.clacy44.creative.studio.document.model.RenderLayerRequest
import io.github.clacy44.creative.studio.document.store.DocKey
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route

/** G.2 and D.4: the editor's sprites (one layer drawn alone) and the preview of an unsaved layout. */
fun Route.renderRoutes(app: StudioApp) {
    val renders = app.renderService

    route("/campaigns/{campaignId}") {
        post("/render/layer") {
            val campaignId = call.slug("campaignId")
            val asked = call.receiveBody<RenderLayerRequest>(documentJson)
            requireLocale(asked.locale)

            val campaign = app.campaigns.require(campaignId)
            val request = asked.copy(locale = app.docKeys.canonicalLocale(campaign, asked.locale))

            if (request.scale !in renderScales)
                throw badRequest("The \"scale\" must be one of 0.25, 0.5, 1 or 2.")

            val sprite = renders.sprite(campaignId, request)

            if (sprite == null) {
                call.respond(HttpStatusCode.NoContent)
                return@post
            }

            call.response.header("X-Layer-Metrics", sprite.metricsHeader)
            call.response.header("X-Render-Ms", sprite.renderMs.toString())
            call.respondBytes(sprite.png, ContentType.Image.PNG)
        }

        get("/preview.png") {
            val campaignId = call.slug("campaignId")
            val query = call.request.queryParameters
            val key = app.docKeys.canonicalKey(
                campaignId,
                DocKey(
                    requireSlug("productId", query["productId"]),
                    requireSlug("formatId", query["formatId"]),
                    requireLocale(query["locale"])
                )
            )
            val templateId = query["templateId"]?.let { requireSlug("templateId", it) }
            val png = renders.preview(
                campaignId = campaignId,
                key = key,
                templateId = templateId,
                scale = requireScale(query["scale"])
            )

            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respondBytes(png, ContentType.Image.PNG)
        }
    }
}
