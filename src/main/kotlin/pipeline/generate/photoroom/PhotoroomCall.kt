package io.github.clacy44.creative.pipeline.generate.photoroom

import io.github.clacy44.creative.pipeline.generate.MAX_IMAGE_REPLY_BYTES
import io.github.clacy44.creative.pipeline.generate.ReplyCap
import io.github.clacy44.creative.pipeline.generate.cancellableCall
import io.github.clacy44.creative.pipeline.generate.causes
import io.github.clacy44.creative.pipeline.generate.codeWordOf
import io.github.clacy44.creative.pipeline.generate.providerHttp
import io.github.clacy44.creative.pipeline.generate.stringOrNull
import io.github.clacy44.creative.pipeline.generate.tooLarge
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import kotlin.time.Duration
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlin.time.toJavaDuration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

private const val PICTURE_FIELD = "image_file"

private const val PICTURE_FILE_NAME = "picture.jpg"

private const val PICTURE_TYPE = "image/jpeg"

private const val UNCERTAINTY_HEADER = "x-uncertainty-score"

/**
 * Photoroom's background removal over the shared provider client: one request per call, never sent again by itself. The
 * client comes from [providerHttp] (so a redirect is never followed, no connection is kept for another call, OkHttp never
 * sends again by itself, and a cancel ends the call at once) with [callTimeout] as the limit of a call, of a read and of a
 * write, and a cap of [maxReplyBytes] on the reply. [segmentUrl] is where the request goes; tests point it at a server of
 * this machine. Nothing here logs, and nothing it returns or throws holds the key, the request, the reply's text or an
 * exception's message.
 */
class PhotoroomCall(
    private val segmentUrl: String = PHOTOROOM_SEGMENT_URL,
    callTimeout: Duration = PHOTOROOM_CALL_TIMEOUT,
    maxReplyBytes: Long = MAX_IMAGE_REPLY_BYTES
) {

    private val http = providerHttp.newBuilder()
        .callTimeout(callTimeout.toJavaDuration())
        .readTimeout(callTimeout.toJavaDuration())
        .writeTimeout(callTimeout.toJavaDuration())
        .addInterceptor(ReplyCap(maxReplyBytes, PHOTOROOM))
        .build()

    /**
     * Sends [jpeg] as the one form field image_file with [apiKey] and says what came of it. Nothing but a cancellation
     * leaves this function as an exception. There is one try: a request that timed out or was cut off may already have
     * been charged, so the next one is the person's to ask for.
     */
    suspend fun segment(apiKey: String, jpeg: ByteArray): PhotoroomAnswer {
        val start = TimeSource.Monotonic.markNow()

        return try {
            val form = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart(PICTURE_FIELD, PICTURE_FILE_NAME, jpeg.toRequestBody(PICTURE_TYPE.toMediaType()))
                .build()

            val request = Request.Builder()
                .url(segmentUrl)
                .header(PHOTOROOM_KEY_HEADER, apiKey)
                .post(form)
                .build()

            cancellableCall { http.newCall(request).execute().use { answerOf(it, start) } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            failed(e, start)
        } catch (e: RuntimeException) {
            failed(e, start)
        }
    }

    /** The answer that a failed call is. A call that was cancelled must leave as the cancellation, not as an answer. */
    private suspend fun failed(e: Exception, start: TimeMark): PhotoroomAnswer {
        currentCoroutineContext().ensureActive()

        val outcome = when {
            e.tooLarge != null -> PhotoroomOutcome.OVERSIZED
            e.notReached -> PhotoroomOutcome.UNREACHABLE
            e is InterruptedIOException -> PhotoroomOutcome.TIMED_OUT
            else -> PhotoroomOutcome.NO_ANSWER
        }

        return PhotoroomAnswer(outcome = outcome, ms = start.elapsedNow().inWholeMilliseconds)
    }

    /** Classifies the reply by its status; the body is read here, within its cap, and only a 200 keeps it. */
    private fun answerOf(response: Response, start: TimeMark): PhotoroomAnswer {
        val status = response.code
        val bytes = response.body?.bytes() ?: ByteArray(0)
        val outcome = outcomeOf(status)
        val ms = start.elapsedNow().inWholeMilliseconds

        if (outcome != PhotoroomOutcome.CUT)
            return PhotoroomAnswer(outcome = outcome, status = status, codeWord = codeWordIn(bytes), ms = ms)

        val uncertainty = response.header(UNCERTAINTY_HEADER)?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }

        return PhotoroomAnswer(outcome = outcome, status = status, image = bytes, uncertainty = uncertainty, ms = ms)
    }
}

/** Whether the connection could not be made at all, so that nothing was sent. */
private val Throwable.notReached: Boolean
    get() = causes.any { it is UnknownHostException || it is ConnectException || it is NoRouteToHostException }

private fun outcomeOf(status: Int): PhotoroomOutcome = when (status) {
    200 -> PhotoroomOutcome.CUT
    400 -> PhotoroomOutcome.PICTURE_REFUSED
    401 -> PhotoroomOutcome.KEY_REFUSED
    402 -> PhotoroomOutcome.NO_IMAGES_LEFT
    403 -> PhotoroomOutcome.FORBIDDEN
    429 -> PhotoroomOutcome.LIMITED
    in 500..599 -> PhotoroomOutcome.SERVICE_FAILED
    else -> PhotoroomOutcome.OTHER_STATUS
}

/** The "type" of a refusal's JSON body when it is a code word (letters and underscores only); free text never passes. */
private fun codeWordIn(body: ByteArray): String? = try {
    val type = (Json.parseToJsonElement(body.decodeToString()) as? JsonObject)?.get("type").stringOrNull()

    codeWordOf(type)
} catch (_: IllegalArgumentException) {
    null
}
