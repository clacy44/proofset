package io.github.clacy44.creative.pipeline.generate

import io.github.clacy44.creative.pipeline.utils.onOneLine
import java.util.Base64
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The most characters of a provider's raw reply that an error message or a report line will quote. */
internal const val MAX_QUOTED_CHARACTERS = 300

/**
 * What a failed call comes to, without any piece of the provider's reply: [summary] is the status line ("Gemini
 * returned HTTP 429") and [reason] is the service's own error message when its body had one. It is the cause of the
 * [ImageGenerationException] a failed call throws, for callers that must show the failure to someone else and so must
 * not repeat the reply (the studio). The [reason] is the provider's own words, uncleaned: only providerFailureMessage
 * (studio/picture/RecordingGenerator.kt) may turn it into what a person reads, so no other caller prints or logs it.
 */
class ProviderFailure(
    val summary: String,
    val reason: String?
) : RuntimeException(summary, null, false, false)

/**
 * The [ProviderFailure] in this throwable's cause chain (a copy made by coroutine stack recovery may be in front of the
 * original), or null.
 */
internal val Throwable.providerFailure: ProviderFailure?
    get() = generateSequence(this) { it.cause }.take(4).filterIsInstance<ProviderFailure>().firstOrNull()

/**
 * The exception of a failed call: [message] for the console and the report, with the [ProviderFailure] of [summary] and
 * [reason] as its cause.
 */
internal fun providerError(message: String, summary: String, reason: String? = null) =
    ImageGenerationException(message).also { it.initCause(ProviderFailure(summary, reason)) }

private const val MAX_CAUSES = 12

/** This throwable and its causes, outermost first, as far as any chain of an SDK's exceptions goes. */
internal val Throwable.causes: Sequence<Throwable>
    get() = generateSequence(this) { it.cause }.take(MAX_CAUSES)

private val whiteSpaceRun = Regex("[\\s\\p{Cntrl}\u0085\u2028\u2029]+")

private val linkPattern = Regex("(?i)(?:https?|wss?|ftp)://\\S+")

/**
 * A third party's text made safe to keep and to show: one line (every run of white space or control characters is one
 * space), no link in it (each is "[link removed]"), at most [MAX_QUOTED_CHARACTERS] characters and never half a
 * surrogate pair. Null when nothing is left. The studio takes the configured keys out of it before it is shown or
 * stored, as it does for everything a job shows.
 */
internal fun String.asQuotedLine(): String? = replace(whiteSpaceRun, " ").replace(linkPattern, "[link removed]").trim()
    .take(MAX_QUOTED_CHARACTERS).dropLastWhile { it.isHighSurrogate() }.takeIf { it.isNotEmpty() }

/**
 * The failure of a call whose reply had [status] (0 means no reply at all): [failureMessage] as its message, the status
 * line as the summary a person may be told, and the service's own error message in [body] as the reason (none when
 * there was no reply). The provider's SDK exceptions are never quoted: only their status and body come in here.
 */
internal fun statusFailure(provider: String, status: Int, body: String = ""): ImageGenerationException =
    providerError(
        failureMessage(provider, status, body),
        statusLine(provider, status),
        if (status == 0) null else errorMessageIn(body)
    )

/** The failure of a 200 reply that is not the JSON this code reads. */
internal fun unreadableReply(provider: String): ImageGenerationException =
    providerError("$provider sent a reply that could not be read", "$provider sent a reply that could not be read")

/** The bytes of the image a provider sent as Base64 text; text that is not Base64 is a failed call. */
internal fun decodeImageData(provider: String, data: String): ByteArray = try {
    Base64.getDecoder().decode(data)
} catch (_: IllegalArgumentException) {
    val sentence = "$provider sent image data that is not valid Base64"
    throw providerError(sentence, sentence)
}

/** "<provider> did not reply" for status 0, else "<provider> returned HTTP <status>". */
private fun statusLine(provider: String, status: Int) =
    if (status == 0) "$provider did not reply" else "$provider returned HTTP $status"

/**
 * Describes a failed call to [provider] whose reply had [status] and [body]: what went wrong, then the service's own
 * reason. The reason is the error message in the body when there is one, otherwise the start of the body, flattened
 * onto one line so the console and the report stay readable.
 */
internal fun failureMessage(provider: String, status: Int, body: String): String {
    val problem = statusLine(provider, status)
    val detail = errorMessageIn(body) ?: body.onOneLine().take(MAX_QUOTED_CHARACTERS)
    return if (detail.isBlank()) problem else "$problem: $detail"
}

/**
 * Finds the text at error.message in an error [body], or null when the body has no such text. Both providers send
 * {"error": {"message": ...}}, but Google's live service wraps that object in a one-element array, so an array is
 * unwrapped to its first element. Every step is a safe cast, so a body of any other JSON shape gives null instead of an
 * exception, and a message that is not a string is ignored.
 */
internal fun errorMessageIn(body: String): String? {
    val root = try {
        Json.parseToJsonElement(body)
    } catch (_: SerializationException) {
        return null
    }

    val errorReply = if (root is JsonArray) root.firstOrNull() else root
    val error = (errorReply as? JsonObject)?.get("error") as? JsonObject
    return error?.get("message").stringOrNull()
}

/**
 * The text of this element when it is a JSON string; null for anything else (a number, a boolean, null, a list, an
 * object) and for no element.
 */
internal fun JsonElement?.stringOrNull(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
