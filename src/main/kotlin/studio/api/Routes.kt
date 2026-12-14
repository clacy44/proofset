package io.github.clacy44.creative.studio.api

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.activity.routes.activityRoutes
import io.github.clacy44.creative.studio.asset.routes.assetRoutes
import io.github.clacy44.creative.studio.brand.routes.brandRoutes
import io.github.clacy44.creative.studio.campaign.routes.campaignRoutes
import io.github.clacy44.creative.studio.catalog.routes.catalogRoutes
import io.github.clacy44.creative.studio.delivery.routes.deliveryRoutes
import io.github.clacy44.creative.studio.design.routes.designRoutes
import io.github.clacy44.creative.studio.design.routes.layoutRoutes
import io.github.clacy44.creative.studio.document.routes.documentRoutes
import io.github.clacy44.creative.studio.export.routes.exportRoutes
import io.github.clacy44.creative.studio.font.routes.fontRoutes
import io.github.clacy44.creative.studio.job.routes.jobRoutes
import io.github.clacy44.creative.studio.keys.routes.keyRoutes
import io.github.clacy44.creative.studio.keys.routes.modelRoutes
import io.github.clacy44.creative.studio.picture.routes.generationRoutes
import io.github.clacy44.creative.studio.picture.routes.photoroomRoutes
import io.github.clacy44.creative.studio.picture.routes.pictureRoutes
import io.github.clacy44.creative.studio.render.routes.previewRoutes
import io.github.clacy44.creative.studio.render.routes.renderRoutes
import io.github.clacy44.creative.studio.review.routes.reviewRoutes
import io.github.clacy44.creative.studio.translate.routes.translateRoutes
import io.github.clacy44.creative.studio.workspace.routes.storageRoutes
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import kotlinx.serialization.Serializable

@Serializable
data class Health(
    val ok: Boolean,
    val version: String
)

/**
 * Mounts every route file under /api. Each group of routes adds one call below the health route (campaigns, brands, assets and
 * catalog are the core; documents, render, generation, jobs, review and export are the production routes); anything under /api
 * that nothing answers is a JSON 404.
 */
fun Route.installRoutes(app: StudioApp) {
    route("/api") {
        install(BodyLimit)

        get("/health") { call.respond(Health(ok = true, version = app.version)) }

        campaignRoutes(app)
        brandRoutes(app)
        assetRoutes(app)
        pictureRoutes(app)
        photoroomRoutes(app)
        catalogRoutes(app)
        fontRoutes(app)
        documentRoutes(app)
        renderRoutes(app)
        previewRoutes(app)
        jobRoutes(app)
        activityRoutes(app)
        generationRoutes(app)
        layoutRoutes(app)
        designRoutes(app)
        translateRoutes(app)
        reviewRoutes(app)
        exportRoutes(app)
        storageRoutes(app)
        keyRoutes(app)
        modelRoutes(app)
        deliveryRoutes(app)

        route("{...}") {
            handle { throw notFound("There is no such endpoint: ${call.request.local.uri}") }
        }
    }
}
