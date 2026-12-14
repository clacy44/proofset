package io.github.clacy44.creative.studio.font.inspect

import io.github.clacy44.creative.studio.api.ApiException
import io.ktor.http.HttpStatusCode

/**
 * A font file or a font name the studio does not take: [reason] is a short code for the server log, the rest is what the
 * person is told ([sentence] under the status [status] and the error code [code]).
 */
class FontRefusal(
    val reason: String,
    val status: HttpStatusCode,
    val code: String,
    val sentence: String
) : Exception(sentence) {

    /** The answer that tells the person. */
    fun toApi() = ApiException(status, code, sentence)
}

private const val UNSUPPORTED = "unsupported_media"
private const val INVALID = "invalid"
private const val CONFLICT = "conflict"

/** 415: the file is not a kind the studio adds. */
internal fun unsupportedFont(reason: String, sentence: String) =
    FontRefusal(reason, HttpStatusCode.UnsupportedMediaType, UNSUPPORTED, sentence)

/** 422: the file is of the right kind but cannot be used. */
internal fun invalidFont(reason: String, sentence: String) = FontRefusal(reason, HttpStatusCode.UnprocessableEntity, INVALID, sentence)

/** 409: the font clashes with one that is there, or with a name the studio keeps. */
fun clashingFont(reason: String, sentence: String) = FontRefusal(reason, HttpStatusCode.Conflict, CONFLICT, sentence)

/** The one sentence of a file that cannot be read at all: cut short, damaged, or refused by the font reader. */
internal const val UNREADABLE_FONT = "That font file could not be read; it may be damaged or incomplete."

/** 422 [UNREADABLE_FONT]. */
internal fun unreadableFont(reason: String) = invalidFont(reason, UNREADABLE_FONT)
