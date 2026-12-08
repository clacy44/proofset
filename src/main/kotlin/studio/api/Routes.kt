package io.github.clacy44.creative.studio.api

import io.github.clacy44.creative.studio.StudioApp
import io.ktor.server.application.install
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
 * Mounts every route file under /api. Each lane adds one call below the health route (campaigns, brands, assets and
 * catalog are the core; documents, render, generation, jobs, review and export are the run lane); anything under /api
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
        catalogRoutes(app)
        documentRoutes(app)
        renderRoutes(app)
        jobRoutes(app)
        generationRoutes(app)
        layoutRoutes(app)
        designRoutes(app)
        translateRoutes(app)
        reviewRoutes(app)
        exportRoutes(app)
        storageRoutes(app)
        keyRoutes(app)

        route("{...}") {
            handle { throw notFound("There is no such endpoint: ${call.request.local.uri}") }
        }
    }
}
