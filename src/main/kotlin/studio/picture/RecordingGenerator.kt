package io.github.clacy44.creative.studio.picture

import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.ProviderFailure
import io.github.clacy44.creative.pipeline.generate.ReferenceImage
import io.github.clacy44.creative.pipeline.generate.providerFailure
import io.github.clacy44.creative.pipeline.model.AspectRatio
import io.github.clacy44.creative.studio.job.JobContext
import io.github.clacy44.creative.studio.keys.redactSecrets
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.Locale
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * A generator that tells the job about every call it makes: one providerCall event per call, sent when the call has
 * ended, with the provider, the model and the elapsed time as measured here (never estimated). It forwards everything
 * else to [inner] unchanged, so the pipeline sees the real generator's id, model and capabilities. Both a production
 * run and a hero generation use it.
 */
class RecordingGenerator(
    private val inner: ImageGenerator,
    private val jobContext: JobContext,
    /** The configured key values, removed from any message that leaves this class. */
    private val secrets: Collection<String> = emptyList()
) : ImageGenerator {

    override val id: String get() = inner.id
    override val model: String? get() = inner.model
    override val isPlaceholder: Boolean get() = inner.isPlaceholder
    override val usesReference: Boolean get() = inner.usesReference

    override suspend fun generate(prompt: String, ratio: AspectRatio, reference: ReferenceImage?): ByteArray {
        val started = TimeSource.Monotonic.markNow()

        try {
            val bytes = inner.generate(prompt, ratio, reference)
            record(
                ms = started.elapsedNow().inWholeMilliseconds,
                ratio = ratio,
                withReference = reference != null,
                failure = null
            )

            return bytes
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = providerFailureMessage(inner, e, secrets)
            record(
                ms = started.elapsedNow().inWholeMilliseconds,
                ratio = ratio,
                withReference = reference != null,
                failure = message
            )
            // The original exception is not passed on: its text (a URL, a header, a piece of the reply) would travel
            // through the pipeline into job events, the job file and the run's report. Only the cleaned message does.
            throw ImageGenerationException(message)
        }
    }

    private fun record(ms: Long, ratio: AspectRatio, withReference: Boolean, failure: String?) {
        val who = if (inner.isPlaceholder) "The placeholder generator" else inner.id.replaceFirstChar { it.uppercase() }
        val seconds = "%.1f".format(Locale.ROOT, ms / 1000.0)

        val message = when {
            failure != null -> "$who did not return a picture after $seconds s: $failure"
            inner.isPlaceholder -> "$who drew a stand-in picture in $seconds s; no provider was called."
            else -> "$who returned a picture in $seconds s."
        }

        jobContext.emit(
            type = "providerCall",
            message = message,
            stage = null,
            data = buildJsonObject {
                put("provider", inner.id)
                inner.model?.let { put("model", it) }
                put("shape", ratio.label)
                put("ms", ms)
                put("withReference", withReference)
                put("placeholder", inner.isPlaceholder)
                put("ok", failure == null)
                failure?.let { put("error", it) }
            }
        )
    }
}

/**
 * What a person may be told about a failed provider call. For a call the pipeline reports (a [ProviderFailure] is its
 * cause) that is the status line and the service's own error message when the reply had one; no other part of the
 * reply, and no URL or header, is ever repeated. Any other [ImageGenerationException] is the pipeline's own sentence.
 * Every message has the configured key values and anything shaped like a provider key removed. For any other exception
 * only what kind of failure it was is told.
 */
fun providerFailureMessage(generator: ImageGenerator, e: Throwable, secrets: Collection<String> = emptyList()): String =
    providerFailureMessage(generator.id, e, secrets)

/**
 * [providerFailureMessage] for any provider, a writer of layouts included: [providerId] names it, and [verb] and [what] say
 * what it was asked to do ("make the picture" unless the caller says otherwise).
 */
fun providerFailureMessage(
    providerId: String,
    e: Throwable,
    secrets: Collection<String> = emptyList(),
    what: String = "the picture",
    verb: String = "make"
): String {
    val message = when (e) {
        is ImageGenerationException -> {
            val failure = e.providerFailure

            if (failure != null)
                failure.summary + (failure.reason?.let { ": " + cleanReason(it) } ?: "")
            else
                e.message?.lineSequence()?.first()?.take(MAX_MESSAGE) ?: "$providerId could not $verb $what."
        }
        is SocketTimeoutException -> "$providerId did not answer in time."
        is IOException -> "$providerId could not be reached."
        else -> "$providerId could not $verb $what (" + e.javaClass.simpleName + ")."
    }

    return redactSecrets(links.replace(message, "[link removed]"), secrets)
}

private val links = Regex("(?i)\\b(?:https?|wss?|ftp)://\\S+")

private val reasonLink = Regex("https?://\\S+")

private const val MAX_MESSAGE = 300

/** A service's error message on one line, without links. */
private fun cleanReason(reason: String): String = reason
    .lineSequence()
    .first()
    .replace(reasonLink, "[link removed]")
    .trim()
    .take(MAX_MESSAGE)
