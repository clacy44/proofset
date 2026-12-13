package io.github.clacy44.creative.studio.delivery

import io.github.clacy44.creative.pipeline.generate.ReplyCap
import io.github.clacy44.creative.pipeline.generate.cancellableCall
import io.github.clacy44.creative.pipeline.generate.providerHttp
import io.github.clacy44.creative.pipeline.generate.tooLarge
import io.github.clacy44.creative.studio.serverLog
import io.github.clacy44.creative.studio.studioJson
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * The header that carries the key. The one receiver checks exactly this name, so it is a constant and not a setting; a
 * service that expects another name needs this constant changed and a release.
 */
const val WEBHOOK_KEY_HEADER = "x-make-apikey"

/** The most posts a creative or the summary has: the first and two more. */
const val MAX_POSTS = 3

private const val BODY_TYPE = "application/json; charset=utf-8"

/** The most bytes of a reply that are read; a receipt is a few bytes. */
private const val MAX_REPLY_BYTES = 64L * 1024

private val receiptToken = Regex("[A-Za-z0-9._:-]{1,128}")

/** The statuses of a gateway: the request may already have been passed on, so the post is not tried again. */
private val GATEWAY_STATUSES = setOf(502, 504, 524)

/** What a creative's receipt may not be: the words of a template that printed no value. */
private val emptyReceiptWords = setOf("null", "undefined", "false")

/**
 * The one place the delivery calls out, the second place beside the provider folders that uses the HTTP client. It builds
 * its client from [providerHttp] (so a redirect is never followed, no connection is kept for another call, OkHttp never
 * sends again by itself, and a cancel ends the call at once) with [callTimeout] as the limit of a call, of a read and of a
 * write, and a 64 KB cap on the reply. [testTimeout] is the limit of [test]. [retryWait] times the number of the try is
 * waited by [wait] between tries; tests replace [wait] and shorten the limits. Nothing it logs or throws holds the
 * address, its host, the key, a reply body or an exception's message.
 */
class WebhookCall(
    private val callTimeout: Duration = 200.seconds,
    private val testTimeout: Duration = 30.seconds,
    private val retryWait: Duration = 3.seconds,
    private val wait: suspend (Duration) -> Unit = { delay(it) }
) {

    internal val client: OkHttpClient = providerHttp.newBuilder()
        .callTimeout(callTimeout.toJavaDuration())
        .readTimeout(callTimeout.toJavaDuration())
        .writeTimeout(callTimeout.toJavaDuration())
        .addInterceptor(ReplyCap(MAX_REPLY_BYTES, "The delivery webhook"))
        .eventListener(RequestProgressListener)
        .build()

    internal val testClient: OkHttpClient = client.newBuilder().callTimeout(testTimeout.toJavaDuration()).build()

    /**
     * Posts [json] to [hook] up to [maxTries] times and says what it came to. The same post is sent again only when
     * nothing reached the receiver or the receiver asked for it (see [PostKind.retries]), after [retryWait] times the
     * number of the try. The delivery counts only a 200 whose JSON object has [receiptField] as a receipt (see
     * [receiptIn]); any other 2xx is not confirmed. [label] names the post in the log line (the export and the key), never
     * the webhook. Nothing but a cancellation leaves this function as an exception.
     */
    suspend fun post(hook: Webhook, json: String, receiptField: String, label: String, maxTries: Int = MAX_POSTS): Posted =
        send(client, callTimeout, hook, json, receiptField, label, maxTries)

    /** One post with the shorter limit of Send a test, and no second try. */
    suspend fun test(hook: Webhook, json: String, receiptField: String, label: String): Posted =
        send(testClient, testTimeout, hook, json, receiptField, label, maxTries = 1)

    private suspend fun send(
        http: OkHttpClient,
        limit: Duration,
        hook: Webhook,
        json: String,
        receiptField: String,
        label: String,
        maxTries: Int
    ): Posted {
        var tries = 0

        while (true) {
            tries++
            val posted = attempt(http, hook, json, receiptField, tries, limit.inWholeSeconds)
            logTry(label, posted, maxTries)

            if (!posted.kind.retries || tries >= maxTries)
                return posted

            wait(retryWait * tries)
        }
    }

    /**
     * One post; the request is made inside the try, so a key that cannot go into a header is an answer too. A failure of
     * the client is an answer of kind [PostKind.UNREACHABLE], [PostKind.TIMED_OUT] or the like.
     */
    private suspend fun attempt(
        http: OkHttpClient,
        hook: Webhook,
        json: String,
        receiptField: String,
        tries: Int,
        seconds: Long
    ): Posted {
        val progress = RequestProgress()

        return try {
            val request = Request.Builder()
                .url(hook.address)
                .header(WEBHOOK_KEY_HEADER, hook.key)
                .tag(RequestProgress::class.java, progress)
                .post(json.toRequestBody(BODY_TYPE.toMediaType()))
                .build()
            progress.built = true

            cancellableCall { http.newCall(request).execute().use { answerOf(it, receiptField, tries, seconds) } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            failed(e, progress, tries, seconds)
        } catch (e: RuntimeException) {
            failed(e, progress, tries, seconds)
        }
    }

    /**
     * The answer that a failed call is. A call that was cancelled ends with the call's own "Canceled" error, which
     * structured concurrency may hand on instead of the cancellation: it is the cancellation that must leave here, so that
     * the creative stays "sending" in the ledger and the job ends cancelled, not failed.
     */
    private suspend fun failed(e: Exception, progress: RequestProgress, tries: Int, seconds: Long): Posted {
        currentCoroutineContext().ensureActive()

        return failureOf(e, progress, tries, seconds)
    }

    /** Classifies the answer, in the order of section 4.5; the reply is read here, within its cap, and dropped. */
    private fun answerOf(response: Response, receiptField: String, tries: Int, seconds: Long): Posted {
        val status = response.code
        val text = response.body?.string().orEmpty()
        val plain = text.trim().trim('"').trim()
        val receipt = if (status == 200) receiptIn(text, receiptField) else null

        val kind = when {
            plain.equals("Accepted", ignoreCase = true) -> PostKind.ACCEPTED_ONLY
            status == 401 || status == 403 -> PostKind.KEY_REFUSED
            status in GATEWAY_STATUSES -> PostKind.GATEWAY_ERROR
            status in 500..599 || status == 422 -> PostKind.SERVER_ERROR
            receipt != null -> PostKind.RECEIPT
            status in 200..299 -> PostKind.NO_RECEIPT
            else -> PostKind.OTHER_STATUS
        }

        val token = receipt?.takeIf { it.isString }?.content?.takeIf { receiptToken.matches(it) }

        return Posted(kind, status, exception = null, receipt = token, tries = tries, limitSeconds = seconds)
    }

    /** The answer that a failed call is: nothing was reached, or it may have been filed. Only the class name is kept. */
    private fun failureOf(e: Exception, progress: RequestProgress, tries: Int, seconds: Long): Posted {
        val kind = when {
            !progress.built -> PostKind.NOT_SENT
            e is UnknownHostException || e is ConnectException || e is NoRouteToHostException -> PostKind.UNREACHABLE
            !progress.begun -> PostKind.NOT_SENT
            e.tooLarge != null -> PostKind.OVERSIZED_REPLY
            e is InterruptedIOException -> PostKind.TIMED_OUT
            else -> PostKind.NO_ANSWER
        }

        return Posted(kind, status = null, exception = e.javaClass.simpleName, receipt = null, tries = tries, limitSeconds = seconds)
    }

    /** One line per post: the label, the status or the class name, the outcome word and the number of the try. */
    private fun logTry(label: String, posted: Posted, maxTries: Int) {
        val answer = posted.status?.let { "HTTP $it, ${posted.kind.word}" } ?: "${posted.kind.word} (${posted.exception})"
        serverLog.info("Delivery {}: {} (try {} of {})", label, answer, posted.tries, maxTries)
    }
}

/**
 * The receipt field of a JSON object [text], or null when it is none. The summary's field "ok" is a receipt only as the JSON
 * value true; any other field (a creative's id) is one when it is a string that is not blank and not "null", "undefined" or
 * "false", the words a template prints for no value.
 */
private fun receiptIn(text: String, field: String): JsonPrimitive? {
    val element = try {
        studioJson.parseToJsonElement(text)
    } catch (_: IllegalArgumentException) {
        return null
    }

    val value = (element as? JsonObject)?.get(field) as? JsonPrimitive ?: return null

    val counts = if (field == "ok") !value.isString && value.booleanOrNull == true
    else value.isString && value.content.isNotBlank() && value.content.trim().lowercase() !in emptyReceiptWords

    return value.takeIf { counts }
}
