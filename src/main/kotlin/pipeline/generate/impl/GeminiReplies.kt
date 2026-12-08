package io.github.clacy44.creative.pipeline.generate.impl

import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.LayoutCallFacts
import io.github.clacy44.creative.pipeline.generate.providerError
import io.github.clacy44.creative.pipeline.generate.providerFailure
import io.github.clacy44.creative.pipeline.template.plan.jsonNestingExceeds
import io.github.clacy44.creative.pipeline.template.plan.scanProblem
import kotlin.time.Duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * The reply of a successful call. [status] is "completed" when the answer is whole; [usage] is kept as the provider
 * sent it (any JSON, so that a malformed one cannot make a reply unreadable); the other fields of the reply are not
 * used.
 */
@Serializable
internal data class GeminiReply(
    val status: String? = null,
    val steps: List<GeminiStep> = emptyList(),
    val usage: JsonElement? = null
)

@Serializable
internal data class GeminiStep(
    val type: String = "",
    val content: List<GeminiContent> = emptyList()
)

/**
 * A block of a reply's answer: text, or an image as Base64 [data]. Any other key of a block (mime_type included) is
 * ignored, whatever its JSON type.
 */
@Serializable
internal data class GeminiContent(
    val type: String = "",
    val data: String? = null,
    val text: String? = null
)

/** The blocks of the answer: those of the model_output steps (a thought is not the answer). */
internal val GeminiReply.output: List<GeminiContent>
    get() = steps.filter { it.type == "model_output" }.flatMap { it.content }

/** The answer's text blocks, joined. */
internal val GeminiReply.text: String
    get() = output.filter { it.type == "text" }.mapNotNull { it.text }.joinToString("")

/** The status trimmed and in lower case (its case is not the provider's to promise); null when none was sent. */
private val GeminiReply.statusWord: String?
    get() = status?.trim()?.lowercase()

/**
 * The status word and the usage counts exactly as sent: a count that is not a non-negative whole number is left out,
 * and none is computed.
 */
internal val GeminiReply.facts: LayoutCallFacts
    get() {
        val counts = usage as? JsonObject
        fun count(name: String) = (counts?.get(name) as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull?.takeIf { it >= 0 }
        return LayoutCallFacts(
            status = statusWord?.let(::wordOf),
            inputTokens = count("total_input_tokens"),
            outputTokens = count("total_output_tokens"),
            thoughtTokens = count("total_thought_tokens"),
            totalTokens = count("total_tokens")
        )
    }

/**
 * The statuses of an answer that stopped before its end: "requires_continuation" is the one the create-interaction page
 * gives, "incomplete" the one first recorded.
 */
internal val cutOffStatuses = setOf("incomplete", "requires_continuation")

/**
 * A status as one short word of letters, digits and underscores, so that no text of the reply travels as a sentence.
 */
internal fun wordOf(status: String) = status
    .filter { it.isLetterOrDigit() || it == '_' }
    .take(40)
    .ifEmpty { "no reason given" }
    .lowercase()

/** What one reply to a text request comes to; each caller maps every case to its own result. */
internal sealed interface GeminiOutcome {
    /** Status "completed", or none: the answer's text, which may be blank. */
    data class Answer(
        val text: String,
        val facts: LayoutCallFacts
    ) : GeminiOutcome

    /** Status "incomplete" or "requires_continuation": what there is of the text. */
    data class CutOff(
        val text: String,
        val facts: LayoutCallFacts
    ) : GeminiOutcome

    /** HTTP 429: the account is limited, and the caller sends nothing more. */
    data class RateLimited(val error: ImageGenerationException) : GeminiOutcome

    /**
     * A 200 reply of more than [MAX_LAYOUT_REPLY_BYTES], as a scripted send gives it: the real transport refuses a
     * larger reply by throwing, which the callers that never throw report as a failed call.
     */
    data object TooLarge : GeminiOutcome

    /**
     * Any other end: [status] is the HTTP status (0: no reply; 200: a body that is no answer) and [error] carries the
     * [ProviderFailure].
     */
    data class Failed(
        val status: Int,
        val error: ImageGenerationException,
        val facts: LayoutCallFacts = LayoutCallFacts()
    ) : GeminiOutcome {
        /** The status line, which a person may be told; never the provider's own text. */
        val summary: String get() = error.providerFailure?.summary ?: COULD_NOT_BE_ASKED

        /** The service's own error message, when its reply had one. */
        val reason: String? get() = error.providerFailure?.reason
    }
}

/** The sentence of an answer that stopped before its end, as every caller of a text request tells it. */
internal const val CUT_OFF_SENTENCE = "The answer was cut off before its end."

/**
 * The sentence of a reply that was larger than [MAX_LAYOUT_REPLY_BYTES], as every caller of a text request tells it.
 */
internal const val TOO_LARGE_SENTENCE = "$GEMINI sent a reply that was too large."

/** The status line of a call that threw something other than a failed reply. A caller may end it with a full stop. */
internal const val COULD_NOT_BE_ASKED = "$GEMINI could not be asked"

/** The status line of a call that outlasted its [timeout]: no reply, whole seconds. */
internal fun timedOutSentence(timeout: Duration) = "$GEMINI did not answer in ${timeout.inWholeSeconds} s"

/**
 * One [GeminiOutcome] as the caller's own result [T]: [answer] reads the text of a whole answer, [unusable] takes the
 * sentence of a cut-off or too large reply, [failed] the status line of a failed call, and [rateLimited] stands for a
 * 429. Every case that holds the reply's token facts hands them on; a reply too large to be read has none.
 */
internal fun <T> GeminiOutcome.mapTo(
    answer: (text: String, facts: LayoutCallFacts) -> T,
    unusable: (sentence: String, facts: LayoutCallFacts) -> T,
    failed: (sentence: String, facts: LayoutCallFacts) -> T,
    rateLimited: () -> T
): T = when (this) {
    is GeminiOutcome.Answer -> answer(text, facts)
    is GeminiOutcome.CutOff -> unusable(CUT_OFF_SENTENCE, facts)
    is GeminiOutcome.RateLimited -> rateLimited()
    GeminiOutcome.TooLarge -> unusable(TOO_LARGE_SENTENCE, LayoutCallFacts())
    is GeminiOutcome.Failed -> failed(summary, facts)
}

/** Sends [body] as every text caller does ([sendUnlessLimited]: a 429 is never sent again) and reads the last reply. */
internal suspend fun sendTextRequest(send: Send, body: String, retryWait: Duration): GeminiOutcome =
    readGeminiReply(sendUnlessLimited(retryWait) { send(body) })

/**
 * Reads one reply. The status is judged first, then the size (the transport refuses a larger reply already; a scripted
 * send is held to the same
 * cap here), then the body. Only "completed" (or no status) is an answer, and "incomplete" and "requires_continuation" are one that was cut off;
 * every other status ("failed" and "cancelled" among them) is a failed call, told in one word. The reply has no field
 * in which a model refuses.
 */
internal fun readGeminiReply(reply: HttpReply): GeminiOutcome {
    if (reply.rateLimited) return GeminiOutcome.RateLimited(statusFailure(GEMINI, reply))
    if (reply.status != 200) return GeminiOutcome.Failed(reply.status, statusFailure(GEMINI, reply))
    if (reply.body.toByteArray(Charsets.UTF_8).size > MAX_LAYOUT_REPLY_BYTES) return GeminiOutcome.TooLarge
    val decoded = try {
        replyJson.decodeFromString<GeminiReply>(reply.body)
    } catch (e: SerializationException) {
        return GeminiOutcome.Failed(200, unreadableReply(GEMINI, e))
    }
    val status = decoded.statusWord
    return when {
        status in cutOffStatuses -> GeminiOutcome.CutOff(decoded.text, decoded.facts)
        status == null || status == "completed" -> GeminiOutcome.Answer(decoded.text, decoded.facts)
        else -> {
            val sentence = "$GEMINI returned status ${wordOf(status)}"
            GeminiOutcome.Failed(200, providerError(sentence, sentence), decoded.facts)
        }
    }
}

/**
 * Runs [ask] for a caller that never throws: a call that outlasts [timeout], or fails, is [failure] with a sentence a
 * person may read (the provider's status line, never its text). Cancellation passes through.
 */
internal suspend fun <T> askWithin(timeout: Duration, failure: (sentence: String) -> T, ask: suspend () -> T): T = try {
    withTimeoutOrNull(timeout) { ask() } ?: failure(timedOutSentence(timeout))
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    failure(e.providerFailure?.summary ?: COULD_NOT_BE_ASKED)
}

/**
 * Asks one text question of a caller that never throws: sends [body] as [sendTextRequest] does, within [timeout]
 * ([askWithin]), and turns the reply into the caller's own result with [mapTo]. A call that outlasts the time, or fails
 * to be made, is [failed] with its sentence and no token facts.
 */
internal suspend fun <T> askForAnswer(
    send: Send,
    body: String,
    retryWait: Duration,
    timeout: Duration,
    answer: (text: String, facts: LayoutCallFacts) -> T,
    unusable: (sentence: String, facts: LayoutCallFacts) -> T,
    failed: (sentence: String, facts: LayoutCallFacts) -> T,
    rateLimited: () -> T
): T = askWithin(timeout, { failed(it, LayoutCallFacts()) }) { sendTextRequest(send, body, retryWait).mapTo(answer, unusable, failed, rateLimited) }

private const val MAX_SHORT_ANSWER = 4_096
private const val MAX_SHORT_NESTING = 8

/** The sentence of an answer that is too long, too deep or has a key given twice. */
internal const val NOT_EXPECTED_FORM = "The answer was not the expected form."

/**
 * Reads [text] as a short JSON answer (at most [MAX_SHORT_ANSWER] characters and [MAX_SHORT_NESTING] levels, no key
 * given twice) and hands it to [read]; otherwise the result is [unusable] with the sentence that says why not. Total,
 * whatever the text is.
 */
internal fun <T> readShortAnswer(text: String, unusable: (sentence: String) -> T, read: (root: JsonElement) -> T): T {
    if (text.isBlank()) return unusable("The answer was empty.")
    // A key given twice in one object: the JSON reader keeps the last, so the answer would be read differently from how
    // it was written.
    if (text.length > MAX_SHORT_ANSWER || jsonNestingExceeds(text, MAX_SHORT_NESTING) || scanProblem(text) != null) return unusable(NOT_EXPECTED_FORM)
    val root = try {
        Json.parseToJsonElement(text.trim())
    } catch (e: Exception) {
        return unusable("The answer was not JSON.")
    }
    return read(root)
}
