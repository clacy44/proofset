package io.github.clacy44.creative.studio.api

import io.github.clacy44.creative.studio.asset.image.MAX_UPLOAD_BYTES
import io.github.clacy44.creative.studio.font.model.MAX_FONT_BYTES
import io.github.clacy44.creative.studio.font.routes.isFontUploadPath
import io.github.clacy44.creative.studio.studioJson
import io.github.clacy44.creative.studio.workspace.CampaignLocks
import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.createRouteScopedPlugin
import io.ktor.server.request.contentLength
import io.ktor.server.request.contentType
import io.ktor.server.request.path
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.header
import io.ktor.utils.io.discard
import io.ktor.utils.io.readBuffer
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** JSON request bodies are at most 2 MB. */
const val MAX_JSON_BODY_BYTES = 2L * 1024 * 1024

/**
 * The multipart form around an upload's file (boundaries, headers and the meta field) is counted as at most this much.
 */
const val MULTIPART_OVERHEAD_BYTES = 1L * 1024 * 1024

fun tooLarge(message: String) = ApiException(HttpStatusCode.PayloadTooLarge, "too_large", message)

/** 413 for a file of more than [limit] bytes, in whole megabytes. */
fun tooLargeFile(limit: Long) = tooLarge("That file is larger than ${limit / (1024 * 1024)} MB.")

/**
 * A JSON body of more than 2 MB, or a multipart upload of more than 25 MB plus 1 MB for the form around the file (for
 * a font, more than 10 MB plus 1 MB, with the sentence of a font that is too large), is refused from its declared length before any route reads it (every route under /api gets this). A body that
 * declares no length is limited while it is read ([receiveLimitedText], and readLimited for the upload's file part).
 */
val BodyLimit = createRouteScopedPlugin("BodyLimit") {
    onCall { call ->
        val multipart = call.request.contentType().match(ContentType.MultiPart.FormData)

        // A multipart body of unknown length would be read into memory before any size could be checked.
        if (multipart && call.request.contentLength() == null)
            throw ApiException(HttpStatusCode.LengthRequired, "length_required", "An upload must say how long it is (a Content-Length header).")

        val declared = call.request.contentLength() ?: return@onCall

        if (multipart && isFontUploadPath(call.request.path())) {
            if (declared > MAX_FONT_BYTES + MULTIPART_OVERHEAD_BYTES)
                throw tooLargeFile(MAX_FONT_BYTES)
        } else if (multipart && declared > MAX_UPLOAD_BYTES + MULTIPART_OVERHEAD_BYTES)
            throw tooLarge("That upload is larger than 25 MB.")

        if (!multipart && declared > MAX_JSON_BODY_BYTES)
            throw tooLarge("The request body is larger than 2 MB.")
    }
}

/**
 * What is taken in and thrown away of a refused body before the refusal is sent: a browser or proxy needs its request
 * finished to show the answer.
 */
const val DRAIN_LIMIT_BYTES = 128L * 1024 * 1024
private const val DRAIN_TIMEOUT_MS = 30_000L

/**
 * Reads and discards what is left of the request body, at most [DRAIN_LIMIT_BYTES] and for at most 30 seconds, and
 * never fails. A 413 sent while the client is still sending ends the exchange badly for browsers (and the proxy of the
 * dev server): the request is unfinished when the answer arrives, so the answer is lost to a network error. Past the
 * cap the answer is sent anyway.
 */
suspend fun ApplicationCall.drainRequestBody() {
    try {
        withTimeoutOrNull(DRAIN_TIMEOUT_MS.milliseconds) { receiveChannel().discard(DRAIN_LIMIT_BYTES) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // The body was already consumed, or the client went away: nothing is left to take in.
    }
}

/** Reads the request body as UTF-8 text, refusing more than [limit] bytes without reading the rest. */
suspend fun ApplicationCall.receiveLimitedText(limit: Long = MAX_JSON_BODY_BYTES): String {
    val declared = request.contentLength()

    if (declared != null && declared > limit)
        throw tooLarge("The request body is larger than ${limit / (1024 * 1024)} MB.")

    val bytes = receiveChannel().readBuffer(limit + 1).readByteArray()

    if (bytes.size > limit)
        throw tooLarge("The request body is larger than ${limit / (1024 * 1024)} MB.")

    return bytes.toString(Charsets.UTF_8)
}

/**
 * Decodes [text] with [json] (the studio's strict Json unless another is given, the document model's for a body that
 * holds layers); a malformed body or an unknown key is a 400 saying what was wrong. A [SerializationException] is an
 * [IllegalArgumentException], so one catch serves both.
 */
inline fun <reified T> decodeBody(text: String, json: Json = studioJson): T = try {
    json.decodeFromString<T>(text)
} catch (e: IllegalArgumentException) {
    throw badRequest("The request body is not valid for this endpoint: " + bodyProblem(e))
}

private val bodyPathPattern = Regex("at path: \\$\\.?(\\S*)")
private val requiredFieldPattern = Regex("Field '([^']+)' is required")
private val fieldNamePattern = Regex("Field '([^']+)'")
private val requiredFieldsPattern = Regex("Fields \\[(.*?)] are required")
private val fieldListPattern = Regex("Fields \\[(.*?)]")
private val unknownKeyPattern = Regex("unknown key '([^']+)'")
private val unknownChoicePattern = Regex("does not contain element with name '([^']*)'")
private val choiceNamePattern = Regex("name '([^']*)'")
private val classNamePattern = Regex("\\b[a-z][a-z0-9]*(\\.[a-z][a-z0-9]*){2,}\\.[A-Z]\\w*")

/** [name] with the path the serializer gave in front of it, when there is one. */
private fun namedAt(name: String, where: String?) = if (where == null) name else "$where.$name"

private fun missingFieldSentence(first: String, where: String?): String {
    val name = fieldNamePattern.find(first)!!.groupValues[1]

    return "The field \"${namedAt(name, where)}\" is missing."
}

private fun missingFieldsSentence(first: String, where: String?): String {
    val names = fieldListPattern.find(first)!!.groupValues[1].split(",")
    val quoted = names.joinToString(", ") { "\"" + namedAt(it.trim(), where) + "\"" }

    return "These fields are missing: $quoted."
}

private fun unknownKeySentence(first: String, where: String?): String {
    val name = unknownKeyPattern.find(first)!!.groupValues[1]

    return "The field \"${namedAt(name, where)}\" is not one this endpoint accepts."
}

private fun unknownChoiceSentence(first: String, where: String?): String {
    val choice = choiceNamePattern.find(first)!!.groupValues[1].take(40)
    val inName = where?.let { " for \"$it\"" }.orEmpty()

    return "The value \"$choice\" is not one of the choices$inName."
}

private fun String.isMalformedJson(): Boolean = startsWith("Expected") || startsWith("Unexpected JSON token") || contains("Failed to parse") || contains("Unexpected EOF")

/**
 * What was wrong with a request body, in a plain sentence that names the field when the serializer says which: never
 * the serializer's own text, which carries the names of this program's classes and its settings.
 */
fun bodyProblem(e: Exception): String {
    val first = e.message?.lineSequence()?.first().orEmpty()
    val where = bodyPathPattern.find(first)?.groupValues?.get(1)?.takeIf { it.isNotEmpty() }
    val inField = where?.let { " in \"$it\"" }.orEmpty()

    return when {
        requiredFieldPattern.containsMatchIn(first) -> missingFieldSentence(first, where)
        requiredFieldsPattern.containsMatchIn(first) -> missingFieldsSentence(first, where)
        unknownKeyPattern.containsMatchIn(first) -> unknownKeySentence(first, where)
        unknownChoicePattern.containsMatchIn(first) -> unknownChoiceSentence(first, where)
        first.contains("polymorphic scope") -> "A kind of layer (or other typed item) named in the body is not one this endpoint knows$inField."
        first.isMalformedJson() -> "The body is not the JSON this endpoint expects$inField."
        classNamePattern.containsMatchIn(first) -> "A value in the body is not allowed$inField."
        first.isBlank() -> "The body is not valid JSON."
        else -> first.take(160)
    }
}

/** The JSON body of the request as a [T] read with [json], limited to 2 MB. */
suspend inline fun <reified T> ApplicationCall.receiveBody(json: Json = studioJson): T = decodeBody(receiveLimitedText(), json)

/**
 * Like [receiveBody], but a body that is empty or only white space is [default]: a request whose every field is
 * optional may be sent with no body.
 */
suspend inline fun <reified T> ApplicationCall.receiveBodyOr(json: Json = studioJson, default: () -> T): T {
    val text = receiveLimitedText()
    return if (text.isBlank()) default() else decodeBody(text, json)
}

/** Characters safe in a download name; anything else becomes an underscore. */
fun safeDownloadName(name: String): String {
    val safe = name.map { if (it.code in 0x20..0x7E && it !in "\"\\/:*?<>|;,") it else '_' }
    val cleaned = safe
        .joinToString("")
        .trim()
        .trim('.')

    return cleaned.ifEmpty { "download" }.take(120)
}

/** The headers of a download: an attachment with a sanitized name, and no content sniffing. */
fun ApplicationCall.attachment(fileName: String) {
    val disposition = ContentDisposition.Attachment
        .withParameter(ContentDisposition.Parameters.FileName, safeDownloadName(fileName))

    response.header(HttpHeaders.ContentDisposition, disposition.toString())
}

/** 409 revision_conflict for [noun] ("campaign", "brand kit"), with the current revision under details. */
fun revisionConflictOf(noun: String, currentRevision: Long) =
    conflict(
        "revision_conflict",
        "This $noun changed since you opened it; revision $currentRevision is current.",
        buildJsonObject { put("currentRevision", currentRevision) }
    )

/** A JSON object holding one list of strings, for error details. */
fun detailsOf(name: String, values: List<String>): JsonObject = buildJsonObject {
    putJsonArray(name) { values.forEach { add(JsonPrimitive(it)) } }
}

/**
 * The lock a brand kit's delete takes, and that every campaign made on the kit takes while it is written: a campaign
 * cannot be made on a kit that is being deleted (the delete checks the campaigns that use the kit under this lock, so
 * it sees one that was written under it). The lock is taken before any campaign lock, never after one, and nothing that
 * holds it asks for it again. A campaign id cannot contain a colon.
 */
fun brandLockName(brandId: String) = "brand:$brandId"

suspend fun <T> CampaignLocks.withBrandLock(brandId: String, block: suspend () -> T): T =
    withCampaignLock(brandLockName(brandId)) { block() }
