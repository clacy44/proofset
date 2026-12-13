package io.github.clacy44.creative.studio.job

import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.storage.ObjectStoreException
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.job.model.JobEvent
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.serverLog
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject

/**
 * A job failure whose message was written for the person reading it: it is shown as it is. Any other exception ends a
 * job with a plain sentence only, because its message may carry a file path or a name from the machine; its details go
 * to the server log.
 */
open class JobFailure(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

/** What a client is told of a job that ended with an error nobody wrote a message for. */
internal const val SERVER_PROBLEM_SENTENCE =
    "The job could not finish because of a problem on the server. The details are in the server log."

/** What a job that a restart of the studio cut short is told to have failed with. */
internal const val RESTARTED_SENTENCE = "The studio was restarted while this job was running."

/** What a client may be told of an exception that ended a job. */
internal fun clientMessage(e: Throwable): String = when (e) {
    is ApiException, is JobFailure, is ImageGenerationException, is ObjectStoreException ->
        e.message
            ?.lineSequence()
            ?.first()
            ?.takeIf { it.isNotBlank() }
            ?: "The job failed."
    else -> {
        serverLog.error("A job failed with an unexpected error.", e)
        SERVER_PROBLEM_SENTENCE
    }
}

/**
 * What a job's block works with: a sink for its events and the check for a cancellation (which also cancels the block's
 * coroutine).
 */
class JobContext internal constructor(private val live: LiveJob) {
    val jobId: String get() = live.id

    /**
     * Records one event (queued, started, stageStarted, creativeDone, ...) and sends it to everyone watching.
     * [message] is one plain sentence.
     */
    fun emit(type: String, message: String, stage: String? = null, data: JsonObject? = null) = live.emit(type, message, stage, data)

    /** True once someone asked for the job to be cancelled; a block with no suspension points checks this itself. */
    val isCancelled: Boolean get() = live.cancelRequested

    /** Throws [CancellationException] when the job was cancelled. */
    fun ensureActive() {
        if (live.cancelRequested)
            throw CancellationException("The job was cancelled.")
    }
}

/** The work of a job: reports through the context and returns the job's result object (or null). */
typealias JobBody = suspend (JobContext) -> JsonObject?

/**
 * One thing a watcher is sent: a recorded or live event, a keep-alive when nothing happened for a while, and the end.
 */
sealed interface StreamItem {
    data class Event(val event: JobEvent) : StreamItem
    data object KeepAlive : StreamItem
    data class End(val status: JobStatus) : StreamItem
}
