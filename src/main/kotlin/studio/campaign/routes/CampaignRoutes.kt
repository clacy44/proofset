package io.github.clacy44.creative.studio.campaign.routes

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.selectFormats
import io.github.clacy44.creative.pipeline.model.Brand
import io.github.clacy44.creative.pipeline.model.InvalidInputException
import io.github.clacy44.creative.pipeline.model.parseBrief
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.attachment
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.api.invalid
import io.github.clacy44.creative.studio.api.missingBrandKit
import io.github.clacy44.creative.studio.api.receiveBody
import io.github.clacy44.creative.studio.api.receiveLimitedText
import io.github.clacy44.creative.studio.api.requireSlug
import io.github.clacy44.creative.studio.api.revisionConflictOf
import io.github.clacy44.creative.studio.api.slug
import io.github.clacy44.creative.studio.api.withBrandLock
import io.github.clacy44.creative.studio.campaign.model.BriefFields
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.CreateCampaignRequest
import io.github.clacy44.creative.studio.campaign.model.DesignMode
import io.github.clacy44.creative.studio.campaign.model.DuplicateCampaignRequest
import io.github.clacy44.creative.studio.campaign.model.UpdateCampaignRequest
import io.github.clacy44.creative.studio.campaign.nameProblem
import io.github.clacy44.creative.studio.campaign.refuseUnknownTemplate
import io.github.clacy44.creative.studio.campaign.requireCampaignSlug
import io.github.clacy44.creative.studio.design.library.withLayoutChoice
import io.github.clacy44.creative.studio.design.store.isMadeLayoutId
import io.github.clacy44.creative.studio.job.model.isActive
import io.github.clacy44.creative.studio.production.briefIssues
import io.github.clacy44.creative.studio.production.briefText
import io.github.clacy44.creative.studio.production.writeBriefFile
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.workspace.nowIso
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The deliverables of a new campaign: the brand's own list when it has one, else every preset in the default set. */
private fun defaultFormatIds(app: StudioApp, brand: Brand): List<String> {
    val all = app.formats.all()
    val chosen = try {
        selectFormats(flag = null, brand = brand, all = all)
            .map { it.id }
            .filter { id -> all.any { it.id == id } }
    } catch (_: InvalidInputException) {
        emptyList()
    }

    return chosen.ifEmpty { all.filter(Format::inDefaultSet).map { it.id } }
}

/** A direction as it is stored: trimmed, and none when blank. */
private fun directionOf(text: String?): String? = text?.trim()?.takeIf { it.isNotEmpty() }

private fun humanize(id: String): String = id.replace('-', ' ').replaceFirstChar { it.uppercase() }

/** The first of "id-2", "id-3" and so on that no campaign holds, within the length of an id. */
private fun freeCampaignId(app: StudioApp, id: String): String =
    generateSequence(2) { it + 1 }
        .map { n -> id.take(MAX_ID_LENGTH - n.toString().length - 1).trimEnd('-') + "-" + n }
        .first { !app.campaigns.exists(it) }

/**
 * The refusal of an import whose campaign id is taken: it still says the id exists, and its details name the campaign
 * that holds the id and an id that is free now, so the page can offer to import the brief under that one.
 */
private fun idTaken(app: StudioApp, id: String): ApiException =
    conflict(
        "conflict",
        "A campaign with the id \"$id\" already exists.",
        buildJsonObject {
            put("existingId", id)
            app.campaigns.read(id)?.let { put("existingName", it.name) }
            put("suggestedId", freeCampaignId(app, id))
        }
    )

/** The longest id the studio accepts (see slugProblem). */
private const val MAX_ID_LENGTH = 64

/** G.2 campaign endpoints. */
fun Route.campaignRoutes(app: StudioApp) {
    route("/campaigns") {
        get {
            val archived = when (val raw = call.request.queryParameters["archived"]) {
                null, "false" -> false
                "true" -> true
                else -> throw badRequest(
                    "The \"archived\" parameter must be true or false, but is \"${raw.take(20)}\"."
                )
            }
            val summaries = app.campaigns.all()
                .filter { it.archived == archived }
                .sortedWith(compareByDescending<Campaign> { it.updatedAt }.thenBy { it.id })
                .map { app.campaignViews.summary(it) }

            call.respond(summaries)
        }

        post {
            val request = call.receiveBody<CreateCampaignRequest>()
            val id = requireCampaignSlug("id", request.id)
            val brandId = requireCampaignSlug("brandId", request.brandId)
            val brand = app.brands.requireBrand(brandId)

            val now = nowIso()
            val campaign = Campaign(
                id = id,
                name = request.name.trim(),
                brandId = brandId,
                brief = request.brief,
                objective = request.objective,
                templateId = request.templateId ?: brand.template,
                formatIds = request.formatIds ?: defaultFormatIds(app, brand),
                copy = request.copy,
                media = request.media,
                createdAt = now,
                updatedAt = now,
                designMode = request.designMode ?: DesignMode.STANDARD,
                designDirection = directionOf(request.designDirection)
            )

            // Under the kit's own lock (the one its delete takes): no campaign is made on a kit that is being deleted.
            app.workspace.withBrandLock(campaign.brandId) {
                app.workspace.withCampaignLock(id) {
                    // A made layout is checked and the campaign written under the layouts lock too, so it cannot be
                    // rejected between the two.
                    app.workspace.withLayoutChoice(campaign.templateId) {
                        app.campaignChecks.checkCampaign(campaign)
                        app.brands.requireBrand(campaign.brandId)
                        if (app.campaigns.exists(id)) {
                            throw conflict("conflict", "A campaign with the id \"$id\" already exists.")
                        }

                        app.campaigns.write(campaign)
                        writeBriefFile(campaign, app.workspace)
                    }
                }
            }

            app.hooks.campaignSaved(null, campaign)
            call.respond(HttpStatusCode.Created, app.campaignViews.view(campaign))
        }

        post("/import") {
            val brandId = requireSlug("brandId", call.request.queryParameters["brandId"])
            val brand = app.brands.requireBrand(brandId)
            val text = call.receiveLimitedText()

            val brief = try {
                parseBrief(text)
            } catch (e: InvalidInputException) {
                throw invalid("The creative brief is not valid.", e)
            }
            val now = nowIso()

            // A person who was told the id is taken may ask for another one. Under asId the campaign, its name and its
            // stored brief.json take the new id; the uploaded brief's campaignId is not used.
            val asked = call.request.queryParameters["asId"]
            val id = asked?.let { requireSlug("asId", it) } ?: brief.campaignId
            val campaign = Campaign(
                id = id,
                name = humanize(id),
                brandId = brandId,
                brief = BriefFields(
                    market = brief.market,
                    audience = brief.audience,
                    message = brief.message,
                    translations = brief.translations,
                    products = brief.products
                ),
                templateId = brand.template,
                formatIds = defaultFormatIds(app, brand),
                createdAt = now,
                updatedAt = now
            )

            app.campaignChecks.checkCampaign(campaign)
            app.workspace.withBrandLock(campaign.brandId) {
                app.workspace.withCampaignLock(campaign.id) {
                    app.brands.requireBrand(campaign.brandId)
                    if (app.campaigns.exists(campaign.id)) throw idTaken(app, campaign.id)

                    app.campaigns.write(campaign)
                    writeBriefFile(campaign, app.workspace)
                }
            }

            app.hooks.campaignSaved(null, campaign)
            call.respond(HttpStatusCode.Created, app.campaignViews.view(campaign))
        }

        route("/{campaignId}") {
            get { call.respond(app.campaignViews.view(app.campaigns.require(call.slug("campaignId")))) }

            put {
                val id = call.slug("campaignId")
                val request = call.receiveBody<UpdateCampaignRequest>()
                if (request.campaign.id != id) {
                    throw badRequest(
                        "The campaign in the body has the id \"${request.campaign.id}\", but the address names \"$id\"."
                    )
                }

                var before: Campaign? = null
                val saved = app.workspace.withCampaignLock(id) {
                    val current = app.campaigns.require(id)
                    if (request.baseRevision != current.revision) throw revisionConflictOf("campaign", current.revision)

                    // A review and an approval are sealed to the brand kit, and the creatives were laid out for its
                    // palette and logos, so a campaign keeps the kit it was made with.
                    if (request.campaign.brandId != current.brandId) {
                        throw conflict(
                            "conflict",
                            "A campaign's brand kit cannot be changed after it is created: make a new campaign with " +
                                "the other kit."
                        )
                    }
                    if (!app.brands.exists(current.brandId)) throw missingBrandKit(current.brandId)

                    before = current
                    // Choosing a standard design is a choice that the model does not design over: the mode follows
                    // it, whatever the body says.
                    val choseStandard = request.campaign.templateId != current.templateId &&
                        builtInTemplate(request.campaign.templateId) != null
                    val next = request.campaign.copy(
                        name = request.campaign.name.trim(),
                        revision = current.revision + 1,
                        archived = current.archived,
                        seeded = current.seeded,
                        createdAt = current.createdAt,
                        updatedAt = nowIso(),
                        designMode = if (choseStandard) DesignMode.STANDARD else request.campaign.designMode,
                        designDirection = directionOf(request.campaign.designDirection)
                    )

                    // A made layout is checked and the campaign written under the layouts lock too, so it cannot be
                    // rejected between the two.
                    app.workspace.withLayoutChoice(next.templateId) {
                        app.campaignChecks.checkCampaign(next)
                        app.campaigns.write(next)
                        writeBriefFile(next, app.workspace)
                    }

                    next
                }

                app.hooks.campaignSaved(before, saved)
                call.respond(app.campaignViews.view(saved))
            }

            delete {
                val id = call.slug("campaignId")
                app.workspace.withCampaignLock(id) {
                    app.campaigns.require(id)
                    if (app.jobRunner.forCampaign(id).any { it.status.isActive }) {
                        throw conflict(
                            "conflict",
                            "A production run for this campaign is still going; wait for it or cancel it first."
                        )
                    }

                    app.campaigns.delete(id)
                    // Its job history goes with it: a campaign made later under the same id starts with none.
                    app.jobs.removeFinished(id)
                }

                call.respond(HttpStatusCode.NoContent)
            }

            post("/duplicate") {
                val sourceId = call.slug("campaignId")
                val request = call.receiveBody<DuplicateCampaignRequest>()
                val newId = requireCampaignSlug("id", request.id)
                nameProblem(request.name)?.let { throw badRequest(it.message, it) }
                val brandId = app.campaigns.require(sourceId).brandId

                // A campaign whose kit is gone cannot be made again: a copy would be one more campaign that can draw
                // nothing. The check is under the kit's lock. The source is read again under the locks: a save of it
                // may have moved it to another layout since, and it is that one that is copied.
                val copy = app.workspace.withBrandLock(brandId) {
                    app.workspace.withCampaignLock(newId) {
                        val source = app.campaigns.require(sourceId)
                        if (source.brandId != brandId) {
                            throw conflict("conflict", "The campaign changed while it was being copied; try again.")
                        }

                        val now = nowIso()
                        val copy = source.copy(
                            id = newId,
                            name = request.name.trim(),
                            revision = 0,
                            archived = false,
                            seeded = false,
                            createdAt = now,
                            updatedAt = now
                        )
                        if (!app.brands.exists(source.brandId)) throw missingBrandKit(source.brandId)

                        // A made layout is checked and the copy written under the layouts lock too, so it cannot be
                        // rejected between the two.
                        app.workspace.withLayoutChoice(copy.templateId) {
                            if (isMadeLayoutId(copy.templateId)) {
                                val accepted = app.layoutLibrary.acceptedTemplates(source.brandId).map { it.id }
                                if (copy.templateId !in accepted) refuseUnknownTemplate(copy.templateId)
                                app.campaignChecks.checkLegalLine(copy)
                            }
                            if (app.campaigns.exists(newId)) {
                                throw conflict("conflict", "A campaign with the id \"$newId\" already exists.")
                            }

                            app.campaigns.write(copy)
                            writeBriefFile(copy, app.workspace)
                            app.documents.copyAll(sourceId, newId)
                        }

                        copy
                    }
                }

                app.hooks.campaignSaved(null, copy)
                call.respond(HttpStatusCode.Created, app.campaignViews.view(copy))
            }

            post("/archive") {
                val campaign = setArchived(app = app, id = call.slug("campaignId"), archived = true)
                call.respond(app.campaignViews.view(campaign))
            }

            post("/unarchive") {
                val campaign = setArchived(app = app, id = call.slug("campaignId"), archived = false)
                call.respond(app.campaignViews.view(campaign))
            }

            get("/brief.json") {
                val campaign = app.campaigns.require(call.slug("campaignId"))
                val text = briefText(campaign)
                    ?: throw invalid(
                        "The creative brief is incomplete, so there is no brief file yet.",
                        briefIssues(campaign)
                    )

                call.attachment("${campaign.id}-brief.json")
                call.respondText(text, ContentType.Application.Json)
            }

            get("/campaign.json") {
                val campaign = app.campaigns.require(call.slug("campaignId"))
                call.attachment("${campaign.id}-campaign.json")
                call.respondText(prettyJson.encodeToString(campaign), ContentType.Application.Json)
            }
        }
    }
}

private val prettyJson = Json(studioJson) { prettyPrint = true }

private suspend fun setArchived(app: StudioApp, id: String, archived: Boolean): Campaign =
    app.workspace.withCampaignLock(id) {
        val current = app.campaigns.require(id)
        if (current.archived == archived) return@withCampaignLock current

        val next = current.copy(archived = archived, revision = current.revision + 1, updatedAt = nowIso())
        app.campaigns.write(next)

        next
    }
