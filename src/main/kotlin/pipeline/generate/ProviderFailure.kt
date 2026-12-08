package io.github.clacy44.creative.pipeline.generate

/** The most characters of a provider's raw reply that an error message or a report line will quote. */
internal const val MAX_QUOTED_CHARACTERS = 300

/**
 * What a failed call comes to, without any piece of the provider's reply: [summary] is the status line ("Gemini
 * returned HTTP 429") and [reason] is the service's own error message when its body had one. It is the cause of the
 * [ImageGenerationException] a failed call throws, for callers that must show the failure to someone else and so must
 * not repeat the reply (the studio).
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
