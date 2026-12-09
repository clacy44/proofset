package io.github.clacy44.creative.studio.workspace.routes

import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.studioJson
import io.ktor.http.ContentType
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * GET /api/storage: where the studio keeps what it saves. {"mode":"s3","location":"s3://bucket/prefix"} when a bucket
 * is set, else {"mode":"local","location":null}. The location is always present, null included, so that the pages can
 * rely on the shape.
 */
fun Route.storageRoutes(app: StudioApp) {
    get("/storage") {
        val location = app.storageLocation
        val mode = JsonPrimitive(if (location == null) "local" else "s3")
        val locationValue = location?.let { JsonPrimitive(it) } ?: JsonNull
        val body = JsonObject(mapOf("mode" to mode, "location" to locationValue))

        call.respondText(studioJson.encodeToString(JsonObject.serializer(), body), ContentType.Application.Json)
    }
}
