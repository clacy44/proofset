package io.github.clacy44.creative.studio.api

import io.github.clacy44.creative.pipeline.model.InputProblem
import io.github.clacy44.creative.pipeline.model.InvalidInputException
import io.github.clacy44.creative.pipeline.storage.ObjectStoreException
import io.github.clacy44.creative.pipeline.template.layout.LayoutFailure
import io.github.clacy44.creative.studio.mapStrings
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.workspace.UnsafePathException
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.log
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.PayloadTooLargeException
import io.ktor.server.plugins.UnsupportedMediaTypeException
import io.ktor.server.plugins.statuspages.StatusPagesConfig
import io.ktor.server.response.respondText
import io.ktor.util.cio.ChannelWriteException
import io.ktor.utils.io.ClosedByteChannelException
import java.io.IOException
import java.nio.channels.ClosedChannelException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

fun badRequest(message: String, details: JsonObject? = null) = ApiException(
    status = HttpStatusCode.BadRequest,
    code = "bad_request",
    message = message,
    details = details
)

/** 400 whose one problem is also given as a field and a kind: details.issues holds [issue] alone. */
fun badRequest(message: String, issue: InputProblem) = badRequest(
    message,
    buildJsonObject { put("issues", issuesJson(listOf(issue))) }
)

fun notFound(message: String) = ApiException(HttpStatusCode.NotFound, "not_found", message)

/**
 * 422 cannot_cut_out: the studio could not remove the background of a picture; [sentence] says why, in words for the
 * person who chose it.
 */
fun cannotCutOut(sentence: String) = ApiException(HttpStatusCode.UnprocessableEntity, "cannot_cut_out", sentence)

/** The code of [photoroomFailed]. */
const val PHOTOROOM_FAILED_CODE = "photoroom_failed"

/**
 * 502 photoroom_failed: Photoroom could not cut a picture out, or its answer could not be used; [sentence] says why and
 * whether an image of the account was used.
 */
fun photoroomFailed(sentence: String) = ApiException(HttpStatusCode.BadGateway, PHOTOROOM_FAILED_CODE, sentence)

/**
 * 409 with one of the codes: conflict, revision_conflict, asset_in_use, brand_in_use, blocking_issues,
 * not_reviewed, ...
 */
fun conflict(code: String, message: String, details: JsonObject? = null) = ApiException(
    status = HttpStatusCode.Conflict,
    code = code,
    message = message,
    details = details
)

/** 422 with the pipeline validators' own wording under details.problems. */
fun invalid(message: String, problems: List<String>) =
    ApiException(
        status = HttpStatusCode.UnprocessableEntity,
        code = "invalid",
        message = message,
        details = buildJsonObject { putJsonArray("problems") { problems.forEach { add(JsonPrimitive(it)) } } }
    )

/**
 * 422 with the problems as the pipeline's validators word them under details.problems and, parallel to them, each with
 * its field and kind under details.issues (`issues[i].message` is `problems[i]`).
 */
@JvmName("invalidWithIssues")
fun invalid(message: String, issues: List<InputProblem>) =
    ApiException(
        status = HttpStatusCode.UnprocessableEntity,
        code = "invalid",
        message = message,
        details = buildJsonObject {
            putJsonArray("problems") { issues.forEach { add(JsonPrimitive(it.message)) } }
            put("issues", issuesJson(issues))
        }
    )

/**
 * [invalid] for what the pipeline's loaders threw: with issues when the exception carries one for every problem, else
 * with the sentences alone.
 */
fun invalid(message: String, e: InvalidInputException): ApiException {
    val hasIssues = e.issues.isNotEmpty() && e.issues.size == e.problems.size

    return if (hasIssues) invalid(message, e.issues) else invalid(message, e.problems)
}

private fun issuesJson(issues: List<InputProblem>) = studioJson.encodeToJsonElement(
    ListSerializer(InputProblem.serializer()),
    issues
)

/** 422 for a creative the template could not lay out: details.failure is the LayoutFailure. */
fun layoutFailure(failure: LayoutFailure) =
    ApiException(
        status = HttpStatusCode.UnprocessableEntity,
        code = "invalid",
        message = "This creative cannot be laid out: ${failure.reason}",
        details = buildJsonObject {
            put("failure", studioJson.encodeToJsonElement(LayoutFailure.serializer(), failure))
        }
    )

/** 409 revision_conflict, with the current revision under details.currentRevision. */
fun revisionConflict(currentRevision: Long) =
    conflict(
        "revision_conflict",
        "This creative changed since you opened it; revision $currentRevision is current.",
        buildJsonObject { put("currentRevision", currentRevision) }
    )

private suspend fun ApplicationCall.fail(
    status: HttpStatusCode,
    code: String,
    message: String,
    details: JsonObject? = null,
    hide: (String) -> String = { it }
) {
    // A refusal for size is sent after the rest of the body has been taken in, so the client has finished sending when
    // it reads it.
    if (status == HttpStatusCode.PayloadTooLarge)
        drainRequestBody()

    // Written as text, not through content negotiation: a request that asks for "Accept: image/png" must still get the
    // JSON envelope.
    respondText(
        studioJson.encodeToString(
            ErrorEnvelope.serializer(),
            ErrorEnvelope(ErrorBody(code, hide(message), details?.mapStrings(hide)))
        ),
        ContentType.Application.Json,
        status
    )
}

private val goneMessage = Regex("(?i)broken pipe|connection reset|connection was aborted|forcibly closed|connection abort|stream closed")

/**
 * True when [e] (or what caused it) says the client's side of the connection closed while the server was writing to it:
 * a closed or reset channel, a failed write to it. Anything else, an IOException that is the server's own (a file it
 * could not read) included, is not.
 */
fun clientWentAway(e: Throwable): Boolean {
    var cause: Throwable? = e
    var depth = 0

    while (cause != null && depth++ < 8) {
        if (cause is ClosedByteChannelException || cause is ChannelWriteException || cause is ClosedChannelException)
            return true

        if (cause is IOException && cause.message?.let { goneMessage.containsMatchIn(it) } == true)
            return true

        cause = cause.cause?.takeIf { it !== cause }
    }

    return false
}

/**
 * Maps exceptions to the error envelope. An unexpected one is answered generically and logged with its stack trace
 * here only.
 */
fun StatusPagesConfig.installErrorMapping(hide: (String) -> String = { it }) {
    exception<ApiException> { call, e ->
        call.fail(
            status = e.status,
            code = e.code,
            message = e.message ?: "",
            details = e.details,
            hide = hide
        )
    }
    exception<ObjectStoreException> { call, e ->
        call.fail(
            status = HttpStatusCode.ServiceUnavailable,
            code = "storage_unavailable",
            message = e.message ?: "Amazon S3 cannot be used.",
            hide = hide
        )
    }
    exception<UnsafePathException> { call, _ ->
        call.fail(HttpStatusCode.BadRequest, "bad_request", "That name cannot be used in a path.")
    }
    exception<BadRequestException> { call, _ ->
        call.fail(HttpStatusCode.BadRequest, "bad_request", "The request is malformed or does not match what this endpoint expects.")
    }
    exception<SerializationException> { call, _ ->
        call.fail(HttpStatusCode.BadRequest, "bad_request", "The request body is not valid for this endpoint.")
    }
    exception<PayloadTooLargeException> { call, _ ->
        call.fail(HttpStatusCode.PayloadTooLarge, "too_large", "The request is too large.")
    }
    exception<UnsupportedMediaTypeException> { call, _ ->
        call.fail(HttpStatusCode.UnsupportedMediaType, "unsupported_media", "That kind of file is not supported.")
    }
    exception<Throwable> { call, e ->
        // A client that went away (a tab closed mid-stream, a download cancelled) is the ordinary end of an answer, not
        // an error of the server: nothing can be sent to it, so nothing is answered and nothing is logged above debug
        // level. This is the one place that decides it.
        if (clientWentAway(e)) {
            call.application.log.debug("The client went away during ${call.request.local.method.value} ${call.request.local.uri}: ${e.javaClass.simpleName}")
            return@exception
        }

        call.application.log.error("Unhandled error on ${call.request.local.method.value} ${call.request.local.uri}", e)
        call.fail(HttpStatusCode.InternalServerError, "internal", "Something went wrong on the server. The details are in the server log.")
    }
}

/**
 * 409 for a campaign whose brand kit has been deleted: the campaign cannot be drawn, reviewed, produced or exported
 * until it has a kit again.
 */
fun missingBrandKit(brandId: String) =
    conflict(
        "brand_kit_missing",
        "The brand kit \"$brandId\" of this campaign no longer exists, so this cannot be done. Make a new campaign with another brand kit, or create a kit with that id again."
    )
