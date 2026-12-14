package io.github.clacy44.creative.studio.keys.routes

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.RequestGuard
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.conflict
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.api.receiveLimitedText
import io.github.clacy44.creative.studio.keys.KeyLock
import io.github.clacy44.creative.studio.keys.NO_PROBE_SENTENCE
import io.github.clacy44.creative.studio.keys.ProviderKey
import io.github.clacy44.creative.studio.keys.checkKey
import io.github.clacy44.creative.studio.keys.keyProblem
import io.github.clacy44.creative.studio.keys.model.KeySettingsView
import io.github.clacy44.creative.studio.keys.model.KeySource
import io.github.clacy44.creative.studio.keys.model.ProviderKeyView
import io.github.clacy44.creative.studio.keys.model.SaveKeyRequest
import io.github.clacy44.creative.studio.keys.providerKeyOf
import io.github.clacy44.creative.studio.keys.usableKey
import io.github.clacy44.creative.studio.studioJson
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.createRouteScopedPlugin
import io.ktor.server.request.contentType
import io.ktor.server.request.httpMethod
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route

/** The methods that change nothing, which the key routes' origin checks let through. */
private val safeMethods = setOf(HttpMethod.Get, HttpMethod.Head, HttpMethod.Options)

/** The refusal the key routes answer with: [message] under [code] with [status]. */
private fun refusal(status: HttpStatusCode, code: String, message: String) = ApiException(status, code, message)

/**
 * The checks the key routes make on top of [RequestGuard], for defense in depth (the guard alone already refuses
 * another page's request): no answer is kept by a cache, no request has a query string (a key is never in an address),
 * and a request that changes something is refused unless it names exactly the studio's own origin (the Origin header,
 * when there is one, is
 * "http://" and the Host header) and, when the browser says what kind of page asked, a page of the same origin. The 403
 * says [KeyRouteGuardConfig.refusal], which is the sentence for keys unless the route names another.
 */
internal val KeyRouteGuard = createRouteScopedPlugin("KeyRouteGuard", ::KeyRouteGuardConfig) {
    val sentence = pluginConfig.refusal

    onCall { call ->
        call.response.header(HttpHeaders.CacheControl, "no-store")

        if (call.request.queryParameters.entries().isNotEmpty() || call.request.local.uri.contains('?'))
            throw badRequest("These routes take no query string.")

        if (call.request.httpMethod in safeMethods)
            return@onCall

        val origin = call.request.headers[HttpHeaders.Origin]
        @Suppress("HttpUrlsUsage") // The Host header is the studio's own loopback address, served without TLS.
        val ownOrigin = "http://" + call.request.headers[HttpHeaders.Host]

        if (origin != null && !origin.equals(ownOrigin, ignoreCase = true))
            throw refusal(HttpStatusCode.Forbidden, "forbidden", sentence)

        val fetchSite = call.request.headers["Sec-Fetch-Site"]?.trim()?.lowercase()

        if (fetchSite != null && fetchSite != "same-origin")
            throw refusal(HttpStatusCode.Forbidden, "forbidden", sentence)
    }
}

/** The provider named by the route, or 404 with a sentence that does not repeat what the address said. */
private fun ApplicationCall.provider(): ProviderKey {
    val found = providerKeyOf(parameters["provider"].orEmpty())

    if (found == null) {
        val ids = ProviderKey.entries.map { it.id }
        val names = ids.dropLast(1).joinToString(", ") + " and " + ids.last()
        throw notFound("There is no such provider. Keys can be set for $names.")
    }

    return found
}

/**
 * The view of [key] as the studio can give it: the store's, or for a studio with no store the settings it was built
 * with, read-only.
 */
private fun StudioApp.viewOf(key: ProviderKey, lock: KeyLock?): ProviderKeyView {
    val store = keyStore

    if (store != null)
        return store.view(key, lock?.sentence)

    val value = providerService.setting(key.setting)

    return ProviderKeyView(
        provider = key.id,
        name = key.label,
        setting = key.setting,
        configured = !value.isNullOrBlank(),
        usable = usableKey(value),
        source = if (value.isNullOrBlank()) KeySource.NONE else KeySource.ENVIRONMENT,
        editable = false,
        lockedReason = lock?.sentence,
        fileAlsoHolds = false,
        version = 0
    )
}

/**
 * The key the request body holds. The body is read here and decoded with a fixed sentence for every failure: neither it
 * nor any message of the decoder is passed on, so a refusal never quotes the typed text.
 */
private suspend fun ApplicationCall.typedKey(): String {
    val contentType = request.contentType().withoutParameters()

    if (contentType != ContentType.Application.Json)
        throw refusal(HttpStatusCode.UnsupportedMediaType, "unsupported_media", "The key must be sent as JSON.")

    val text = receiveLimitedText()

    val body = try {
        studioJson.decodeFromString(SaveKeyRequest.serializer(), text)
    } catch (_: IllegalArgumentException) {
        throw badRequest("The request body must be {\"key\": \"…\"} with the key as text.")
    }

    keyProblem(body.key)?.let { throw badRequest(it) }

    return body.key
}

/** Throws the 409 of [lock], when there is one. */
internal fun refuseWhenLocked(lock: KeyLock?) {
    if (lock != null)
        throw conflict(lock.code, lock.sentence)
}

/**
 * The settings routes for provider keys, under /api/settings/keys: the state of every key (never the key), save,
 * remove, and check against the provider. Every answer is "Cache-Control: no-store", and no sentence, error or log line
 * holds the key or a part of it.
 */
fun Route.keyRoutes(app: StudioApp) {
    route("/settings/keys") {
        install(KeyRouteGuard)

        get {
            val lock = app.providerService.keyLockOf(app.workspace.root, app.config)
            call.respond(KeySettingsView(ProviderKey.entries.map { app.viewOf(it, lock) }))
        }

        route("{provider}") {
            put {
                val key = call.provider()
                val value = call.typedKey()
                refuseWhenLocked(app.providerService.keyLockOf(app.workspace.root, app.config))

                val store = checkNotNull(app.keyStore) { "a lock was not raised for a studio with no key store" }
                call.respond(store.save(key, value))
            }

            delete {
                val key = call.provider()
                refuseWhenLocked(app.providerService.keyLockOf(app.workspace.root, app.config))

                val store = checkNotNull(app.keyStore) { "a lock was not raised for a studio with no key store" }
                call.respond(store.remove(key))
            }

            post("check") {
                val key = call.provider()
                val store = app.keyStore ?: throw conflict("provider_unavailable", NO_PROBE_SENTENCE)

                call.respond(checkKey(store, key, app.providerService.secretValues()))
            }
        }

        route("{...}") {
            handle { throw notFound("There is no such key route.") }
        }
    }
}
