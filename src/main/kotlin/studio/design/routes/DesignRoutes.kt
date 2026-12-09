package io.github.clacy44.creative.studio.design.routes

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.api.requireSlug
import io.github.clacy44.creative.studio.api.slug
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route

/**
 * Who designs a campaign and what a design is. GET design says whether the model designs the campaign, whether it could
 * be asked now, what the next production would do and what the last one did; GET designs/{templateId} describes one
 * design of the campaign's brand, a standard one or a made one. Neither changes anything and neither calls a provider.
 */
fun Route.designRoutes(app: StudioApp) {
    route("/campaigns/{campaignId}") {
        get("/design") {
            val campaign = app.campaigns.require(call.slug("campaignId"))
            call.respond(app.designDescriptions.campaignDesign(campaign))
        }

        // 404 for a design that is not there and for another brand's: nothing says that it exists elsewhere.
        get("/designs/{templateId}") {
            val campaign = app.campaigns.require(call.slug("campaignId"))
            val id = requireSlug("templateId", call.parameters["templateId"])
            val design = app.designDescriptions.describeDesign(campaign.brandId, id)
                ?: throw notFound("There is no such design.")
            call.respond(design)
        }
    }
}
