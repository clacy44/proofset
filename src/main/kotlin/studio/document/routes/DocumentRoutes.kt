package io.github.clacy44.creative.studio.document.routes

import io.github.clacy44.creative.pipeline.document.documentJson
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.attachment
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.locale
import io.github.clacy44.creative.studio.api.receiveBody
import io.github.clacy44.creative.studio.api.receiveBodyOr
import io.github.clacy44.creative.studio.api.requireLayerId
import io.github.clacy44.creative.studio.api.requireScale
import io.github.clacy44.creative.studio.api.requireSlug
import io.github.clacy44.creative.studio.api.slug
import io.github.clacy44.creative.studio.document.model.BuildDocumentsRequest
import io.github.clacy44.creative.studio.document.model.DocumentView
import io.github.clacy44.creative.studio.document.model.RebuildDocumentRequest
import io.github.clacy44.creative.studio.document.model.SaveDocumentRequest
import io.github.clacy44.creative.studio.document.store.DocKey
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route

/**
 * The creative a document route names: product, format and locale from the path, each checked by G.3, with the locale
 * spelled as the campaign spells it (any letter case is accepted; a locale the campaign does not have is a 404).
 */
fun ApplicationCall.docKey(app: StudioApp): DocKey = app.docKeys.canonicalKey(
    slug("campaignId"),
    DocKey(slug("productId"), slug("formatId"), locale())
)

private suspend fun ApplicationCall.respondDocument(view: DocumentView) =
    respondText(documentJson.encodeToString(DocumentView.serializer(), view), ContentType.Application.Json)

/**
 * The ETag of a picture is sent with the answer, 304 included; the browser asks again every time and the server answers
 * from its cache.
 */
private fun ApplicationCall.pictureHeaders(etag: String) {
    response.header(HttpHeaders.ETag, etag)
    response.header(HttpHeaders.CacheControl, "no-cache")
}

/** G.2: the matrix, building documents, and one document (D) with its pictures. */
fun Route.documentRoutes(app: StudioApp) {
    val documents = app.documentService
    val renders = app.renderService

    route("/campaigns/{campaignId}") {
        get("/matrix") { call.respond(documents.matrix(call.slug("campaignId"))) }

        post("/documents/build") {
            val campaignId = call.slug("campaignId")
            val request = call.receiveBody<BuildDocumentsRequest>(documentJson)

            call.respond(documents.build(campaignId, request.keys, request.mode))
        }

        route("/documents/{productId}/{formatId}/{locale}") {
            get { call.respondDocument(documents.view(call.slug("campaignId"), call.docKey(app))) }

            put {
                val campaignId = call.slug("campaignId")
                val key = call.docKey(app)
                val request = call.receiveBody<SaveDocumentRequest>(documentJson)

                call.respondDocument(documents.save(campaignId, key, request))
            }

            delete {
                documents.delete(call.slug("campaignId"), call.docKey(app))
                call.respond(HttpStatusCode.NoContent)
            }

            post("/rebuild") {
                val campaignId = call.slug("campaignId")
                val key = call.docKey(app)
                val request = call.receiveBodyOr(documentJson) { RebuildDocumentRequest() }
                request.templateId?.let { requireSlug("templateId", it) }
                request.restoreSlots.forEach { requireLayerId(it, "restoreSlots") }

                call.respondDocument(documents.rebuild(campaignId, key, request))
            }

            get("/render.png") {
                val scale = requireScale(call.request.queryParameters["scale"])
                val picture = renders.documentPng(
                    campaignId = call.slug("campaignId"),
                    key = call.docKey(app),
                    scale = scale,
                    ifNoneMatch = call.request.headers[HttpHeaders.IfNoneMatch]
                )
                call.pictureHeaders(picture.etag)

                val png = picture.png
                if (png == null) {
                    call.respond(HttpStatusCode.NotModified)
                } else {
                    call.respondBytes(png, ContentType.Image.PNG)
                }
            }

            get("/download") {
                val jpeg = when (val format = call.request.queryParameters["format"]) {
                    null, "png" -> false
                    "jpeg" -> true
                    else -> throw badRequest(
                        "The \"format\" parameter must be png or jpeg, but is \"${format.take(20)}\"."
                    )
                }

                val (name, bytes) = renders.download(call.slug("campaignId"), call.docKey(app), jpeg)
                call.attachment(name)
                call.respondBytes(bytes, if (jpeg) ContentType.Image.JPEG else ContentType.Image.PNG)
            }
        }
    }
}
