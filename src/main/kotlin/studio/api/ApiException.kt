package io.github.clacy44.creative.studio.api

import io.ktor.http.HttpStatusCode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * A failure with a status and a stable [code] for the client; thrown anywhere under a route and answered by
 * [installErrorMapping].
 */
class ApiException(
    val status: HttpStatusCode,
    val code: String,
    message: String,
    val details: JsonObject? = null
) : RuntimeException(message)

@Serializable
data class ErrorBody(
    val code: String,
    val message: String,
    val details: JsonObject? = null
)

/** Every non-2xx answer: `{"error": {"code", "message", "details"?}}`. */
@Serializable
data class ErrorEnvelope(val error: ErrorBody)
