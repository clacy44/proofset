package io.github.clacy44.creative.studio.render.routes

import io.github.clacy44.creative.pipeline.document.documentJson
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.receiveBody
import io.github.clacy44.creative.studio.api.renderScales
import io.github.clacy44.creative.studio.api.requireAssetId
import io.github.clacy44.creative.studio.api.requireLocale
import io.github.clacy44.creative.studio.api.requireScale
import io.github.clacy44.creative.studio.api.requireSlug
import io.github.clacy44.creative.studio.api.slug
import io.github.clacy44.creative.studio.asset.model.AcceptRole
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.render.preview.PreviewPng
import io.github.clacy44.creative.studio.render.preview.RenderDocumentRequest
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.header
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A picture seen in the real layout before it is used: a candidate as "use for every format" would show it, and a
 * document drawn as sent. Neither route saves anything.
 */
fun Route.previewRoutes(app: StudioApp) {
    val previews = app.picturePreviews

    route("/campaigns/{campaignId}") {
        get("/preview/picture.png") {
            val campaignId = call.slug("campaignId")
            val query = call.request.queryParameters
            val asked = DocKey(
                requireSlug("productId", query["productId"]),
                requireSlug("formatId", query["formatId"]),
                requireLocale(query["locale"])
            )
            val assetId = requireAssetId(query["assetId"])
            val role = roleOf(query["role"])
            val scale = requireScale(query["scale"])

            val key = withContext(Dispatchers.IO) { app.docKeys.canonicalKey(campaignId, asked) }

            call.respondPreview(previews.everyFormat(campaignId, key, assetId, role, scale))
        }

        post("/render/document") {
            val campaignId = call.slug("campaignId")
            val asked = call.receiveBody<RenderDocumentRequest>(documentJson)
            requireLocale(asked.locale)

            if (asked.scale !in renderScales)
                throw badRequest("The \"scale\" must be one of 0.25, 0.5, 1 or 2.")

            val request = withContext(Dispatchers.IO) {
                val campaign = app.campaigns.require(campaignId)
                asked.copy(locale = app.docKeys.canonicalLocale(campaign, asked.locale))
            }

            call.respondPreview(previews.posted(campaignId, request))
        }
    }
}

/** The role a picture is asked to take, by the word the page sends. */
private fun roleOf(word: String?): AcceptRole = AcceptRole.entries.firstOrNull { it.name.lowercase() == word }
    ?: throw badRequest("The \"role\" must be hero, product or backdrop.")

/** [preview] as a PNG that is never kept by a browser or a proxy, with the time it took and what it shows. */
private suspend fun ApplicationCall.respondPreview(preview: PreviewPng) {
    response.header(HttpHeaders.CacheControl, "no-store")
    response.header("X-Render-Ms", preview.renderMs.toString())
    response.header("X-Preview-Shows", preview.shows.word)
    respondBytes(preview.png, ContentType.Image.PNG)
}
