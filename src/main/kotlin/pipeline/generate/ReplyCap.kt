package io.github.clacy44.creative.pipeline.generate

import java.io.IOException
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.Source
import okio.buffer

/** The failure of a reply of more than [maxBytes] bytes, thrown from the stream so that the reader of it stops. */
class ReplyTooLarge(
    val provider: String,
    val maxBytes: Long
) : IOException("$provider sent a reply of more than ${sizeText(maxBytes)}")

private const val MEGABYTE = 1024L * 1024

/** [bytes] as a person reads a limit: whole megabytes when it is one, else kilobytes. */
private fun sizeText(bytes: Long) = if (bytes % MEGABYTE == 0L) "${bytes / MEGABYTE} MB" else "${bytes / 1024} KB"

/** The [ReplyTooLarge] in this throwable's cause chain, or null. */
internal val Throwable.tooLarge: ReplyTooLarge?
    get() = causes.filterIsInstance<ReplyTooLarge>().firstOrNull()

/** The failure of a reply of more than [maxBytes] bytes, in the form every failed call has. */
internal fun replyTooLarge(provider: String, maxBytes: Long) =
    providerError(
        "$provider sent a reply of more than ${sizeText(maxBytes)}, which is not read",
        "$provider sent a reply that was too large"
    )

/**
 * Keeps a reply from [provider] to [maxBytes] bytes: one that declares more is refused when its body is first read,
 * without waiting for the body itself, and one that turns out to hold more is cut off after [maxBytes] + 1 bytes have
 * been read. Both are a [ReplyTooLarge] thrown from the body, never from the call, so that an SDK that sends a request
 * again after an I/O error does not (it reads the body after its tries are over). The SDKs pass it up inside their own
 * exceptions, so a caller searches the cause chain.
 */
class ReplyCap(
    private val maxBytes: Long,
    private val provider: String
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        val body = response.body ?: return response
        return response.newBuilder().body(CappedBody(body, maxBytes, provider)).build()
    }
}

private class CappedBody(
    private val inner: ResponseBody,
    private val maxBytes: Long,
    private val provider: String
) : ResponseBody() {

    override fun contentType(): MediaType? = inner.contentType()

    override fun contentLength(): Long = inner.contentLength()

    // One source per body, as OkHttp expects: a second would count from zero and lose what the first had buffered.
    private val capped: BufferedSource by lazy {
        CappedSource(inner.source(), inner.contentLength(), maxBytes, provider).buffer()
    }

    override fun source(): BufferedSource = capped
}

private class CappedSource(
    source: Source,
    private val declared: Long,
    private val maxBytes: Long,
    private val provider: String
) : ForwardingSource(source) {

    private var taken = 0L

    override fun read(sink: Buffer, byteCount: Long): Long {
        if (declared > maxBytes)
            throw ReplyTooLarge(provider, maxBytes)

        val room = maxBytes + 1 - taken
        val read = super.read(sink, minOf(byteCount, room))

        if (read > 0)
            taken += read

        if (taken > maxBytes)
            throw ReplyTooLarge(provider, maxBytes)

        return read
    }
}
