package io.github.clacy44.creative.pipeline.generate.gemini

import com.fasterxml.jackson.core.JsonProcessingException
import com.google.genai.errors.ApiException
import com.google.genai.gaos.models.errors.GaosBaseException
import com.google.genai.gaos.models.errors.GaosClientException
import com.google.genai.gaos.models.errors.GaosServerException
import com.google.genai.gaos.models.interactions.Content
import com.google.genai.gaos.models.interactions.Interaction
import com.google.genai.gaos.models.interactions.ModelOutputStep
import com.google.genai.gaos.models.interactions.TextContent
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.LayoutCallFacts
import io.github.clacy44.creative.pipeline.generate.ProviderFailure
import io.github.clacy44.creative.pipeline.generate.causes
import io.github.clacy44.creative.pipeline.generate.providerError
import io.github.clacy44.creative.pipeline.generate.providerFailure
import io.github.clacy44.creative.pipeline.generate.statusFailure
import io.github.clacy44.creative.pipeline.generate.tooLarge
import io.github.clacy44.creative.pipeline.generate.unreadableReply
import java.io.IOException
import java.util.Optional
import kotlin.jvm.optionals.getOrNull
import kotlin.time.Duration

/** The sentence of an answer that stopped before its end, as every caller of a text request tells it. */
internal const val CUT_OFF_SENTENCE = "The answer was cut off before its end."

/** The sentence of a reply larger than [MAX_LAYOUT_REPLY_BYTES], as every caller of a text request tells it. */
internal const val TOO_LARGE_SENTENCE = "$GEMINI sent a reply that was too large."

/** The status line of a call that threw something other than a failed reply. A caller may end it with a full stop. */
internal const val COULD_NOT_BE_ASKED = "$GEMINI could not be asked"

/** The status line of a call that outlasted its [timeout]: no reply, whole seconds. */
internal fun timedOutSentence(timeout: Duration) = "$GEMINI did not answer in ${timeout.inWholeSeconds} s"

/** What one text request comes to; each caller reads every case with a `when` and makes its own result. */
internal sealed interface GeminiOutcome {
    /** Status "completed": the answer's text, which may be blank. */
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

    /** A reply of more than [MAX_LAYOUT_REPLY_BYTES], refused by the reply cap. */
    data object TooLarge : GeminiOutcome

    /** The call outlasted [limit]. */
    data class TimedOut(val limit: Duration) : GeminiOutcome

    /**
     * Any other end: [status] is the HTTP status (0: no reply; 200: a body that is no answer), [error] carries the
     * [ProviderFailure], [summary] is its status line (never the
     * provider's own text) and [reason] the service's own error message when its reply had one.
     */
    data class Failed(
        val status: Int,
        val error: ImageGenerationException,
        val facts: LayoutCallFacts = LayoutCallFacts()
    ) : GeminiOutcome {

        val summary: String = error.providerFailure?.summary ?: COULD_NOT_BE_ASKED
        val reason: String? = error.providerFailure?.reason
    }

    /** The call failed in a way that is not the provider's reply (a mistake in this code); [error] is thrown on. */
    class NotAsked(val error: Exception) : GeminiOutcome {
        /** What a person may be told, when the failure carries it; null otherwise. */
        val summary: String? = error.providerFailure?.summary
    }

    companion object {
        /** What a reply comes to: only "completed" is an answer. */
        fun of(reply: Interaction): GeminiOutcome = when (val status = reply.statusWord) {
            in cutOffStatuses -> CutOff(reply.text, reply.facts)
            "completed" -> Answer(reply.text, reply.facts)
            else -> {
                val sentence = "$GEMINI returned status ${wordOf(status)}"
                Failed(200, providerError(sentence, sentence), reply.facts)
            }
        }

        /**
         * What a call that threw [e] comes to, or null for a failure that is not the provider's reply: a reply that was
         * too large; a 429; a reply with another status, told from its code and body and never from the SDK's own
         * message; a body that is no answer (code 200); and no reply at all. The SDK's exception, its message and its
         * raw response are never kept: they hold the request.
         */
        fun failure(e: Exception): GeminiOutcome? {
            if (e.tooLarge != null)
                return TooLarge

            val api = e.causes.filterIsInstance<ApiException>().firstOrNull()
                ?: return if (e.noReply) Failed(0, statusFailure(GEMINI, 0)) else null

            return when (val code = api.code()) {
                200 -> Failed(200, unreadableReply(GEMINI))
                429 -> RateLimited(statusFailure(GEMINI, 429, api.body()))
                else -> Failed(code, statusFailure(GEMINI, code, api.body()))
            }
        }
    }
}

/** The body of a failed reply as the SDK kept it; empty when it kept none. */
private fun ApiException.body(): String = when (this) {
    is GaosClientException -> bodyAsString().orElse("")
    is GaosServerException -> bodyAsString().orElse("")
    is GaosBaseException -> bodyAsString().orElse("")
    else -> ""
}

/** True when the call got no reply: an I/O failure of the transport (a malformed JSON reply is not one). */
internal val Throwable.noReply: Boolean
    get() = causes.any { it is IOException && it !is JsonProcessingException }

/** The blocks of the answer: those of the model_output steps (a thought is not the answer). */
internal val Interaction.output: List<Content>
    get() = steps().getOrNull().orEmpty().asSequence()
        .filterIsInstance<ModelOutputStep>()
        .flatMap { it.content().getOrNull().orEmpty() }
        .toList()

private val Interaction.text: String
    get() = output.asSequence().filterIsInstance<TextContent>().mapNotNull { it.text().getOrNull() }.joinToString("")

/** The status trimmed and in lower case; the SDK refuses a reply with none. */
private val Interaction.statusWord: String
    get() = status().map { it.value().trim().lowercase() }.getOrNull().orEmpty()

/** The status word and the usage counts exactly as sent: a negative count is left out. */
private val Interaction.facts: LayoutCallFacts
    get() {
        val counts = usage().getOrNull()
        fun count(of: Optional<Int>?) = of?.getOrNull()?.takeIf { it >= 0 }?.toLong()

        return LayoutCallFacts(
            status = wordOf(statusWord),
            inputTokens = count(counts?.totalInputTokens()),
            outputTokens = count(counts?.totalOutputTokens()),
            thoughtTokens = count(counts?.totalThoughtTokens()),
            totalTokens = count(counts?.totalTokens())
        )
    }

/** The statuses of an answer that stopped before its end; "requires_continuation" is the one the API page gives. */
private val cutOffStatuses = setOf("incomplete", "requires_continuation")

/** A status as one short word of letters, digits and underscores, so that no text of the reply is told. */
private fun wordOf(status: String) = status
    .filter { it.isLetterOrDigit() || it == '_' }
    .take(40)
    .ifEmpty { "no reason given" }
    .lowercase()
