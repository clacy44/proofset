package io.github.clacy44.creative.studio.keys.routes

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.api.receiveLimitedText
import io.github.clacy44.creative.studio.keys.ModelLists
import io.github.clacy44.creative.studio.keys.ModelSetting
import io.github.clacy44.creative.studio.keys.changeProblem
import io.github.clacy44.creative.studio.keys.model.ModelChoicesRequest
import io.github.clacy44.creative.studio.keys.model.SaveModelSettingsRequest
import io.github.clacy44.creative.studio.keys.modelChoices
import io.github.clacy44.creative.studio.keys.modelSettingOf
import io.github.clacy44.creative.studio.keys.modelSettingsView
import io.github.clacy44.creative.studio.studioJson
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.contentType
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The 403 the model settings routes answer a request from another page with. */
private const val MODEL_REFUSAL = "Model settings can be changed only from the studio's own pages."

/** 400: the body is not {"changes": {...}}; it quotes nothing of what was sent. */
private const val BODY_SENTENCE = "The request body must be {\"changes\": {\"NAME\": \"value\" or null}}."

/** 400: the body of a request for a list is not {"setting": "NAME"} with an optional "refresh"; it quotes nothing of what was sent. */
private const val CHOICES_BODY_SENTENCE = "The request body must be {\"setting\": \"NAME\"}, with \"refresh\": true to ask again."

/** 400: the body has no change in it. */
private const val NO_CHANGE_SENTENCE = "Send at least one change."

/** 400: a name that is not one of the eight settings. */
private const val UNKNOWN_SETTING_SENTENCE = "Only the model settings can be changed here."

/**
 * The changes the request body holds, every one of them checked, and the setting each name stands for. The body is read
 * here and decoded with a fixed sentence for every failure, and every refusal is a fixed sentence that quotes nothing
 * that was sent; a refusal of a value names the setting in details.setting. [secrets] are the key values the studio holds.
 */
private suspend fun ApplicationCall.typedChanges(secrets: Collection<String>): Map<ModelSetting, String?> {
    val text = jsonText()

    val body = try {
        studioJson.decodeFromString(SaveModelSettingsRequest.serializer(), text)
    } catch (_: IllegalArgumentException) {
        throw badRequest(BODY_SENTENCE)
    }

    if (body.changes.isEmpty())
        throw badRequest(NO_CHANGE_SENTENCE)

    val named = body.changes.mapKeys { (name, _) -> modelSettingOf(name) ?: throw badRequest(UNKNOWN_SETTING_SENTENCE) }

    for ((setting, value) in named)
        value?.let { setting.changeProblem(it, secrets) }?.let { sentence ->
            throw badRequest(sentence, buildJsonObject { put("setting", setting.setting) })
        }

    return named
}

/** The request a person's page sends to ask for the list of one model setting; every failure has a fixed sentence. */
private suspend fun ApplicationCall.choicesRequest(): ModelChoicesRequest {
    val text = jsonText()

    return try {
        studioJson.decodeFromString(ModelChoicesRequest.serializer(), text)
    } catch (_: IllegalArgumentException) {
        throw badRequest(CHOICES_BODY_SENTENCE)
    }
}

/** The body of the request as text, which must be sent as JSON (415 unsupported_media otherwise). */
private suspend fun ApplicationCall.jsonText(): String {
    if (request.contentType().withoutParameters() != ContentType.Application.Json)
        throw ApiException(HttpStatusCode.UnsupportedMediaType, "unsupported_media", "The model settings must be sent as JSON.")

    return receiveLimitedText()
}

/**
 * The settings routes of the models, under /api/settings/models: what every model setting is now (never a key), one
 * save of any of them, and the list of models a provider offers for one of them (asked of the provider only when a
 * person opens the list or presses Refresh, and kept a few minutes). They sit behind the same guard as the key routes ([KeyRouteGuard]): every answer is
 * "Cache-Control: no-store", no request has a query string, and a request that changes something must come from the
 * studio's own page. No sentence, error or log line holds a key or a part of one.
 */
fun Route.modelRoutes(app: StudioApp) {
    val lists = app.keyStore?.lister?.let { ModelLists(it) }

    route("/settings/models") {
        install(KeyRouteGuard) { refusal = MODEL_REFUSAL }

        get {
            call.respond(modelSettingsView(app, app.providerService.keyLockOf(app.workspace.root, app.config)))
        }

        put {
            val changes = call.typedChanges(app.providerService.secretValues())
            refuseWhenLocked(app.providerService.keyLockOf(app.workspace.root, app.config))

            val store = checkNotNull(app.keyStore) { "a lock was not raised for a studio with no key store" }
            store.saveSettings(changes.mapKeys { (setting, _) -> setting.setting })

            call.respond(modelSettingsView(app, null))
        }

        post("choices") {
            val request = call.choicesRequest()

            call.respond(modelChoices(app.keyStore, lists, request, app.providerService.secretValues()))
        }

        route("{...}") {
            handle { throw notFound("There is no such model settings route.") }
        }
    }
}
