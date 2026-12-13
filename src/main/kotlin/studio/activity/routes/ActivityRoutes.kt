package io.github.clacy44.creative.studio.activity.routes

import io.github.clacy44.creative.studio.activity.model.JobIdsRequest
import io.github.clacy44.creative.studio.activity.model.JobOrigin
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.isPrefixedId
import io.github.clacy44.creative.studio.api.receiveBody
import io.github.clacy44.creative.studio.api.requireJobId
import io.github.clacy44.creative.studio.job.MAX_ACTIVE_JOBS
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put

private val sincePosition = Regex("\\d+")

private const val SINCE_PROBLEM =
    "The \"since\" parameter must be job ids, each with the number of the last event held, like job_k2m9q4x1c8p7:12, separated by commas, at most $MAX_ACTIVE_JOBS of them."

/**
 * The activity feed (what is running and what ended lately, for every campaign), where a job was started from, and the
 * two calls that mark jobs seen or dismissed.
 */
fun Route.activityRoutes(app: StudioApp) {
    val activity = app.activity

    get("/activity") { call.respond(activity.page(sinceOf(call.request.queryParameters["since"]))) }

    put("/jobs/{jobId}/origin") {
        val jobId = requireJobId(call.parameters["jobId"])
        activity.setOrigin(jobId, call.receiveBody<JobOrigin>())
        call.respond(HttpStatusCode.NoContent)
    }

    post("/activity/seen") {
        activity.markSeen(call.receiveBody<JobIdsRequest>().jobIds)
        call.respond(HttpStatusCode.NoContent)
    }

    post("/activity/dismiss") {
        activity.dismiss(call.receiveBody<JobIdsRequest>().jobIds)
        call.respond(HttpStatusCode.NoContent)
    }
}

/**
 * The positions of the since parameter: "jobId:seq" pairs separated by commas, at most [MAX_ACTIVE_JOBS], each job id
 * valid and named once, each seq a whole number from 0 that an Int holds. No parameter, or an empty one, is no positions; anything else is
 * a 400 with one sentence.
 */
private fun sinceOf(text: String?): Map<String, Int> {
    if (text.isNullOrEmpty())
        return emptyMap()

    val pairs = text.split(',')

    if (pairs.size > MAX_ACTIVE_JOBS)
        throw badRequest(SINCE_PROBLEM)

    val since = LinkedHashMap<String, Int>()

    for (pair in pairs) {
        val id = pair.substringBefore(':')
        val position = pair.substringAfter(':', "")
        val seq = if (sincePosition.matches(position)) position.toIntOrNull() else null

        if (!isPrefixedId(id, "job") || seq == null || id in since)
            throw badRequest(SINCE_PROBLEM)

        since[id] = seq
    }

    return since
}
