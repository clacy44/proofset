package io.github.clacy44.creative.studio.design.routes

import io.github.clacy44.creative.pipeline.template.plan.codec.PLAN_NESTING_PROBLEM
import io.github.clacy44.creative.pipeline.template.plan.codec.jsonNestingExceeds
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.decodeBody
import io.github.clacy44.creative.studio.api.receiveBodyOr
import io.github.clacy44.creative.studio.api.receiveLimitedText
import io.github.clacy44.creative.studio.api.requireSlug
import io.github.clacy44.creative.studio.api.slug
import io.github.clacy44.creative.studio.design.choices.layoutChoices
import io.github.clacy44.creative.studio.design.library.layoutRefused
import io.github.clacy44.creative.studio.design.model.GenerateLayoutsRequest
import io.github.clacy44.creative.studio.design.model.ImportLayoutRequest
import io.github.clacy44.creative.studio.design.model.LayoutStatus
import io.github.clacy44.creative.studio.design.model.MadeLayoutPage
import io.github.clacy44.creative.studio.design.model.ReusableLayoutPage
import io.github.clacy44.creative.studio.design.store.isMadeLayoutId
import io.github.clacy44.creative.studio.picture.model.JobStarted
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route

/**
 * The deepest nesting an import body may have: the plan's own limit is 16 levels, and the body holds it one level down;
 * a body deeper than this is not decoded.
 */
private const val MAX_IMPORT_NESTING = 32

/** A made layout's id from the path: its own form, or a 400 that names the parameter. */
private fun ApplicationCall.layoutId(): String {
    val id = parameters["layoutId"]

    if (id == null || !isMadeLayoutId(id))
        throw badRequest("The \"layoutId\" parameter is not valid.")

    return id
}

private fun statusOf(raw: String?): LayoutStatus? = when (raw) {
    null -> null
    "candidate" -> LayoutStatus.CANDIDATE
    "accepted" -> LayoutStatus.ACCEPTED
    "rejected" -> LayoutStatus.REJECTED
    else -> throw badRequest("The \"status\" parameter must be candidate, accepted or rejected, but is \"${raw.take(20)}\".")
}

/**
 * Layouts made by a model or imported from a plan file. Generating answers 202 with the job to watch; importing answers
 * 201 with the candidate or 422 layout_refused with the sentences that say why; listing the accepted designs of other
 * brands answers them (GET reusable), and taking one into the campaign (POST from/{layoutId}) answers 201 with the new
 * accepted design or 422 layout_refused as an import does; accepting and rejecting answer the layout; deleting answers
 * 204; the choices answer which style goes with which density (GET choices). Every mistake a request can contain is
 * answered before any work starts.
 */
fun Route.layoutRoutes(app: StudioApp) {
    route("/campaigns/{campaignId}/layouts") {
        post("/generate") {
            val campaignId = call.slug("campaignId")
            val request = call.receiveBodyOr { GenerateLayoutsRequest() }
            call.respond(HttpStatusCode.Accepted, JobStarted(app.layoutDesign.start(campaignId, request).id))
        }

        get("/reusable") {
            call.respond(ReusableLayoutPage(app.layoutLibrary.reuse.list(call.slug("campaignId"))))
        }

        post("/from/{layoutId}") {
            val campaignId = call.slug("campaignId")
            call.respond(HttpStatusCode.Created, app.layoutLibrary.reuse.take(campaignId, call.layoutId()))
        }

        post {
            val campaignId = call.slug("campaignId")
            val text = call.receiveLimitedText()

            // The decoder recurses, so a body nested past what any plan may be is refused before it is decoded.
            if (jsonNestingExceeds(text, MAX_IMPORT_NESTING))
                throw layoutRefused(listOf(PLAN_NESTING_PROBLEM))

            val request = decodeBody<ImportLayoutRequest>(text)
            call.respond(HttpStatusCode.Created, app.layoutLibrary.import(campaignId, request))
        }
    }

    route("/layouts") {
        get("/choices") { call.respond(layoutChoices()) }

        get {
            val campaignId = call.request.queryParameters["campaignId"]?.let { requireSlug("campaignId", it) }
            val status = statusOf(call.request.queryParameters["status"])
            call.respond(MadeLayoutPage(app.layoutLibrary.list(campaignId, status)))
        }

        post("/{layoutId}/accept") { call.respond(app.layoutLibrary.accept(call.layoutId())) }

        post("/{layoutId}/reject") { call.respond(app.layoutLibrary.reject(call.layoutId())) }

        delete("/{layoutId}") {
            app.layoutLibrary.delete(call.layoutId())
            call.respond(HttpStatusCode.NoContent)
        }
    }
}
