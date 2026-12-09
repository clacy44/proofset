package io.github.clacy44.creative.studio.export.routes

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.attachment
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.api.receiveBody
import io.github.clacy44.creative.studio.api.requireExportId
import io.github.clacy44.creative.studio.api.slug
import io.github.clacy44.creative.studio.export.model.ExportRequest
import io.github.clacy44.creative.studio.export.model.ExportStarted
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.http.content.LocalFileContent
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import java.nio.file.Files
import java.nio.file.Path

/**
 * G.2 exports: start one (a job; 202 with its id), list a campaign's exports newest first, read one record, download
 * its ZIP. The ZIP is found from the record's own file name, which must be a plain name inside the export's folder.
 */
fun Route.exportRoutes(app: StudioApp) {
    route("/campaigns/{campaignId}/exports") {
        post {
            val campaignId = call.slug("campaignId")
            val request = call.receiveBody<ExportRequest>()

            call.respond(HttpStatusCode.Accepted, ExportStarted(app.exporter.start(campaignId, request).id))
        }

        get {
            val campaignId = call.slug("campaignId")
            app.campaigns.require(campaignId)

            call.respond(app.exports.list(campaignId))
        }

        route("/{exportId}") {
            get {
                val campaignId = call.slug("campaignId")
                app.campaigns.require(campaignId)

                val exportId = requireExportId(call.parameters["exportId"])
                val record = app.exports.get(campaignId, exportId) ?: throw notFound("There is no such export.")
                call.respond(record)
            }

            get("/zip") {
                val campaignId = call.slug("campaignId")
                app.campaigns.require(campaignId)

                val exportId = requireExportId(call.parameters["exportId"])
                val record = app.exports.get(campaignId, exportId) ?: throw notFound("There is no such export.")
                val name = record.zip

                if (name.isEmpty() || name != Path.of(name).fileName.toString())
                    throw notFound("There is no ZIP for this export.")

                val zip = app.workspace.exportDir(campaignId, exportId).resolve(name)

                if (!Files.isRegularFile(zip))
                    throw notFound("The ZIP of this export is no longer there.")

                call.attachment(name)
                call.respond(LocalFileContent(zip.toFile(), ContentType.Application.Zip))
            }
        }
    }
}
