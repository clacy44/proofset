package io.github.clacy44.creative.studio.review.routes

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.api.receiveBody
import io.github.clacy44.creative.studio.api.receiveBodyOr
import io.github.clacy44.creative.studio.api.slug
import io.github.clacy44.creative.studio.document.askedKey
import io.github.clacy44.creative.studio.document.routes.docKey
import io.github.clacy44.creative.studio.picture.model.ApprovalRequest
import io.github.clacy44.creative.studio.picture.model.ReviewCampaignRequest
import io.github.clacy44.creative.studio.picture.model.ReviewCampaignResponse
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route

/**
 * G.2 review and approval. A review is of the saved revision and is stored with it; GET shows the stored result and
 * marks it stale
 * when the creative has changed since. An approval is refused (409) for another revision than the current one, for a creative not
 * reviewed at this revision, and for one with a blocking outcome in that review.
 */
fun Route.reviewRoutes(app: StudioApp) {
    val reviews = app.reviewService
    route("/campaigns/{campaignId}") {
        post("/review") {
            val campaignId = call.slug("campaignId")
            val request = call.receiveBodyOr { ReviewCampaignRequest() }
            val campaign = app.campaigns.require(campaignId)
            val keys = request.keys?.map { asked ->
                val spelled = app.askedKey(
                    campaign,
                    asked,
                    "\"${asked.take(80)}\" is not a creative key (product/format/locale)."
                )
                if (!app.documents.exists(campaignId, spelled)) throw notFound(
                    "There is no creative $spelled in this campaign; create it first."
                )
                spelled
            } ?: app.documents.keys(campaignId)
            call.respond(ReviewCampaignResponse(reviews.reviewKeys(campaignId, keys)))
        }

        get("/reviews") { call.respond(ReviewCampaignResponse(reviews.all(call.slug("campaignId")))) }

        route("/documents/{productId}/{formatId}/{locale}") {
            post("/review") { call.respond(reviews.review(call.slug("campaignId"), call.docKey(app))) }

            get("/review") { call.respond(reviews.current(call.slug("campaignId"), call.docKey(app))) }

            post("/approval") {
                val campaignId = call.slug("campaignId")
                val key = call.docKey(app)
                call.respond(reviews.approve(campaignId, key, call.receiveBody<ApprovalRequest>()))
            }

            delete("/approval") {
                reviews.revoke(call.slug("campaignId"), call.docKey(app))
                call.respond(HttpStatusCode.NoContent)
            }
        }
    }
}
