package io.github.clacy44.creative.pipeline.generate.photoroom

import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.KEY_CHECK_TIMEOUT
import io.github.clacy44.creative.pipeline.generate.KeyReply
import io.github.clacy44.creative.pipeline.generate.MAX_KEY_CHECK_REPLY_BYTES
import io.github.clacy44.creative.pipeline.generate.ReplyCap
import io.github.clacy44.creative.pipeline.generate.cancellableCall
import io.github.clacy44.creative.pipeline.generate.codeWordOf
import io.github.clacy44.creative.pipeline.generate.providerHttp
import io.github.clacy44.creative.pipeline.generate.requireHeaderSafe
import io.github.clacy44.creative.pipeline.generate.replyTooLarge
import io.github.clacy44.creative.pipeline.generate.stringOrNull
import io.github.clacy44.creative.pipeline.generate.tooLarge
import io.github.clacy44.creative.pipeline.generate.unreadableReply
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import kotlin.time.toJavaDuration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import okhttp3.Request
import okhttp3.Response

private val keyCheckHttp = providerHttp.newBuilder()
    .callTimeout(KEY_CHECK_TIMEOUT.toJavaDuration())
    .readTimeout(KEY_CHECK_TIMEOUT.toJavaDuration())
    .writeTimeout(KEY_CHECK_TIMEOUT.toJavaDuration())
    .addInterceptor(ReplyCap(MAX_KEY_CHECK_REPLY_BYTES, PHOTOROOM))
    .build()

/**
 * Asks Photoroom for the account of [apiKey] at [accountUrl]; the reply says whether the key is accepted and how many
 * images are left. No picture is sent and none is used. One try, within [KEY_CHECK_TIMEOUT]. A time-out is thrown as a
 * [SocketTimeoutException], and a reply of more than [MAX_KEY_CHECK_REPLY_BYTES] or a 200 that is not a JSON object as an
 * [ImageGenerationException]; a missing reply is status 0. A key a header cannot carry is refused before anything is sent, in
 * words that do not hold it.
 */
suspend fun probePhotoroomKey(apiKey: String, accountUrl: String = PHOTOROOM_ACCOUNT_URL): KeyReply {
    requireHeaderSafe(PHOTOROOM, apiKey)

    try {
        val request = Request.Builder()
            .url(accountUrl)
            .header(PHOTOROOM_KEY_HEADER, apiKey)
            .get()
            .build()

        return cancellableCall { keyCheckHttp.newCall(request).execute().use { replyOf(it) } }
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        currentCoroutineContext().ensureActive()

        if (e.tooLarge != null)
            throw replyTooLarge(PHOTOROOM, MAX_KEY_CHECK_REPLY_BYTES)

        if (e is InterruptedIOException)
            throw SocketTimeoutException()

        return KeyReply(0)
    }
}

/** What the account reply [response] says: a 200 that is a JSON object is an accepted key, any other status is a refusal. */
private fun replyOf(response: Response): KeyReply {
    val account = try {
        Json.parseToJsonElement(response.body?.string().orEmpty()) as? JsonObject
    } catch (_: IllegalArgumentException) {
        null
    }

    if (response.code != 200)
        return KeyReply(response.code, codeWordOf(account?.get("type").stringOrNull()))

    if (account == null)
        throw unreadableReply(PHOTOROOM)

    val available = ((account["images"] as? JsonObject)?.get("available") as? JsonPrimitive)
        ?.takeIf { !it.isString }
        ?.intOrNull
        ?.takeIf { it >= 0 }

    return KeyReply(200, listed = true, imagesLeft = available)
}
