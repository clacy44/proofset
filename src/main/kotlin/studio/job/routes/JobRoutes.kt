package io.github.clacy44.creative.studio.job.routes

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.api.requireJobId
import io.github.clacy44.creative.studio.api.slug
import io.github.clacy44.creative.studio.job.StreamItem
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.studioJson
import io.ktor.http.ContentType
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondTextWriter
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private fun statusText(status: JobStatus) = studioJson
    .encodeToJsonElement(JobStatus.serializer(), status)
    .toString()
    .trim('"')

/**
 * G.2 jobs: a campaign's job list (without events), one job, its event stream and its cancellation. The stream is
 * text/event-stream: each event is "id: <seq>", "event: <type>", "data: <JobEvent JSON>"; a request with Last-Event-ID
 * gets only the events after that number; a comment line is sent whenever nothing happened for 15 seconds; "event: end"
 * closes it after the job has ended.
 */
fun Route.jobRoutes(app: StudioApp) {
    val runner = app.jobRunner

    get("/campaigns/{campaignId}/jobs") {
        val campaignId = call.slug("campaignId")
        app.campaigns.require(campaignId)
        call.respond(runner.forCampaign(campaignId).map { it.copy(events = emptyList()) })
    }

    route("/jobs/{jobId}") {
        get {
            val job = runner.find(requireJobId(call.parameters["jobId"])) ?: throw notFound("There is no such job.")
            call.respond(job)
        }

        post("/cancel") { call.respond(runner.cancel(requireJobId(call.parameters["jobId"]))) }

        get("/events") {
            val jobId = requireJobId(call.parameters["jobId"])

            if (runner.find(jobId) == null)
                throw notFound("There is no such job.")

            // The id of the last event the client holds, as the browser sends it on a reconnect; anything else means
            // "from the start".
            val after = call.request.headers["Last-Event-ID"]
                ?.trim()
                ?.toIntOrNull()
                ?.coerceAtLeast(0)
                ?: 0

            call.response.header("Cache-Control", "no-cache")
            call.response.header("X-Accel-Buffering", "no")
            call.respondTextWriter(ContentType.Text.EventStream) {
                write("retry: 3000\n\n")
                flush()
                runner.watch(jobId, after) { item ->
                    when (item) {
                        is StreamItem.Event -> {
                            val data = studioJson.encodeToString(item.event)
                            write("id: ${item.event.seq}\nevent: ${item.event.type}\ndata: $data\n\n")
                        }
                        StreamItem.KeepAlive -> write(": keep-alive\n\n")
                        is StreamItem.End -> {
                            val data = buildJsonObject { put("status", statusText(item.status)) }
                            write("event: end\ndata: $data\n\n")
                        }
                    }

                    flush()
                }
            }
        }
    }
}
