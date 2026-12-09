package io.github.clacy44.creative.pipeline.generate

import java.util.concurrent.TimeUnit
import java.util.logging.Level
import java.util.logging.Logger
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response

/**
 * How long a connection to OpenAI may take to be made. The Gemini SDK sets the connect time-out of every request to the
 * time-out of that call (its own HttpOptions value), so for Gemini a connection may take as long as the call may.
 */
internal val CONNECT_TIMEOUT = 20.seconds

/**
 * How long one image call may take in all, retries included, whichever provider makes it: the image callers of both
 * clients end a call at it and throw a SocketTimeoutException. Image generation is slow. The SDKs are given it too, but
 * they mean something else by it: the Gemini SDK waits that long for a byte (a limit on each read, not on the call),
 * and the OpenAI SDK gets it plus a margin as the deadline of one request, so that this limit always ends a call first.
 */
internal val REQUEST_TIMEOUT = 180.seconds

/** The largest reply of an image call that is read, in bytes: a picture as Base64 text comes to a few megabytes. */
internal const val MAX_IMAGE_REPLY_BYTES = 64L * 1024 * 1024

/**
 * The one OkHttp client every provider client of the process starts from, so that they share their connections and
 * threads. A client takes it with [OkHttpClient.newBuilder] and adds its own interceptors; none is ever closed, because
 * closing a client shuts the shared dispatcher.
 */
internal val providerHttp: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(CONNECT_TIMEOUT.toJavaDuration())
    .addInterceptor(CallRegistry)
    // A redirect would carry the key header to another host, and the old client never followed one.
    .followRedirects(false)
    .followSslRedirects(false)
    // No connection is kept for another call: a server closes an idle connection when it likes, and a request sent on a
    // connection that is gone fails with no reply, which this client (it does not try again by itself, see below) would
    // tell as no reply. A call lasts seconds, so the handshake it saves is not worth that.
    .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
    // The retry rule is ours (and the SDK's, for the status codes it names): OkHttp's own second try after a lost
    // connection would be one request more than the rule says.
    .retryOnConnectionFailure(false)
    .addNetworkInterceptor(NoImmediateRetry)
    .build()

/**
 * OkHttp sends a request again at once, whatever the settings above say, when a 503 carries "Retry-After: 0"; that
 * would be a request more than the retry rule counts. The header is taken out of such a reply, so that only the SDK
 * decides whether to send again, and on its own wait.
 */
private object NoImmediateRetry : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        val wait = response.header("Retry-After")?.trim()?.toLongOrNull()

        if (response.code != 503 || wait != 0L)
            return response

        return response.newBuilder().removeHeader("Retry-After").build()
    }
}

/** Keeps the Gemini SDK's log lines (it logs through java.util.logging) off the console; called at start. */
fun silenceSdkLogs() {
    sdkLogger.level = Level.SEVERE
}

// Held here, because java.util.logging keeps its loggers weakly and a logger collected would lose its level.
private val sdkLogger: Logger = Logger.getLogger("com.google.genai")

/**
 * Refuses a key with a character an HTTP header cannot carry, naming [provider] and never the key (OkHttp's own error
 * quotes the whole value of a header it refuses). It is called before any client is built.
 */
internal fun requireHeaderSafe(provider: String, key: String) {
    if (key.any { it.code !in 0x20..0x7E })
        throw ImageGenerationException("$provider: the API key contains characters an HTTP header cannot carry")
}

/** The HTTP call of one blocking SDK call, so that the job that waits for it can end it. */
private class CallSlot {
    @Volatile
    var call: Call? = null

    @Volatile
    var ended = false

    fun end() {
        ended = true
        call?.cancel()
    }
}

private val currentSlot = ThreadLocal<CallSlot?>()

/** Hands the HTTP call of a [cancellableCall] to its slot. A call of any other kind passes through. */
private object CallRegistry : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        currentSlot.get()?.let { slot ->
            slot.call = chain.call()

            if (slot.ended)
                chain.call().cancel()
        }
        return chain.proceed(chain.request())
    }
}

/**
 * Runs [block], a blocking call of an SDK client built on [providerHttp], on the I/O pool. When the job is cancelled
 * (a time-out of the call, a stopped run) the HTTP call is cancelled and the wait ends at once: a thread blocked in a
 * socket read does not end on an interrupt, and the call would run to its own time-out otherwise.
 */
internal suspend fun <T> cancellableCall(block: () -> T): T = coroutineScope {
    val slot = CallSlot()
    val work = async(Dispatchers.IO) {
        currentSlot.set(slot)

        try {
            // Interruptible too, so that the SDK's wait between two tries ends on a cancel, not only a socket read.
            runInterruptible { block() }
        } finally {
            currentSlot.remove()
        }
    }

    try {
        work.await()
    } catch (e: CancellationException) {
        slot.end()
        throw e
    }
}
